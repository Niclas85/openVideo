import AVFoundation
import CoreImage
import ImageIO
import XCTest
@testable import OpenVideoIOS

final class RenderingParityTests: XCTestCase {
    private let context = CIContext()

    private func pixels(_ image: CIImage, width: Int, height: Int) -> [Float] {
        var data = [Float](repeating: 0, count: width * height * 4)
        context.render(image, toBitmap: &data, rowBytes: width * 4 * MemoryLayout<Float>.size,
                       bounds: CGRect(x: 0, y: 0, width: width, height: height), format: .RGBAf, colorSpace: CGColorSpace(name: CGColorSpace.sRGB))
        return data
    }

    func testAndroidColorMatrixAndHSLSaturationGoldenValues() {
        var edit = EditState()
        let gray = CIImage(color: CIColor(red: 0.4, green: 0.4, blue: 0.4)).cropped(to: CGRect(x: 0, y: 0, width: 2, height: 2))
        edit.colorAdjustments.exposure = 0.2
        var result = pixels(EffectRenderer.render(gray, edit: edit, sourceMicros: 0, outputSize: CGSize(width: 2, height: 2)), width: 2, height: 2)
        XCTAssertEqual(result[0], 0.47, accuracy: 0.002)
        edit.colorAdjustments.exposure = 0
        edit.colorAdjustments.contrast = 0.5
        result = pixels(EffectRenderer.render(gray, edit: edit, sourceMicros: 0, outputSize: CGSize(width: 2, height: 2)), width: 2, height: 2)
        XCTAssertEqual(result[0], 0.20005999, accuracy: 0.002)
        edit.colorAdjustments = ColorAdjustments(saturation: 0.3)
        let color = CIImage(color: CIColor(red: 0.6, green: 0.3, blue: 0.2)).cropped(to: gray.extent)
        result = pixels(EffectRenderer.render(color, edit: edit, sourceMicros: 0, outputSize: CGSize(width: 2, height: 2)), width: 2, height: 2)
        XCTAssertEqual(result[0], 0.72, accuracy: 0.003)
        XCTAssertEqual(result[1], 0.24, accuracy: 0.003)
        XCTAssertEqual(result[2], 0.08, accuracy: 0.003)
    }

