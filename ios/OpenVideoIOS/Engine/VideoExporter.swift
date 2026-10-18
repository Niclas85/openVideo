@preconcurrency import AVFoundation
import CoreImage
import Foundation
import ImageIO
import UniformTypeIdentifiers

struct VideoExporter {
    enum ExportError: LocalizedError {
        case noVideoTrack
        case cannotCreateExporter
        case exportFailed(String)
        case frameFailed

        var errorDescription: String? {
            switch self {
            case .noVideoTrack: "Das Video enthält keine lesbare Videospur."
            case .cannotCreateExporter: "Der Videoexport konnte nicht vorbereitet werden."
            case .exportFailed(let reason): "Export fehlgeschlagen: \(reason)"
            case .frameFailed: "Das aktuelle Einzelbild konnte nicht exportiert werden."
            }
        }
    }

    private struct TimeSegment {
        var sourceStart: Double
        var sourceDuration: Double
        var outputStart: Double
        var outputDuration: Double

        func sourceSeconds(at outputSeconds: Double) -> Double {
            guard outputDuration > 0 else { return sourceStart }
            let t = ((outputSeconds - outputStart) / outputDuration).clamped(to: 0...1)
            return sourceStart + sourceDuration * t
        }
    }

    func export(
        sourceURL: URL,
        edit: EditState,
        destinationURL: URL,
        canvasSize: CGSize = CGSize(width: 1920, height: 1080),
        progress: @escaping @Sendable (Double) -> Void
    ) async throws -> URL {
        try Task.checkCancellation()
        let asset = AVURLAsset(url: sourceURL)
        let duration = try await asset.load(.duration).seconds
        let sourceTracks = try await asset.loadTracks(withMediaType: .video)
        guard let sourceVideo = sourceTracks.first else { throw ExportError.noVideoTrack }
        let sourceAudio = try await asset.loadTracks(withMediaType: .audio).first
        let naturalSize = try await sourceVideo.load(.naturalSize)
        let preferredTransform = try await sourceVideo.load(.preferredTransform)
        let sourceFrameRate = try await sourceVideo.load(.nominalFrameRate)
        let orientedSize = naturalSize.applying(preferredTransform)
        let sourceSize = CGSize(width: abs(orientedSize.width), height: abs(orientedSize.height))

        let trimStart = max(0, min(duration, Double(edit.trimInMicros) / 1_000_000))
        let configuredOut = edit.trimOutMicros > edit.trimInMicros
            ? Double(edit.trimOutMicros) / 1_000_000
            : duration
        let trimEnd = max(trimStart + 0.001, min(duration, configuredOut))
        let composition = AVMutableComposition()
        guard let videoTrack = composition.addMutableTrack(
            withMediaType: .video,
            preferredTrackID: kCMPersistentTrackID_Invalid
        ) else { throw ExportError.noVideoTrack }
        let audioTrack = edit.audioMuted || sourceAudio == nil ? nil : composition.addMutableTrack(
            withMediaType: .audio,
            preferredTrackID: kCMPersistentTrackID_Invalid
        )

        let segments = try buildComposition(
            compositionVideo: videoTrack,
            compositionAudio: audioTrack,
            sourceVideo: sourceVideo,
            sourceAudio: sourceAudio,
            edit: edit,
            trimStart: trimStart,
            trimEnd: trimEnd
        )
        videoTrack.preferredTransform = preferredTransform

        let outputSize = EffectRenderer.outputSize(source: sourceSize, aspect: edit.aspectCrop, canvas: canvasSize)
        let videoComposition = AVMutableVideoComposition(
            asset: composition,
            applyingCIFiltersWithHandler: { request in
                let outputSeconds = request.compositionTime.seconds
                let sourceSeconds = Self.sourceTime(outputSeconds, segments: segments)
                let rendered = EffectRenderer.render(
                    request.sourceImage,
                    edit: edit,
                    sourceMicros: Int64((sourceSeconds * 1_000_000).rounded()),
                    outputSize: outputSize
                )
                request.finish(with: rendered, context: nil)
            }
        )
        await Self.configureColorMetadata(videoComposition, sourceAsset: asset)
        videoComposition.renderSize = outputSize
        videoComposition.frameDuration = Self.frameDuration(for: sourceFrameRate)

        if FileManager.default.fileExists(atPath: destinationURL.path) {
            try FileManager.default.removeItem(at: destinationURL)
        }
        guard let session = AVAssetExportSession(
            asset: composition,
            presetName: AVAssetExportPresetHighestQuality
        ) else { throw ExportError.cannotCreateExporter }
        session.outputURL = destinationURL
        session.outputFileType = session.supportedFileTypes.contains(.mp4) ? .mp4 : .mov
        session.videoComposition = videoComposition
        session.shouldOptimizeForNetworkUse = true
        session.audioTimePitchAlgorithm = .spectral

        var completed = false
        defer {
            if !completed { try? FileManager.default.removeItem(at: destinationURL) }
        }

        let progressTask = Task {
            while !Task.isCancelled {
                progress(Double(session.progress))
                try? await Task.sleep(for: .milliseconds(120))
            }
        }
        // Progress may be observed before AVFoundation starts the export.
        // Serialize start/cancel so an early cancellation never gets lost
        // between the task handler and the framework's asynchronous start.
        let lifecycle = ExportSessionLifecycle(session: session)
        await withTaskCancellationHandler {
            await withCheckedContinuation { continuation in
                lifecycle.start(continuation: continuation)
            }
        } onCancel: {
            lifecycle.cancel()
        }
        progressTask.cancel()
        try Task.checkCancellation()
        guard session.status == .completed else {
            throw ExportError.exportFailed(session.error?.localizedDescription ?? "Unbekannter Fehler")
        }
        completed = true
        progress(1)
        return destinationURL
    }

