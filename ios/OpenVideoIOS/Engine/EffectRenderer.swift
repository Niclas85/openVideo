import AVFoundation
import CoreImage
import CoreImage.CIFilterBuiltins
import UIKit

struct EffectRenderer {
    private struct FilterProfile {
        var exposure = 0.0
        var contrast = 0.0
        var saturation = 0.0
        var temperature = 0.0
        var tint = 0.0
        var fade = 0.0

        func scaled(_ factor: Double) -> FilterProfile {
            FilterProfile(
                exposure: exposure * factor,
                contrast: contrast * factor,
                saturation: saturation * factor,
                temperature: temperature * factor,
                tint: tint * factor,
                fade: fade * factor
            )
        }
    }

    static func render(
        _ source: CIImage,
        edit: EditState,
        sourceMicros: Int64,
        outputSize: CGSize
    ) -> CIImage {
        var image = source.transformed(
            by: CGAffineTransform(translationX: -source.extent.origin.x, y: -source.extent.origin.y)
        )
        image = cropAndZoom(image, edit: edit, sourceMicros: sourceMicros, outputSize: outputSize)
        image = applyColor(to: image, edit: edit)
        image = compositeOverlays(image, edit: edit, sourceMicros: sourceMicros, outputSize: outputSize)
        return image.cropped(to: CGRect(origin: .zero, size: outputSize))
    }

    static func outputSize(source: CGSize, aspect: AspectRatio, canvas: CGSize = CGSize(width: 1920, height: 1080)) -> CGSize {
        let dimensions = (aspect == .original ? source : canvas).exportDimensions(for: aspect)
        return CGSize(width: dimensions.width, height: dimensions.height)
    }

    private static func applyColor(to source: CIImage, edit: EditState) -> CIImage {
        let preset = profile(edit.activeFilter).scaled(edit.filterIntensity.clamped(to: 0...2))
        let manual = edit.colorAdjustments
        let fade = (preset.fade + manual.fade).clamped(to: 0...1)
        let exposure = (preset.exposure + manual.exposure + fade * 0.07).clamped(to: -1...1)
        let contrast = (preset.contrast + manual.contrast - fade * 0.42).clamped(to: -1...1)
        let saturation = (preset.saturation + manual.saturation - fade * 0.24).clamped(to: -1...1)
        let temperature = (preset.temperature + manual.temperature).clamped(to: -1...1)
        let tint = (preset.tint + manual.tint).clamped(to: -1...1)

        guard [exposure, contrast, saturation, temperature, tint].contains(where: { abs($0) > 0.0001 }) else {
            return source
        }
        // Apply Android's RGB operations in the source's encoded color space.
        // Video commonly uses CoreMedia709 rather than sRGB; hardcoding the sRGB
        // transfer curve changes midtones even when the filter coefficients agree.
        let fallbackSpace = CGColorSpace(name: CGColorSpace.sRGB)!
        let sourceSpace = source.colorSpace ?? fallbackSpace
        let matched = source.matchedFromWorkingSpace(to: sourceSpace)
        let colorSpace = matched == nil ? fallbackSpace : sourceSpace
        let encoded = matched ?? source.applyingFilter("CILinearToSRGBToneCurve")

        // Media3 1.5.1 Brightness, Contrast and RgbAdjustment matrix order.
        let factor = abs(contrast) > 0.0001 ? (1 + contrast) / (1.0001 - contrast) : 1
        let bias = (exposure * 0.35 - 0.5) * factor + 0.5
        let red = 1 + temperature * 0.18 + tint * 0.07
        let green = 1 - tint * 0.14
        let blue = 1 - temperature * 0.18 + tint * 0.07
        let matrix = CIFilter.colorMatrix()
        matrix.inputImage = encoded
        matrix.rVector = CIVector(x: factor * red, y: 0, z: 0, w: 0)
        matrix.gVector = CIVector(x: 0, y: factor * green, z: 0, w: 0)
        matrix.bVector = CIVector(x: 0, y: 0, z: factor * blue, w: 0)
        matrix.biasVector = CIVector(x: bias * red, y: bias * green, z: bias * blue, w: 0)
        var image = (matrix.outputImage ?? encoded).applyingFilter("CIColorClamp")
        if abs(saturation) > 0.0001, let kernel = saturationKernel,
           let adjusted = kernel.apply(extent: image.extent, arguments: [image, saturation]) {
            image = adjusted
        }
        return image.matchedToWorkingSpace(from: colorSpace)
            ?? image.applyingFilter("CISRGBToneCurveToLinear")
    }