    func testFadeFrameAndVideoExportUseEncodedColorValues() async throws {
        let source = try XCTUnwrap(Bundle.main.url(forResource: "people_sample", withExtension: "mp4"))
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("openvideo-fade-color-\(UUID())")
        try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: root) }
        // The shared fixture has an encoded-black letterbox at the first frame.
        let original = try await AVAssetImageGenerator(asset: AVURLAsset(url: source)).image(at: .zero)
        let sampleIndex = (5 * 640 + 320) * 4
        let input = pixels(CIImage(cgImage: original.image), width: 640, height: 360)
        XCTAssertLessThan(input[sampleIndex], 0.01)
        var edit = EditState()
        edit.activeFilter = .fade; edit.trimOutMicros = 500_000
        let frame = root.appendingPathComponent("fade.png")
        _ = try await VideoExporter().exportFrame(sourceURL: source, edit: edit, sourceMicros: 0, destinationURL: frame)
        let imageSource = try XCTUnwrap(CGImageSourceCreateWithURL(frame as CFURL, nil))
        let image = try XCTUnwrap(CGImageSourceCreateImageAtIndex(imageSource, 0, nil))
        let video = root.appendingPathComponent("fade.mp4")
        _ = try await VideoExporter().export(sourceURL: source, edit: edit, destinationURL: video, progress: { _ in })
        let decoded = try await AVAssetImageGenerator(asset: AVURLAsset(url: video)).image(at: .zero)
        // Independent Android profile reference: fade=.65, exposure=.08,
        // contrast=-.10; brightness precedes contrast on encoded RGB.
        let exposure = 0.08 + 0.65 * 0.07
        let contrast = -0.10 - 0.65 * 0.42
        let expected = Float((exposure * 0.35 - 0.5) * (1 + contrast) / (1.0001 - contrast) + 0.5)
        for (label, output) in [("PNG", image), ("video", decoded.image)] {
            XCTAssertEqual(output.width, 640); XCTAssertEqual(output.height, 360)
            // Compare encoded output values, not an implicit conversion of a
            // Rec.709 file into sRGB. Production rendering stays color-managed.
            var actual = [Float](repeating: 0, count: 640 * 360 * 4)
            CIContext(options: [.workingColorSpace: NSNull()]).render(
                CIImage(cgImage: output, options: [.colorSpace: NSNull()]),
                toBitmap: &actual, rowBytes: 640 * 4 * MemoryLayout<Float>.size,
                bounds: CGRect(x: 0, y: 0, width: 640, height: 360), format: .RGBAf, colorSpace: nil)
            for channel in 0..<3 {
                XCTAssertEqual(actual[sampleIndex + channel], expected, accuracy: 0.025, label)
            }
        }
    }

    func testPreviewColorMetadataAndNeutralIntensityMatchSource() async throws {
        let source = try XCTUnwrap(Bundle.main.url(forResource: "people_sample", withExtension: "mp4"))
        let asset = AVURLAsset(url: source)
        let generator = AVAssetImageGenerator(asset: asset)
        generator.requestedTimeToleranceBefore = .zero; generator.requestedTimeToleranceAfter = .zero
        let original = try await generator.image(at: .zero).image
        let reference = pixels(CIImage(cgImage: original), width: 640, height: 360)
        for filter in [FilterPreset.none, .natural, .fade] {
            var edit = EditState(); edit.activeFilter = filter
            if filter == .natural { edit.filterIntensity = 0 }
            generator.videoComposition = await VideoExporter.previewComposition(asset: asset, edit: edit,
                sourceSize: CGSize(width: 640, height: 360), frameRate: 24)
            let result = try await generator.image(at: .zero).image
            XCTAssertEqual(result.colorSpace?.name, original.colorSpace?.name, filter.rawValue)
            if filter != .fade {
                let actual = pixels(CIImage(cgImage: result), width: 640, height: 360)
                XCTAssertLessThan(zip(actual, reference).map { abs($0 - $1) }.max() ?? 1, 0.005)
            }
        }
    }

    func testExtremeColorAdjustmentsRemainFiniteAndBounded() {
        let source = CIImage(color: CIColor(red: 0.6, green: 0.3, blue: 0.2)).cropped(to: CGRect(x: 0, y: 0, width: 2, height: 2))
        for value in [-1.0, 1.0] {
            for filter in FilterPreset.allCases {
                var edit = EditState(); edit.activeFilter = filter; edit.filterIntensity = 2
                edit.colorAdjustments = ColorAdjustments(exposure: value, contrast: value,
                    saturation: value, temperature: value, tint: value, fade: value > 0 ? 1 : 0)
                let output = pixels(EffectRenderer.render(source, edit: edit, sourceMicros: 0,
                    outputSize: source.extent.size), width: 2, height: 2)
                XCTAssertTrue(output.allSatisfy { $0.isFinite && $0 >= -0.002 && $0 <= 1.002 }, filter.rawValue)
            }
        }
    }

    func testEveryFilterAndIntensityZero() {
        let source = CIImage(color: CIColor(red: 0.6, green: 0.3, blue: 0.2)).cropped(to: CGRect(x: 0, y: 0, width: 8, height: 8))
        let baseline = pixels(source, width: 8, height: 8)
        for preset in FilterPreset.allCases {
            var edit = EditState()
            edit.activeFilter = preset
            let output = pixels(EffectRenderer.render(source, edit: edit, sourceMicros: 0, outputSize: source.extent.size), width: 8, height: 8)
            XCTAssertTrue(output.allSatisfy(\.isFinite), preset.rawValue)
            if preset != .none { XCTAssertGreaterThan(zip(output, baseline).map { abs($0 - $1) }.max() ?? 0, 0.001, preset.rawValue) }
            if preset == .mono {
                XCTAssertEqual(output[0], output[1], accuracy: 0.001)
                XCTAssertEqual(output[1], output[2], accuracy: 0.001)
            }
            edit.filterIntensity = 0
            let zero = pixels(EffectRenderer.render(source, edit: edit, sourceMicros: 0, outputSize: source.extent.size), width: 8, height: 8)
            for index in 0..<4 { XCTAssertEqual(zero[index], baseline[index], accuracy: 0.002, preset.rawValue) }
        }
    }

    func testZoomTimingAspectAndCombinedStabilizationGeometry() {
        let source = CGSize(width: 1920, height: 1080), square = CGSize(width: 1080, height: 1080)
        var edit = EditState()
        edit.zoomFactor = 2; edit.zoomStartMicros = 1_000_000; edit.aspectCrop = .ratio1x1
        let before = EffectRenderer.normalizedCrop(edit: edit, sourceMicros: 0, sourceSize: source, outputSize: square)
        let after = EffectRenderer.normalizedCrop(edit: edit, sourceMicros: 1_700_000, sourceSize: source, outputSize: square)
        XCTAssertEqual(before.width, 0.5625, accuracy: 0.00001)
        XCTAssertEqual(before.midX, 0.5, accuracy: 0.00001)
        XCTAssertEqual(after.width, 0.28125, accuracy: 0.00001)
        edit.stabilizationEnabled = true
        edit.stabilizationKeyframes = [.init(timeMicros: 0, focusPoint: .init(x: 0.5, y: 0.5), zoomFactor: 1.1, intensity: 0.3)]
        let combined = EffectRenderer.normalizedCrop(edit: edit, sourceMicros: 2_000_000, sourceSize: source, outputSize: square)
        XCTAssertEqual(combined.width, 0.5625 / 2 / 1.1, accuracy: 0.00001)
        XCTAssertEqual(combined.midX, 0.5, accuracy: 0.00001)
    }

    func testOverlayTimingAndAllFontPositionRendering() {
        let size = CGSize(width: 360, height: 360)
        let source = CIImage(color: CIColor(red: 0.25, green: 0.25, blue: 0.25)).cropped(to: CGRect(origin: .zero, size: size))
        let baseline = pixels(source, width: 360, height: 360)
        var fontFingerprints: Set<[UInt32]> = []
        for font in TextFont.allCases {
            for position in OverlayPosition.allCases {
                var edit = EditState()
                edit.textOverlay = .init(text: "QA Film", size: 42, position: position, font: font, startMicros: 500_000, endMicros: 1_000_000)
                let hidden = pixels(EffectRenderer.render(source, edit: edit, sourceMicros: 0, outputSize: size), width: 360, height: 360)
                XCTAssertLessThan(zip(hidden, baseline).map { abs($0 - $1) }.max() ?? 1, 0.002)
                let active = pixels(EffectRenderer.render(source, edit: edit, sourceMicros: 750_000, outputSize: size), width: 360, height: 360)
                XCTAssertGreaterThan(zip(active, baseline).filter { abs($0 - $1) > 0.05 }.count, 100, "\(font) \(position)")
                if position == .center { fontFingerprints.insert(active.map(\.bitPattern)) }
            }
        }
        XCTAssertEqual(fontFingerprints.count, 3, "Every font choice must render distinct glyphs")
        var edit = EditState()
        edit.stickerOverlay = .init(sticker: "SALE", size: 72, position: .center, startMicros: 250_000, endMicros: 500_000)
        let active = pixels(EffectRenderer.render(source, edit: edit, sourceMicros: 300_000, outputSize: size), width: 360, height: 360)
        XCTAssertGreaterThan(zip(active, baseline).filter { abs($0 - $1) > 0.05 }.count, 100)
        let hidden = pixels(EffectRenderer.render(source, edit: edit, sourceMicros: 600_000, outputSize: size), width: 360, height: 360)
        XCTAssertLessThan(zip(hidden, baseline).map { abs($0 - $1) }.max() ?? 1, 0.002)
    }

    func testEditedAndOriginalFrameExportSizesAndOriginalPixels() async throws {
        let source = try XCTUnwrap(Bundle.main.url(forResource: "people_sample", withExtension: "mp4"))
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("openvideo-image-pair-\(UUID())")
        try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: root) }
        var edit = EditState()
        edit.aspectCrop = .ratio1x1; edit.activeFilter = .mono
        edit.textOverlay = .init(text: "QA Film")
        let edited = root.appendingPathComponent("edited.png"), original = root.appendingPathComponent("original.png")
        _ = try await VideoExporter().exportFrame(sourceURL: source, edit: edit, sourceMicros: 0, destinationURL: edited)
        _ = try await VideoExporter().exportFrame(sourceURL: source, edit: edit, sourceMicros: 0, destinationURL: original, original: true)
        let editedSource = try XCTUnwrap(CGImageSourceCreateWithURL(edited as CFURL, nil))
        let originalSource = try XCTUnwrap(CGImageSourceCreateWithURL(original as CFURL, nil))
        let editedImage = try XCTUnwrap(CGImageSourceCreateImageAtIndex(editedSource, 0, nil))
        let originalImage = try XCTUnwrap(CGImageSourceCreateImageAtIndex(originalSource, 0, nil))
        XCTAssertEqual(editedImage.width, 1080); XCTAssertEqual(editedImage.height, 1080)
        XCTAssertEqual(originalImage.width, 640); XCTAssertEqual(originalImage.height, 360)
        let asset = AVURLAsset(url: source)
        let generator = AVAssetImageGenerator(asset: asset)
        generator.appliesPreferredTrackTransform = true
        generator.requestedTimeToleranceBefore = .zero; generator.requestedTimeToleranceAfter = .zero
        let reference = try await generator.image(at: .zero)
        let expected = pixels(CIImage(cgImage: reference.image), width: 640, height: 360)
        let actual = pixels(CIImage(cgImage: originalImage), width: 640, height: 360)
        XCTAssertLessThan(zip(actual, expected).map { abs($0 - $1) }.max() ?? 1, 0.005)
    }

    @MainActor
    func testHEVCSDRImportEditExportAndRelaunch() async throws {
        try await verifyMediaFixture("hevc-sdr")
    }

    @MainActor
    func testHEVCHLG10BitImportEditExportAndRelaunch() async throws {
        try await verifyMediaFixture("hevc-hlg10")
    }

    @MainActor
    func testVariableFrameRateImportEditExportAndRelaunch() async throws {
        try await verifyMediaFixture("h264-vfr")
    }

    @MainActor
    private func verifyMediaFixture(_ name: String) async throws {
        let source = try XCTUnwrap(Bundle(for: Self.self).url(forResource: name, withExtension: "mp4"))
        let inputAsset = AVURLAsset(url: source)
        let duration = try await inputAsset.load(.duration).seconds
        let inputTracks = try await inputAsset.loadTracks(withMediaType: .video)
        let inputTrack = try XCTUnwrap(inputTracks.first)
        let inputReader = try AVAssetReader(asset: inputAsset)
        let inputSamples = AVAssetReaderTrackOutput(track: inputTrack, outputSettings: [kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA])
        inputReader.add(inputSamples); XCTAssertTrue(inputReader.startReading())
        var timestamps: [Double] = []
        while let sample = inputSamples.copyNextSampleBuffer() {
            timestamps.append(CMSampleBufferGetPresentationTimeStamp(sample).seconds)
        }
        XCTAssertEqual(inputReader.status, .completed)
        XCTAssertEqual(timestamps.count, 24)
        if name == "h264-vfr" {
            let sorted = timestamps.sorted()
            let intervals = zip(sorted, sorted.dropFirst()).map { $1 - $0 }
            XCTAssertGreaterThan((intervals.max() ?? 0) - (intervals.min() ?? 0), 0.03)
        }

        let storage = ProjectStorage(rootName: "openVideoCodec-\(UUID())")
        let model = EditorViewModel(storage: storage)
        defer {
            model.pauseForBackground()
            try? FileManager.default.removeItem(at: storage.rootURL)
            UserDefaults.standard.removeObject(forKey: storage.lastProjectPreferenceKey)
        }
        model.importVideo(from: source)
        for _ in 0..<200 where !model.hasVideo { try await Task.sleep(for: .milliseconds(50)) }
        XCTAssertTrue(model.hasVideo, model.message ?? name)
        model.pauseForBackground()
        let id = try XCTUnwrap(model.project?.id)
        model.saveProject()
        model.loadProject(id: id)
        for _ in 0..<200 where !model.hasVideo { try await Task.sleep(for: .milliseconds(50)) }
        XCTAssertTrue(model.hasVideo)
        XCTAssertEqual(model.player.rate, 0)

        let root = FileManager.default.temporaryDirectory.appendingPathComponent("openvideo-codec-export-\(UUID())")
        try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: root) }
        var edit = EditState()
        edit.activeFilter = .mono
        edit.trimInMicros = 100_000
        edit.trimOutMicros = Int64((duration - 0.1) * 1_000_000)
        edit.audioMuted = true
        let destination = root.appendingPathComponent("edited.mp4")
        _ = try await VideoExporter().export(sourceURL: source, edit: edit, destinationURL: destination, progress: { _ in })
        let output = AVURLAsset(url: destination)
        let outputDuration = try await output.load(.duration).seconds
        XCTAssertEqual(outputDuration, duration - 0.2, accuracy: 0.09)
        let outputTracks = try await output.loadTracks(withMediaType: .video)
        let track = try XCTUnwrap(outputTracks.first)
        let reader = try AVAssetReader(asset: output)
        let samples = AVAssetReaderTrackOutput(track: track, outputSettings: [kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA])
        reader.add(samples); XCTAssertTrue(reader.startReading())
        var count = 0
        while samples.copyNextSampleBuffer() != nil { count += 1 }
        XCTAssertEqual(reader.status, .completed)
        XCTAssertGreaterThan(count, 10)
        let generator = AVAssetImageGenerator(asset: output)
        generator.appliesPreferredTrackTransform = true
        let image = try await generator.image(at: CMTime(seconds: 0.2, preferredTimescale: 600))
        XCTAssertEqual(image.image.width, 128); XCTAssertEqual(image.image.height, 96)
        let values = pixels(CIImage(cgImage: image.image), width: 128, height: 96)
        let luminances = stride(from: 0, to: values.count, by: 4).map { values[$0] }
        XCTAssertGreaterThan((luminances.max() ?? 0) - (luminances.min() ?? 0), 0.2, "Export must contain visible test-pattern detail")
        var maximumChroma: Float = 0
        for index in stride(from: 0, to: values.count, by: 4) {
            let redGreen = abs(values[index] - values[index + 1])
            let greenBlue = abs(values[index + 1] - values[index + 2])
            maximumChroma = max(maximumChroma, max(redGreen, greenBlue))
        }
        XCTAssertLessThan(maximumChroma, 0.04, "Mono edit must be present in decoded output")
        print("Media fixture", name, "input duration", duration, "output duration", outputDuration, "decoded frames", count)
    }

    func testSixtyFPSInputKeepsItsFrameRateAndFrameCount() async throws {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("openvideo-fps-\(UUID())")
        try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: root) }
        let source = root.appendingPathComponent("sixty.mov")
        let writer = try AVAssetWriter(outputURL: source, fileType: .mov)
        let input = AVAssetWriterInput(mediaType: .video, outputSettings: [
            AVVideoCodecKey: AVVideoCodecType.h264, AVVideoWidthKey: 64, AVVideoHeightKey: 64,
            AVVideoCompressionPropertiesKey: [AVVideoExpectedSourceFrameRateKey: 60, AVVideoAverageBitRateKey: 100_000]])
        let adaptor = AVAssetWriterInputPixelBufferAdaptor(assetWriterInput: input, sourcePixelBufferAttributes: [
            kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA,
            kCVPixelBufferWidthKey as String: 64, kCVPixelBufferHeightKey as String: 64])
        writer.add(input)
        XCTAssertTrue(writer.startWriting())
        writer.startSession(atSourceTime: .zero)
        let deadline = Date().addingTimeInterval(20)
        for index in 0..<60 {
            while !input.isReadyForMoreMediaData {
                guard writer.status == .writing, Date() < deadline else { XCTFail("60 fps fixture writer stalled: \(String(describing: writer.error))"); return }
                try await Task.sleep(for: .milliseconds(1))
            }
            var buffer: CVPixelBuffer?
            XCTAssertEqual(CVPixelBufferCreate(kCFAllocatorDefault, 64, 64, kCVPixelFormatType_32BGRA, nil, &buffer), kCVReturnSuccess)
            let pixel = try XCTUnwrap(buffer)
            CVPixelBufferLockBaseAddress(pixel, [])
            let pointer = try XCTUnwrap(CVPixelBufferGetBaseAddress(pixel)).assumingMemoryBound(to: UInt8.self)
            let stride = CVPixelBufferGetBytesPerRow(pixel)
            for y in 0..<64 { for x in 0..<64 {
                let offset = y * stride + x * 4
                pointer[offset] = 80; pointer[offset + 1] = UInt8(index * 3); pointer[offset + 2] = 120; pointer[offset + 3] = 255
            } }
            CVPixelBufferUnlockBaseAddress(pixel, [])
            XCTAssertTrue(adaptor.append(pixel, withPresentationTime: CMTime(value: Int64(index), timescale: 60)))
        }
        writer.endSession(atSourceTime: CMTime(value: 60, timescale: 60))
        input.markAsFinished()
        await writer.finishWriting()
        XCTAssertEqual(writer.status, .completed, writer.error?.localizedDescription ?? "Fixture writer")
        let destination = root.appendingPathComponent("export.mp4")
        _ = try await VideoExporter().export(sourceURL: source, edit: EditState(), destinationURL: destination, progress: { _ in })
        let output = AVURLAsset(url: destination)
        let tracks = try await output.loadTracks(withMediaType: .video)
        let track = try XCTUnwrap(tracks.first)
        let rate = try await track.load(.nominalFrameRate)
        XCTAssertEqual(rate, 60, accuracy: 0.1)
        let reader = try AVAssetReader(asset: output)
        let samples = AVAssetReaderTrackOutput(track: track, outputSettings: nil)
        reader.add(samples); XCTAssertTrue(reader.startReading())
        var count = 0
        while let sample = samples.copyNextSampleBuffer() { count += CMSampleBufferGetNumSamples(sample) }
        XCTAssertEqual(reader.status, .completed)
        XCTAssertEqual(count, 60)
    }

    func testEveryAspectExportsPlayableVideo() async throws {
        let source = try XCTUnwrap(Bundle.main.url(forResource: "people_sample", withExtension: "mp4"))
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("openvideo-aspects-\(UUID())")
        try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: root) }
        for aspect in AspectRatio.allCases {
            var edit = EditState()
            edit.trimOutMicros = 500_000; edit.aspectCrop = aspect
            let outputURL = root.appendingPathComponent(aspect.rawValue + ".mp4")
            _ = try await VideoExporter().export(sourceURL: source, edit: edit, destinationURL: outputURL, progress: { _ in })
            let output = AVURLAsset(url: outputURL)
            let tracks = try await output.loadTracks(withMediaType: .video)
            let size = try await XCTUnwrap(tracks.first).load(.naturalSize)
            let expected = (aspect == .original ? CGSize(width: 640, height: 360) : CGSize(width: 1920, height: 1080)).exportDimensions(for: aspect)
            XCTAssertEqual(Int(size.width), expected.width); XCTAssertEqual(Int(size.height), expected.height)
            _ = try await AVAssetImageGenerator(asset: output).image(at: CMTime(seconds: 0.3, preferredTimescale: 600))
        }
    }
}

