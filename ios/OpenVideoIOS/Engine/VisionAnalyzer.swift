import AVFoundation
import CoreImage
import Foundation
import Vision

final class AnalysisJob: @unchecked Sendable {
    private let lock = NSLock()
    private var cancelled = false
    var isCancelled: Bool { lock.lock(); defer { lock.unlock() }; return cancelled }
    func cancel() { lock.lock(); cancelled = true; lock.unlock() }
    func check() throws { if isCancelled { throw CancellationError() } }
}

final class VisionAnalyzer {
    enum AnalyzerError: LocalizedError {
        case noFrame
        case noObject

        var errorDescription: String? {
            switch self {
            case .noFrame: "Der Videoframe konnte nicht analysiert werden."
            case .noObject: "Kein geeignetes Objekt gefunden. Tippe direkt auf das Motiv."
            }
        }
    }

    private let queue = DispatchQueue(label: "com.openvideo.vision", qos: .userInitiated)

    @discardableResult
    func detectObjects(
        sourceURL: URL,
        at micros: Int64,
        completion: @escaping (Result<[DetectedBox], Error>) -> Void
    ) -> AnalysisJob {
        let job = AnalysisJob()
        queue.async {
            do {
                try job.check()
                let image = try Self.frame(sourceURL: sourceURL, micros: micros)
                var boxes: [DetectedBox] = []

                let humans = VNDetectHumanRectanglesRequest()
                humans.upperBodyOnly = false
                try? VNImageRequestHandler(cgImage: image, options: [:]).perform([humans])
                boxes += (humans.results ?? []).map {
                    Self.detectedBox(fromVision: $0.boundingBox, label: "Person", score: Double($0.confidence))
                }

                let saliency = VNGenerateObjectnessBasedSaliencyImageRequest()
                try VNImageRequestHandler(cgImage: image, options: [:]).perform([saliency])
                let observations = saliency.results?.first?.salientObjects ?? []
                boxes += observations.map {
                    Self.detectedBox(fromVision: $0.boundingBox, label: "Objekt", score: Double($0.confidence))
                }

                let unique = boxes
                    .filter { $0.area > 0.004 }
                    .sorted { $0.score * sqrt($0.area) > $1.score * sqrt($1.area) }
                    .reduce(into: [DetectedBox]()) { result, box in
                        if !result.contains(where: { Self.iou($0, box) > 0.62 }) {
                            result.append(box)
                        }
                    }
                    .prefix(6)
                DispatchQueue.main.async {
                    guard !job.isCancelled else { return }

                    unique.isEmpty
                        ? completion(.failure(AnalyzerError.noObject))
                        : completion(.success(Array(unique)))
                }
            } catch {
                DispatchQueue.main.async {
                    guard !job.isCancelled else { return }
                    completion(.failure(error))
                }
            }
        }
        return job
    }

    @discardableResult
    func trackObject(
        sourceURL: URL,
        initial: DetectedBox,
        startMicros: Int64,
        endMicros: Int64,
        progress: @escaping (Double) -> Void,
        completion: @escaping (Result<[FollowKeyframe], Error>) -> Void
    ) -> AnalysisJob {
        let job = AnalysisJob()
        queue.async {
            do {
                try job.check()
                let times = MediaAnalysisRules.sampleTimes(start: startMicros, end: endMicros, step: 300_000, maximum: 160)
                let sampleCount = times.count
                let sequence = VNSequenceRequestHandler()
                var observation = VNDetectedObjectObservation(
                    boundingBox: Self.visionRect(from: initial)
                )
                var results: [FollowKeyframe] = []
                for (index, time) in times.enumerated() {
                    try job.check()
                    let image = try Self.frame(sourceURL: sourceURL, micros: time)
                    let request = VNTrackObjectRequest(detectedObjectObservation: observation)
                    request.trackingLevel = .accurate
                    try sequence.perform([request], on: image)
                    guard let tracked = request.results?.first as? VNDetectedObjectObservation,
                          tracked.confidence >= 0.18 else { break }
                    observation = tracked
                    let box = Self.detectedBox(
                        fromVision: tracked.boundingBox,
                        label: initial.label,
                        score: Double(tracked.confidence)
                    )
                    results.append(FollowKeyframe(timeMicros: time, box: box, zoomFactor: box.recommendedFollowZoom))
                    DispatchQueue.main.async {
                    guard !job.isCancelled else { return }
                    progress(Double(index + 1) / Double(sampleCount))
                    }
                }
                guard results.count >= 2 else { throw AnalyzerError.noObject }
                let smoothed = MediaAnalysisRules.smoothFollow(results)
                DispatchQueue.main.async {
                    guard !job.isCancelled else { return }
                    completion(.success(smoothed))
                }
            } catch {
                DispatchQueue.main.async {
                    guard !job.isCancelled else { return }
                    completion(.failure(error))
                }
            }
        }
        return job
    }