    func exportFrame(
        sourceURL: URL,
        edit: EditState,
        sourceMicros: Int64,
        destinationURL: URL,
        canvasSize: CGSize = CGSize(width: 1920, height: 1080),
        original: Bool = false
    ) async throws -> URL {
        try Task.checkCancellation()
        var completed = false
        defer {
            if !completed { try? FileManager.default.removeItem(at: destinationURL) }
        }
        let asset = AVURLAsset(url: sourceURL)
        let tracks = try await asset.loadTracks(withMediaType: .video)
        guard let track = tracks.first else { throw ExportError.noVideoTrack }
        let generator = AVAssetImageGenerator(asset: asset)
        generator.appliesPreferredTrackTransform = true
        generator.requestedTimeToleranceBefore = .zero
        generator.requestedTimeToleranceAfter = .zero
        let result = try await generator.image(at: CMTime(value: sourceMicros, timescale: 1_000_000))
        try Task.checkCancellation()
        let naturalSize = try await track.load(.naturalSize)
        let preferredTransform = try await track.load(.preferredTransform)
        let oriented = naturalSize.applying(preferredTransform)
        let sourceSize = CGSize(width: abs(oriented.width), height: abs(oriented.height))
        let outputSize = EffectRenderer.outputSize(source: sourceSize, aspect: edit.aspectCrop, canvas: canvasSize)
        let rendered = EffectRenderer.render(
            CIImage(cgImage: result.image),
            edit: edit,
            sourceMicros: sourceMicros,
            outputSize: outputSize
        )
        let context = CIContext(options: [.useSoftwareRenderer: false])
        let outputImage = original ? result.image : context.createCGImage(rendered, from: CGRect(origin: .zero, size: outputSize),
                                                                    format: .RGBA8, colorSpace: result.image.colorSpace
                                                                        ?? CGColorSpace(name: CGColorSpace.sRGB)!)
        guard let cgImage = outputImage,
              let destination = CGImageDestinationCreateWithURL(
                destinationURL as CFURL,
                UTType.png.identifier as CFString,
                1,
                nil
              ) else { throw ExportError.frameFailed }
        CGImageDestinationAddImage(destination, cgImage, nil)
        guard CGImageDestinationFinalize(destination) else { throw ExportError.frameFailed }
        try Task.checkCancellation()
        completed = true
        return destinationURL
    }

    static func previewComposition(asset: AVAsset, edit: EditState, sourceSize: CGSize, canvasSize: CGSize = CGSize(width: 1920, height: 1080), frameRate: Float = 30) async -> AVVideoComposition {
        let outputSize = EffectRenderer.outputSize(source: sourceSize, aspect: edit.aspectCrop, canvas: canvasSize)
        let composition = AVMutableVideoComposition(
            asset: asset,
            applyingCIFiltersWithHandler: { request in
                let rendered = EffectRenderer.render(
                    request.sourceImage,
                    edit: edit,
                    sourceMicros: Int64((request.compositionTime.seconds * 1_000_000).rounded()),
                    outputSize: outputSize
                )
                request.finish(with: rendered, context: nil)
            }
        )
        await configureColorMetadata(composition, sourceAsset: asset)
        composition.renderSize = outputSize
        composition.frameDuration = frameDuration(for: frameRate)
        return composition
    }

    private static func configureColorMetadata(_ composition: AVMutableVideoComposition, sourceAsset: AVAsset) async {
        let track = try? await sourceAsset.loadTracks(withMediaType: .video).first
        let descriptions = try? await track?.load(.formatDescriptions)
        var extensions: [String: Any] = [:]
        if let description = descriptions?.first,
           let values = CMFormatDescriptionGetExtensions(description) {
            extensions = (values as NSDictionary) as? [String: Any] ?? [:]
        }
        // AVFoundation otherwise changes a processed, incompletely tagged SDR
        // source from CoreMedia709 to sRGB. Preserve explicit source metadata,
        // including HDR tags, and use the same Rec.709 fallback as video decoding.
        composition.colorPrimaries = extensions[kCMFormatDescriptionExtension_ColorPrimaries as String] as? String
            ?? AVVideoColorPrimaries_ITU_R_709_2
        composition.colorTransferFunction = extensions[kCMFormatDescriptionExtension_TransferFunction as String] as? String
            ?? AVVideoTransferFunction_ITU_R_709_2
        composition.colorYCbCrMatrix = extensions[kCMFormatDescriptionExtension_YCbCrMatrix as String] as? String
            ?? AVVideoYCbCrMatrix_ITU_R_709_2
    }

