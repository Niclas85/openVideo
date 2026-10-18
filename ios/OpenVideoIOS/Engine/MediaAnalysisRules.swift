import CoreGraphics
import Foundation

// Android frameStats/estimateFrameShift and sampling contracts, independent of Vision.
struct AnalysisFrame {
    let width: Int
    let height: Int
    let rgba: [UInt8]

    init(width: Int, height: Int, rgba: [UInt8]) {
        precondition(width > 0 && height > 0 && rgba.count == width * height * 4)
        self.width = width; self.height = height; self.rgba = rgba
    }

    init(image: CGImage) throws {
        let width = image.width, height = image.height
        var bytes = [UInt8](repeating: 0, count: width * height * 4)
        let drawn = bytes.withUnsafeMutableBytes { raw -> Bool in
            guard let context = CGContext(data: raw.baseAddress, width: width, height: height,
                bitsPerComponent: 8, bytesPerRow: width * 4, space: CGColorSpaceCreateDeviceRGB(),
                bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else { return false }
            context.draw(image, in: CGRect(x: 0, y: 0, width: width, height: height))
            return true
        }
        guard drawn else { throw CocoaError(.coderInvalidValue) }
        self.width = width; self.height = height
        rgba = bytes
    }

    func gray(x: Double, y: Double) -> Double {
        let px = min(width - 1, max(0, Int(x.clamped(to: 0...1) * Double(width - 1))))
        let py = min(height - 1, max(0, Int(y.clamped(to: 0...1) * Double(height - 1))))
        let offset = (py * width + px) * 4
        return (Double(rgba[offset]) * 0.299 + Double(rgba[offset + 1]) * 0.587 + Double(rgba[offset + 2]) * 0.114) / 255
    }

    var stats: FrameStatistics {
        var red = 0.0, blue = 0.0, luma = 0.0, squared = 0.0, saturation = 0.0, count = 0.0
        for y in stride(from: 0, to: height, by: max(1, height / 56)) {
            for x in stride(from: 0, to: width, by: max(1, width / 56)) {
                let offset = (y * width + x) * 4
                let r = Double(rgba[offset]), g = Double(rgba[offset + 1]), b = Double(rgba[offset + 2])
                let value = r * 0.299 + g * 0.587 + b * 0.114
                let highest = max(r, g, b), lowest = min(r, g, b)
                red += r; blue += b; luma += value; squared += value * value
                saturation += highest > 0 ? (highest - lowest) / highest : 0
                count += 1
            }
        }
        let mean = luma / count
        return FrameStatistics(brightness: mean / 255,
            contrast: sqrt(max(0, squared / count - mean * mean)) / 255,
            saturation: saturation / count, warmth: (red - blue) / count / 255)
    }
}

struct FrameStatistics {
    var brightness: Double
    var contrast: Double
    var saturation: Double
    var warmth: Double

    static func recommendation(_ values: [FrameStatistics]) -> (FilterPreset, Double) {
        guard !values.isEmpty else { return recommendation([.init(brightness: 0.5, contrast: 0.24, saturation: 0.28, warmth: 0)]) }
        let count = Double(values.count)
        let brightness = values.map(\.brightness).reduce(0, +) / count
        let contrast = values.map(\.contrast).reduce(0, +) / count
        let saturation = values.map(\.saturation).reduce(0, +) / count
        let warmth = values.map(\.warmth).reduce(0, +) / count
        if warmth < -0.08 { return (.warm, (0.45 + abs(warmth) * 3.8).clamped(to: 0.45...1.25)) }
        if warmth > 0.11 { return (.cool, (0.45 + abs(warmth) * 3.8).clamped(to: 0.45...1.25)) }
        if brightness > 0.74 { return (.fade, ((brightness - 0.58) * 2.2).clamped(to: 0.25...0.9)) }
        return (.vivid, (0.45 + max(0, (0.56 - brightness) * 1.7) + max(0, (0.28 - contrast) * 2.1)
            + max(0, (0.34 - saturation) * 1.4)).clamped(to: 0.45...1.45))
    }
}

enum MediaAnalysisRules {
    static func trackingQuality(_ values: [FollowKeyframe]) -> TrackingQuality {
        guard values.count >= 4 else { return .uncertain }
        let sorted = values.sorted { $0.timeMicros < $1.timeMicros }
        let jumps = zip(sorted, sorted.dropFirst()).map { hypot($0.box.center.x - $1.box.center.x, $0.box.center.y - $1.box.center.y) }
        let averageJump = jumps.reduce(0, +) / Double(jumps.count)
        let large = jumps.filter { $0 > 0.18 }.count
        let score = sorted.map(\.box.score).reduce(0, +) / Double(sorted.count)
        if large >= sorted.count / 4 || averageJump > 0.14 || score < 0.18 { return .uncertain }
        if large > 0 || averageJump > 0.08 || score < 0.32 { return .medium }
        return .good
    }