    @discardableResult
    func stabilizationPath(
        sourceURL: URL,
        startMicros: Int64,
        endMicros: Int64,
        progress: @escaping (Double) -> Void,
        completion: @escaping (Result<[StabilizationKeyframe], Error>) -> Void
    ) -> AnalysisJob {
        let job = AnalysisJob()
        queue.async {
            do {
                try job.check()
                let times = MediaAnalysisRules.sampleTimes(start: startMicros, end: endMicros, step: 450_000, maximum: 120)
                var previous = try AnalysisFrame(image: Self.frame(sourceURL: sourceURL, micros: times[0]))
                var path = [StabilizationKeyframe(timeMicros: times[0], focusPoint: .init(x: 0.5, y: 0.5), zoomFactor: 1.1, intensity: 0)]
                var cumulativeX = 0.0, cumulativeY = 0.0, smoothX = 0.0, smoothY = 0.0
                for (index, time) in times.dropFirst().enumerated() {
                    try job.check()
                    let current = try AnalysisFrame(image: Self.frame(sourceURL: sourceURL, micros: time))
                    let motion = MediaAnalysisRules.frameShift(previous: previous, current: current)
                    cumulativeX = (cumulativeX + motion.x).clamped(to: -0.25...0.25)
                    cumulativeY = (cumulativeY + motion.y).clamped(to: -0.25...0.25)
                    smoothX += (cumulativeX - smoothX) * 0.18
                    smoothY += (cumulativeY - smoothY) * 0.18
                    let shakeX = (cumulativeX - smoothX).clamped(to: -0.11...0.11)
                    let shakeY = (cumulativeY - smoothY).clamped(to: -0.11...0.11)
                    let intensity = hypot(shakeX, shakeY).clamped(to: 0...0.16)
                    let zoom = (1.08 + intensity * 2.4 + hypot(motion.x, motion.y).clamped(to: 0...0.08) * 1.25).clamped(to: 1.08...1.34)
                    path.append(.init(timeMicros: time,
                        focusPoint: .init(x: (0.5 + shakeX * 1.65).clamped(to: 0.34...0.66),
                                          y: (0.5 + shakeY * 1.65).clamped(to: 0.34...0.66)),
                        zoomFactor: zoom, intensity: (zoom - 1) / 0.34))
                    previous = current
                    DispatchQueue.main.async {
                    guard !job.isCancelled else { return }
                    progress(Double(index + 1) / Double(max(1, times.count - 1)))
                    }
                }
                path = MediaAnalysisRules.smoothStabilization(path)
                DispatchQueue.main.async {
                    guard !job.isCancelled else { return }
                    completion(.success(path))
                }
            } catch {
                DispatchQueue.main.async {
                    guard !job.isCancelled else { return }
                    completion(.failure(error))
                }
            }
        }
        return job
    }

    @discardableResult
    func suggestedFilter(
        sourceURL: URL,
        startMicros: Int64,
        endMicros: Int64,
        progress: @escaping (Double) -> Void,
        completion: @escaping (Result<(FilterPreset, Double), Error>) -> Void
    ) -> AnalysisJob {
        let job = AnalysisJob()
        queue.async {
            do {
                try job.check()
                let span = max(0, endMicros - startMicros)
                let times = (0..<18).map { startMicros + span * Int64($0) / 17 }
                var stats: [FrameStatistics] = []
                for (index, time) in times.enumerated() {
                    try job.check()
                    stats.append(try AnalysisFrame(image: Self.frame(sourceURL: sourceURL, micros: time)).stats)
                    DispatchQueue.main.async {
                    guard !job.isCancelled else { return }
                    progress(Double(index + 1) / Double(times.count))
                    }
                }
                let recommendation = FrameStatistics.recommendation(stats)
                DispatchQueue.main.async {
                    guard !job.isCancelled else { return }
                    completion(.success(recommendation))
                }
            } catch {
                DispatchQueue.main.async {
                    guard !job.isCancelled else { return }
                    completion(.failure(error))
                }
            }
        }
        return job
    }

    private static func frame(sourceURL: URL, micros: Int64) throws -> CGImage {
        let generator = AVAssetImageGenerator(asset: AVURLAsset(url: sourceURL))
        generator.appliesPreferredTrackTransform = true
        generator.maximumSize = CGSize(width: 640, height: 640)
        generator.requestedTimeToleranceBefore = CMTime(value: 1, timescale: 15)
        generator.requestedTimeToleranceAfter = CMTime(value: 1, timescale: 15)
        return try generator.copyCGImage(
            at: CMTime(value: micros, timescale: 1_000_000),
            actualTime: nil
        )
    }

    private static func detectedBox(fromVision rect: CGRect, label: String, score: Double) -> DetectedBox {
        DetectedBox(
            left: Double(rect.minX),
            top: 1 - Double(rect.maxY),
            right: Double(rect.maxX),
            bottom: 1 - Double(rect.minY),
            label: label,
            score: score
        )
    }

    private static func visionRect(from box: DetectedBox) -> CGRect {
        CGRect(
            x: box.left,
            y: 1 - box.bottom,
            width: box.right - box.left,
            height: box.bottom - box.top
        )
    }

    private static func iou(_ lhs: DetectedBox, _ rhs: DetectedBox) -> Double {
        let intersectionWidth = max(0, min(lhs.right, rhs.right) - max(lhs.left, rhs.left))
        let intersectionHeight = max(0, min(lhs.bottom, rhs.bottom) - max(lhs.top, rhs.top))
        let intersection = intersectionWidth * intersectionHeight
        return intersection / max(0.000001, lhs.area + rhs.area - intersection)
    }

}