    // HSL conversion adapted from AndroidX Media3's fragment_shader_hsl_es2.glsl.
    // Copyright 2022 The Android Open Source Project, Apache License 2.0.
    // https://www.apache.org/licenses/LICENSE-2.0
    private static let saturationKernel = CIColorKernel(source: """
        kernel vec4 saturationAdjustment(__sample color, float adjustment) {
            vec3 rgb = color.rgb;
            vec4 p = rgb.g < rgb.b ? vec4(rgb.bg, -1.0, 2.0 / 3.0) : vec4(rgb.gb, 0.0, -1.0 / 3.0);
            vec4 q = rgb.r < p.x ? vec4(p.xyw, rgb.r) : vec4(rgb.r, p.yzx);
            float chroma = q.x - min(q.w, q.y);
            float hue = abs((q.w - q.y) / (6.0 * chroma + 1e-10) + q.z);
            float lightness = q.x - chroma * 0.5;
            float saturation = clamp(chroma / (1.0 - abs(lightness * 2.0 - 1.0) + 1e-10) + adjustment, 0.0, 1.0);
            vec3 hueRGB = clamp(vec3(abs(hue * 6.0 - 3.0) - 1.0, 2.0 - abs(hue * 6.0 - 2.0),
                                    2.0 - abs(hue * 6.0 - 4.0)), 0.0, 1.0);
            float c = (1.0 - abs(2.0 * lightness - 1.0)) * saturation;
            return vec4((hueRGB - 0.5) * c + lightness, color.a);
        }
        """)

    private static func cropAndZoom(
        _ source: CIImage,
        edit: EditState,
        sourceMicros: Int64,
        outputSize: CGSize
    ) -> CIImage {
        let extent = source.extent
        let normalized = normalizedCrop(edit: edit, sourceMicros: sourceMicros,
                                        sourceSize: extent.size, outputSize: outputSize)
        let crop = CGRect(x: normalized.minX * extent.width, y: (1 - normalized.maxY) * extent.height,
                          width: normalized.width * extent.width, height: normalized.height * extent.height)
        let cropped = source.cropped(to: crop)
            .transformed(by: CGAffineTransform(translationX: -crop.minX, y: -crop.minY))
        let scaleX = outputSize.width / crop.width
        let scaleY = outputSize.height / crop.height
        return cropped.transformed(by: CGAffineTransform(scaleX: scaleX, y: scaleY))
    }

    static func normalizedCrop(edit: EditState, sourceMicros: Int64, sourceSize: CGSize, outputSize: CGSize) -> CGRect {
        let targetRatio = outputSize.width / max(1, outputSize.height)
        let sourceRatio = sourceSize.width / max(1, sourceSize.height)
        var crop = CGRect(x: 0, y: 0, width: 1, height: 1)
        if sourceRatio > targetRatio {
            crop.size.width = targetRatio / sourceRatio; crop.origin.x = (1 - crop.width) / 2
        } else {
            crop.size.height = sourceRatio / targetRatio; crop.origin.y = (1 - crop.height) / 2
        }
        if edit.stabilizationEnabled, let frame = interpolatedStabilization(at: sourceMicros, keyframes: edit.stabilizationKeyframes) {
            let progress = curveProgress(at: sourceMicros, times: edit.stabilizationKeyframes.map(\.timeMicros))
            crop = zoomed(crop, factor: frame.zoomFactor, focus: frame.focusPoint, progress: progress)
        }
        if let follow = interpolatedFollow(at: sourceMicros, keyframes: edit.followKeyframes) {
            let progress = curveProgress(at: sourceMicros, times: edit.followKeyframes.map(\.timeMicros))
            return zoomed(crop, factor: follow.zoomFactor * (edit.followZoomMultiplier ?? 1), focus: follow.box.center, progress: progress)
        }
        if !edit.zoomKeyframes.isEmpty {
            let progress = curveProgress(at: sourceMicros, times: edit.zoomKeyframes.map(\.timeMicros))
            return zoomed(crop, factor: ValueKeyframe.value(at: sourceMicros, in: edit.zoomKeyframes, fallback: edit.zoomFactor),
                          focus: edit.focusPoint, progress: progress)
        }
        let raw = (Double(sourceMicros - edit.zoomStartMicros) / 700_000).clamped(to: 0...1)
        let progress = 1 - pow(1 - raw, 2)
        return zoomed(crop, factor: 1 + (edit.zoomFactor - 1) * progress, focus: edit.focusPoint, progress: progress)
    }