extension RenderingParityTests {
    func testPortraitMetadataAndLongSourceExports() async throws {
        let source = try XCTUnwrap(Bundle.main.url(forResource: "people_sample", withExtension: "mp4"))
        let asset = AVURLAsset(url: source)
        defer { withExtendedLifetime(asset) {} }
        let tracks = try await asset.loadTracks(withMediaType: .video)
        let track = try XCTUnwrap(tracks.first)
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("openvideo-fixtures-\(UUID())")
        try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: root) }
        for portrait in [true, false] {
            let composition = AVMutableComposition()
            let video = try XCTUnwrap(composition.addMutableTrack(withMediaType: .video, preferredTrackID: kCMPersistentTrackID_Invalid))
            let repetitions = portrait ? 1 : 12
            for index in 0..<repetitions {
                try video.insertTimeRange(CMTimeRange(start: .zero, duration: CMTime(seconds: 10, preferredTimescale: 600)),
                                          of: track, at: CMTime(seconds: Double(index * 10), preferredTimescale: 600))
            }
            if portrait { video.preferredTransform = CGAffineTransform(a: 0, b: 1, c: -1, d: 0, tx: 360, ty: 0) }
            let fixture = root.appendingPathComponent(portrait ? "portrait.mov" : "long.mov")
            let mux = try XCTUnwrap(AVAssetExportSession(asset: composition, presetName: AVAssetExportPresetPassthrough))
            mux.outputURL = fixture; mux.outputFileType = .mov
            await mux.export()
            XCTAssertEqual(mux.status, .completed, mux.error?.localizedDescription ?? "Fixture mux")
            var edit = EditState()
            edit.activeFilter = .cinema
            edit.textOverlay = .init(text: "QA Film")
            if !portrait { edit.playbackSpeed = 2 }
            let destination = root.appendingPathComponent(portrait ? "portrait.mp4" : "long.mp4")
            let start = Date()
            _ = try await VideoExporter().export(sourceURL: fixture, edit: edit, destinationURL: destination, progress: { _ in })
            let output = AVURLAsset(url: destination)
            let duration = try await output.load(.duration)
            XCTAssertEqual(duration.seconds, portrait ? 10 : 60, accuracy: 0.08)
            let outputTracks = try await output.loadTracks(withMediaType: .video)
            let size = try await XCTUnwrap(outputTracks.first).load(.naturalSize)
            XCTAssertEqual(size.width, portrait ? 360 : 640)
            XCTAssertEqual(size.height, portrait ? 640 : 360)
            let generator = AVAssetImageGenerator(asset: output)
            generator.appliesPreferredTrackTransform = true
            let last = try await generator.image(at: CMTime(seconds: duration.seconds - 0.1, preferredTimescale: 600))
            XCTAssertEqual(last.image.width, Int(size.width))
            XCTAssertEqual(last.image.height, Int(size.height))
            print("Physical export fixture:", portrait ? "portrait" : "120-second source", "elapsed:", Date().timeIntervalSince(start),
                  "bytes:", try destination.resourceValues(forKeys: [.fileSizeKey]).fileSize ?? 0)
        }
    }
}