    private static func frameDuration(for rate: Float) -> CMTime {
        let fps = rate.isFinite && rate > 0 ? Double(rate).clamped(to: 1...240) : 30
        return CMTime(seconds: 1 / fps, preferredTimescale: 600_000)
    }

    private func buildComposition(
        compositionVideo: AVMutableCompositionTrack,
        compositionAudio: AVMutableCompositionTrack?,
        sourceVideo: AVAssetTrack,
        sourceAudio: AVAssetTrack?,
        edit: EditState,
        trimStart: Double,
        trimEnd: Double
    ) throws -> [TimeSegment] {
        var boundaries = [trimStart, trimEnd]
        boundaries += edit.speedKeyframes
            .map { Double($0.timeMicros) / 1_000_000 }
            .filter { $0 > trimStart && $0 < trimEnd }
        // Match the preview curve at frame-sized intervals instead of replacing
        // an entire ramp with its midpoint speed. Constant ranges stay compact.
        let points = edit.speedKeyframes.sorted { $0.timeMicros < $1.timeMicros }
        for (previous, next) in zip(points, points.dropFirst()) where previous.value != next.value {
            let start = max(trimStart, Double(previous.timeMicros) / 1_000_000)
            let end = min(trimEnd, Double(next.timeMicros) / 1_000_000)
            guard start < end else { continue }
            var time = start + 1.0 / 30
            while time < end {
                boundaries.append(time)
                time += 1.0 / 30
            }
        }
        boundaries = Array(Set(boundaries)).sorted()
        var outputCursor = 0.0
        var result: [TimeSegment] = []
        for index in 1..<boundaries.count {
            let start = boundaries[index - 1]
            let end = boundaries[index]
            let sourceDuration = end - start
            guard sourceDuration > 0.0001 else { continue }
            let midpoint = Int64((((start + end) / 2) * 1_000_000).rounded())
            let speed = ValueKeyframe.value(
                at: midpoint,
                in: edit.speedKeyframes,
                fallback: edit.playbackSpeed
            ).clamped(to: 0.25...4)
            let outputDuration = sourceDuration / speed
            let sourceRange = CMTimeRange(
                start: CMTime(seconds: start, preferredTimescale: 600_000),
                duration: CMTime(seconds: sourceDuration, preferredTimescale: 600_000)
            )
            let outputStart = CMTime(seconds: outputCursor, preferredTimescale: 600_000)
            try compositionVideo.insertTimeRange(sourceRange, of: sourceVideo, at: outputStart)
            if let compositionAudio, let sourceAudio {
                try? compositionAudio.insertTimeRange(sourceRange, of: sourceAudio, at: outputStart)
            }
            let insertedRange = CMTimeRange(
                start: outputStart,
                duration: CMTime(seconds: sourceDuration, preferredTimescale: 600_000)
            )
            let scaledDuration = CMTime(seconds: outputDuration, preferredTimescale: 600_000)
            compositionVideo.scaleTimeRange(insertedRange, toDuration: scaledDuration)
            compositionAudio?.scaleTimeRange(insertedRange, toDuration: scaledDuration)
            result.append(TimeSegment(
                sourceStart: start,
                sourceDuration: sourceDuration,
                outputStart: outputCursor,
                outputDuration: outputDuration
            ))
            outputCursor += outputDuration
        }
        return result
    }

    private static func sourceTime(_ output: Double, segments: [TimeSegment]) -> Double {
        guard !segments.isEmpty else { return output }
        var lower = 0
        var upper = segments.count - 1
        while lower < upper {
            let middle = (lower + upper + 1) / 2
            if segments[middle].outputStart <= output { lower = middle }
            else { upper = middle - 1 }
        }
        return segments[lower].sourceSeconds(at: output)
    }
}

private final class ExportSessionLifecycle: @unchecked Sendable {
    private let session: AVAssetExportSession
    private let lock = NSLock()
    private var cancelled = false
    private var started = false

    init(session: AVAssetExportSession) { self.session = session }

    func start(continuation: CheckedContinuation<Void, Never>) {
        lock.lock()
        if cancelled {
            lock.unlock()
            continuation.resume()
            return
        }
        session.exportAsynchronously { continuation.resume() }
        started = true
        lock.unlock()
    }

    func cancel() {
        lock.lock()
        cancelled = true
        let shouldCancel = started
        lock.unlock()
        if shouldCancel { session.cancelExport() }
    }
}