    private static func curveProgress(at time: Int64, times: [Int64]) -> Double {
        guard times.count > 1, let first = times.min(), let last = times.max() else { return 1 }
        let raw = (Double(time - first) / Double(max(1, last - first))).clamped(to: 0...1)
        return raw < 0.5 ? 2 * raw * raw : 1 - pow(-2 * raw + 2, 2) / 2
    }

    private static func zoomed(_ rect: CGRect, factor: Double, focus: NormalizedPoint, progress: Double) -> CGRect {
        let factor = factor.clamped(to: 1...5)
        let side = 1 / factor
        let centerX = (0.5 + (focus.x - 0.5) * progress).clamped(to: (side / 2)...(1 - side / 2))
        let centerY = (0.5 + (focus.y - 0.5) * progress).clamped(to: (side / 2)...(1 - side / 2))
        return CGRect(x: rect.minX + (centerX - side / 2) * rect.width,
                      y: rect.minY + (centerY - side / 2) * rect.height,
                      width: rect.width * side, height: rect.height * side)
    }

    private static func compositeOverlays(
        _ source: CIImage,
        edit: EditState,
        sourceMicros: Int64,
        outputSize: CGSize
    ) -> CIImage {
        let text = edit.textOverlay.flatMap {
            sourceMicros >= $0.startMicros && sourceMicros <= $0.endMicros ? $0 : nil
        }
        let sticker = edit.stickerOverlay.flatMap {
            sourceMicros >= $0.startMicros && sourceMicros <= $0.endMicros ? $0 : nil
        }
        guard text != nil || sticker != nil else { return source }
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = false
        let overlay = UIGraphicsImageRenderer(size: outputSize, format: format).image { _ in
            if let text {
                let font: UIFont = switch text.font {
                case .bold: .boldSystemFont(ofSize: text.size)
                case .serif: UIFont(descriptor: UIFont.systemFont(ofSize: text.size).fontDescriptor.withDesign(.serif)
                                   ?? UIFont.systemFont(ofSize: text.size).fontDescriptor, size: text.size)
                case .mono: .monospacedSystemFont(ofSize: text.size, weight: .regular)
                }
                draw(
                    text.text,
                    font: font,
                    position: text.position,
                    canvas: outputSize,
                    background: UIColor.black.withAlphaComponent(150.0 / 255)
                )
            }
            if let sticker {
                draw(
                    sticker.sticker,
                    font: .systemFont(ofSize: sticker.size),
                    position: sticker.position,
                    canvas: outputSize,
                    background: .clear,
                    foreground: .black
                )
            }
        }
        guard let overlayCI = CIImage(image: overlay) else { return source }
        return overlayCI.composited(over: source)
    }

    private static func draw(
        _ value: String,
        font: UIFont,
        position: OverlayPosition,
        canvas: CGSize,
        background: UIColor,
        foreground: UIColor = .white
    ) {
        let attributes: [NSAttributedString.Key: Any] = [
            .font: font,
            .foregroundColor: foreground,
            .backgroundColor: background,
        ]
        let string = NSAttributedString(string: value, attributes: attributes)
        let measured = string.size()
        let insetX = canvas.width * 0.09
        let insetY = canvas.height * 0.09
        let origin: CGPoint = switch position {
        case .top: CGPoint(x: (canvas.width - measured.width) / 2, y: insetY)
        case .center: CGPoint(x: (canvas.width - measured.width) / 2, y: (canvas.height - measured.height) / 2)
        case .bottom: CGPoint(x: (canvas.width - measured.width) / 2, y: canvas.height - measured.height - insetY)
        case .topLeft: CGPoint(x: insetX, y: insetY)
        case .topRight: CGPoint(x: canvas.width - measured.width - insetX, y: insetY)
        }
        string.draw(at: origin)
    }