    static func smoothFollow(_ values: [FollowKeyframe]) -> [FollowKeyframe] {
        guard values.count >= 3 else { return values }
        var zooms = values.map { $0.zoomFactor.clamped(to: 1...5) }
        for i in 1..<zooms.count {
            let previous = zooms[i - 1], target = zooms[i], out = target < previous
            let step = out ? 0.58 : 0.2
            zooms[i] = (previous + (target - previous).clamped(to: -step...step) * (out ? 0.92 : 0.58)).clamped(to: 1...5)
        }
        for i in stride(from: zooms.count - 2, through: 0, by: -1) {
            let value = zooms[i], next = zooms[i + 1], out = next < value
            let step = out ? 0.58 : 0.24
            let limited = next + (value - next).clamped(to: -step...step)
            zooms[i] = (value + (limited - value) * (out ? 0.36 : 0.46)).clamped(to: 1...5)
        }
        return values.indices.map { i in
            var left = 0.0, top = 0.0, right = 0.0, bottom = 0.0, weights = 0.0
            for j in max(0, i - 2)...min(values.count - 1, i + 2) {
                let distance = abs(i - j), weight = distance == 0 ? 4.0 : distance == 1 ? 2.0 : 1.0
                left += values[j].box.left * weight; top += values[j].box.top * weight
                right += values[j].box.right * weight; bottom += values[j].box.bottom * weight; weights += weight
            }
            var frame = values[i]
            frame.box.left = (left / weights).clamped(to: 0...1); frame.box.top = (top / weights).clamped(to: 0...1)
            frame.box.right = (right / weights).clamped(to: 0...1); frame.box.bottom = (bottom / weights).clamped(to: 0...1)
            frame.zoomFactor = zooms[i]
            return frame
        }
    }

    static func sampleTimes(start: Int64, end: Int64, step: Int64, maximum: Int) -> [Int64] {
        let first = max(0, start), last = max(first, end)
        guard last > first else { return [first] }
        let span = last - first
        let intervals = min(Int64(maximum - 1), (span - 1) / step + 1)
        return (0...intervals).map { first + (span / intervals) * $0 + (span % intervals) * $0 / intervals }
    }

    static func frameShift(previous: AnalysisFrame, current: AnalysisFrame) -> (x: Double, y: Double) {
        let shifts = [-0.048, -0.032, -0.016, 0, 0.016, 0.032, 0.048]
        var best = Double.greatestFiniteMagnitude, dx = 0.0, dy = 0.0
        for yShift in shifts {
            for xShift in shifts {
                var difference = 0.0
                for gy in 0..<9 {
                    for gx in 0..<9 {
                        let x = 0.22 + Double(gx) * 0.07, y = 0.22 + Double(gy) * 0.07
                        difference += abs(previous.gray(x: x, y: y) - current.gray(x: x + xShift, y: y + yShift))
                    }
                }
                if difference < best { best = difference; dx = xShift; dy = yShift }
            }
        }
        return (dx, dy)
    }

    static func smooth(_ values: [Double], maxStep: Double) -> [Double] {
        guard values.count >= 2 else { return values }
        var result = values
        for index in 1..<result.count {
            let previous = result[index - 1]
            result[index] = previous + (result[index] - previous).clamped(to: -maxStep...maxStep) * 0.62
        }
        for index in stride(from: result.count - 2, through: 0, by: -1) {
            let next = result[index + 1], value = result[index]
            result[index] = value + (next + (value - next).clamped(to: -maxStep...maxStep) - value) * 0.42
        }
        return result
    }

    static func smoothStabilization(_ values: [StabilizationKeyframe]) -> [StabilizationKeyframe] {
        guard values.count >= 3 else { return values }
        let zooms = smooth(values.map { $0.zoomFactor.clamped(to: 1...1.45) }, maxStep: 0.045)
        let intensities = smooth(values.map { $0.intensity.clamped(to: 0...1) }, maxStep: 0.12)
        return values.indices.map { index in
            var x = 0.0, y = 0.0, weights = 0.0
            for neighbor in max(0, index - 2)...min(values.count - 1, index + 2) {
                let distance = abs(neighbor - index)
                let weight = distance == 0 ? 4.0 : distance == 1 ? 2.0 : 1.0
                x += values[neighbor].focusPoint.x * weight; y += values[neighbor].focusPoint.y * weight; weights += weight
            }
            return StabilizationKeyframe(timeMicros: values[index].timeMicros,
                focusPoint: .init(x: (x / weights).clamped(to: 0.34...0.66), y: (y / weights).clamped(to: 0.34...0.66)),
                zoomFactor: zooms[index], intensity: intensities[index])
        }
    }
}