    static func interpolatedFollow(at time: Int64, keyframes: [FollowKeyframe]) -> FollowKeyframe? {
        let values = keyframes.sorted { $0.timeMicros < $1.timeMicros }
        guard let first = values.first else { return nil }
        if time <= first.timeMicros { return first }
        for index in 1..<values.count where time <= values[index].timeMicros {
            let previous = values[index - 1]
            let next = values[index]
            let duration = max(1, next.timeMicros - previous.timeMicros)
            let raw = Double(time - previous.timeMicros) / Double(duration)
            let t = raw < 0.5 ? 2 * raw * raw : 1 - pow(-2 * raw + 2, 2) / 2
            let box = DetectedBox(
                left: previous.box.left + (next.box.left - previous.box.left) * t,
                top: previous.box.top + (next.box.top - previous.box.top) * t,
                right: previous.box.right + (next.box.right - previous.box.right) * t,
                bottom: previous.box.bottom + (next.box.bottom - previous.box.bottom) * t,
                label: next.box.label,
                score: previous.box.score + (next.box.score - previous.box.score) * t
            )
            return FollowKeyframe(
                timeMicros: time,
                box: box,
                zoomFactor: previous.zoomFactor + (next.zoomFactor - previous.zoomFactor) * t
            )
        }
        return values.last
    }

    private static func interpolatedStabilization(
        at time: Int64,
        keyframes: [StabilizationKeyframe]
    ) -> StabilizationKeyframe? {
        let values = keyframes.sorted { $0.timeMicros < $1.timeMicros }
        guard let first = values.first else { return nil }
        if time <= first.timeMicros { return first }
        for index in 1..<values.count where time <= values[index].timeMicros {
            let previous = values[index - 1]
            let next = values[index]
            let duration = max(1, next.timeMicros - previous.timeMicros)
            let raw = Double(time - previous.timeMicros) / Double(duration)
            let t = raw < 0.5 ? 2 * raw * raw : 1 - pow(-2 * raw + 2, 2) / 2
            return StabilizationKeyframe(
                timeMicros: time,
                focusPoint: NormalizedPoint(
                    x: previous.focusPoint.x + (next.focusPoint.x - previous.focusPoint.x) * t,
                    y: previous.focusPoint.y + (next.focusPoint.y - previous.focusPoint.y) * t
                ),
                zoomFactor: previous.zoomFactor + (next.zoomFactor - previous.zoomFactor) * t,
                intensity: previous.intensity + (next.intensity - previous.intensity) * t
            )
        }
        return values.last
    }

    private static func profile(_ preset: FilterPreset) -> FilterProfile {
        switch preset {
        case .none: FilterProfile()
        case .natural: FilterProfile(contrast: 0.06, saturation: 0.08)
        case .warm: FilterProfile(contrast: 0.05, saturation: 0.08, temperature: 0.35)
        case .cool: FilterProfile(contrast: 0.05, saturation: 0.04, temperature: -0.32)
        case .vivid: FilterProfile(exposure: 0.02, contrast: 0.18, saturation: 0.35)
        case .portrait: FilterProfile(exposure: 0.04, contrast: 0.02, saturation: 0.05, temperature: 0.16, tint: 0.12, fade: 0.06)
        case .landscape: FilterProfile(contrast: 0.16, saturation: 0.28, temperature: -0.05)
        case .night: FilterProfile(exposure: 0.12, contrast: 0.18, saturation: 0.08, temperature: -0.12)
        case .mono: FilterProfile(contrast: 0.18, saturation: -1)
        case .vintage: FilterProfile(contrast: -0.04, saturation: -0.22, temperature: 0.32, fade: 0.35)
        case .retro: FilterProfile(contrast: 0.08, saturation: -0.18, temperature: 0.25, tint: 0.08, fade: 0.45)
        case .fade: FilterProfile(exposure: 0.08, contrast: -0.10, saturation: -0.25, fade: 0.65)
        case .cinema: FilterProfile(contrast: 0.24, saturation: -0.08, temperature: -0.08, tint: 0.06, fade: 0.08)
        case .gold: FilterProfile(contrast: 0.12, saturation: 0.16, temperature: 0.48, tint: 0.04)
        case .teal: FilterProfile(contrast: 0.16, saturation: 0.18, temperature: -0.40, tint: -0.10)
        case .rose: FilterProfile(contrast: 0.08, saturation: 0.12, temperature: 0.12, tint: 0.38)
        }
    }
}
