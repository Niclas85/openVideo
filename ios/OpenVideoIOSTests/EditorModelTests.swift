import AVFoundation
import CoreGraphics
import XCTest
@testable import OpenVideoIOS

final class EditorModelTests: XCTestCase {
    func testPrepareOwnedLongFixtureForCancellationUI() async throws {
        guard let rootName = ProcessInfo.processInfo.environment["OPENVIDEO_LONG_CANCEL_ROOT"], rootName.hasPrefix("openVideoUITests-cancel-long10-") else {
            throw XCTSkip("Requires explicitly provisioned owned cancellation fixture")
        }
        let external = ProjectStorage(rootName: rootName)
        let seed = external.mediaURL.appendingPathComponent("owned120.mp4")
        let storage = ProjectStorage(rootName: rootName + "-app")
        XCTAssertTrue(FileManager.default.fileExists(atPath: seed.path))
        let copied = try storage.importMedia(from: seed)
        let asset = AVURLAsset(url: copied)
        let duration = try await asset.load(.duration).seconds
        XCTAssertEqual(duration, 120, accuracy: 0.1)
        var probe = EditState()
        probe.trimOutMicros = 5_000_000
        probe.aspectCrop = .ratio9x16
        probe.activeFilter = .cinema
        probe.playbackSpeed = 0.25
        let output = FileManager.default.temporaryDirectory.appendingPathComponent("owned-fixture-probe-\(UUID()).mp4")
        let prepared = OpenVideoProject(name: "App-kopierter Abbruchtest", mediaFileName: copied.lastPathComponent)
        try storage.save(prepared)
        let writeProbe = storage.exportsURL.appendingPathComponent("owned-write-probe.txt")
        try Data("owned".utf8).write(to: writeProbe)
        XCTAssertEqual(try String(contentsOf: writeProbe, encoding: .utf8), "owned")
        try FileManager.default.removeItem(at: writeProbe)
        print("Storage write/read/delete passed")
        print("Fixture paths:", copied.path, output.path)
        XCTAssertTrue(FileManager.default.fileExists(atPath: storage.exportsURL.path))
        _ = try await VideoExporter().export(sourceURL: copied, edit: probe, destinationURL: output, progress: { _ in })
        let renderedDuration = try await AVURLAsset(url: output).load(.duration).seconds
        XCTAssertEqual(renderedDuration, 20, accuracy: 0.2)
        print("Prepared cancellation project:", prepared.id)
    }

    func testAndroidUTF16TextBudgetsAndProjectNamePersistence() throws {
        let emoji = String(repeating: "😀", count: 70)
        XCTAssertEqual(AndroidTextRules.prefix(emoji, utf16Limit: 60), String(repeating: "😀", count: 30))
        XCTAssertEqual(AndroidTextRules.prefix(String(repeating: "e\u{0301}", count: 31), utf16Limit: 60).utf16.count, 60)
        XCTAssertEqual(AndroidTextRules.prefix(String(repeating: "a", count: 59) + "😀", utf16Limit: 60),
                       String(repeating: "a", count: 59) + "\u{FFFD}")
        XCTAssertEqual(AndroidTextRules.trimmed("\u{00A0}\u{2007}Film\u{202F}\u{3000}"), "Film")
        XCTAssertEqual(AndroidTextRules.trimmed("\u{0085}Film\u{0085}"), "\u{0085}Film\u{0085}")
        XCTAssertEqual(AndroidTextRules.trimmed("\u{200B}Film\u{200B}"), "\u{200B}Film\u{200B}")
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("openvideo-unicode-\(UUID())")
        defer { try? FileManager.default.removeItem(at: root) }
        let storage = ProjectStorage(rootURL: root)
        let media = storage.mediaURL.appendingPathComponent("fixture.mp4")
        try Data([0, 1, 2, 3]).write(to: media)
        let project = OpenVideoProject(name: "Original", mediaFileName: media.lastPathComponent)
        try storage.save(project)
        let renamed = try storage.rename(id: project.id, name: "\u{00A0}" + emoji + "\u{3000}")
        XCTAssertEqual(renamed.name, String(repeating: "😀", count: 50))
        XCTAssertEqual(try storage.load(id: project.id).name, renamed.name)
        let copy = try storage.duplicate(id: project.id)
        XCTAssertEqual(copy.name, String(repeating: "😀", count: 45) + " – Kopie")
        XCTAssertEqual(try storage.load(id: copy.id).name, copy.name)
    }

    func testFullVideoWithoutAudioExportsWithDefaultSettings() async throws {
        let source = try XCTUnwrap(Bundle.main.url(forResource: "people_sample", withExtension: "mp4"))
        let destination = FileManager.default.temporaryDirectory
            .appendingPathComponent("openvideo-silent-\(UUID().uuidString).mp4")
        defer { try? FileManager.default.removeItem(at: destination) }
        _ = try await VideoExporter().export(sourceURL: source, edit: EditState(),
                                             destinationURL: destination, progress: { _ in })
        let output = AVURLAsset(url: destination)
        let duration = try await output.load(.duration)
        let tracks = try await output.loadTracks(withMediaType: .audio)
        XCTAssertEqual(duration.seconds, 10, accuracy: 0.08)
        XCTAssertTrue(tracks.isEmpty)
        _ = try await AVAssetImageGenerator(asset: output)
            .image(at: CMTime(seconds: 9.9, preferredTimescale: 600))
    }

    func testExportPreservesRealAudioAndMuteRemovesIt() async throws {
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("openvideo-audio-\(UUID().uuidString)")
        try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: root) }
        let tone = root.appendingPathComponent("tone.wav")
        try Self.writeTone(to: tone)
        print("Audio fixture written:", try tone.resourceValues(forKeys: [.fileSizeKey]).fileSize ?? 0)
        let source = try XCTUnwrap(Bundle.main.url(forResource: "people_sample", withExtension: "mp4"))
        let videoAsset = AVURLAsset(url: source)
        let audioAsset = AVURLAsset(url: tone)
        defer { withExtendedLifetime((videoAsset, audioAsset)) {} }
        let sourceVideos = try await videoAsset.loadTracks(withMediaType: .video)
        let sourceAudios = try await audioAsset.loadTracks(withMediaType: .audio)
        print("Audio fixture tracks loaded:", sourceAudios.count)
        let sourceVideo = try XCTUnwrap(sourceVideos.first)
        let sourceAudio = try XCTUnwrap(sourceAudios.first)
        let composition = AVMutableComposition()
        let range = CMTimeRange(start: .zero, duration: CMTime(seconds: 1, preferredTimescale: 600))
        let video = try XCTUnwrap(composition.addMutableTrack(withMediaType: .video, preferredTrackID: kCMPersistentTrackID_Invalid))
        let audio = try XCTUnwrap(composition.addMutableTrack(withMediaType: .audio, preferredTrackID: kCMPersistentTrackID_Invalid))
        try video.insertTimeRange(range, of: sourceVideo, at: .zero)
        try audio.insertTimeRange(range, of: sourceAudio, at: .zero)
        let fixture = root.appendingPathComponent("with-audio.mov")
        let mux = try XCTUnwrap(AVAssetExportSession(asset: composition, presetName: AVAssetExportPresetPassthrough))
        mux.outputURL = fixture
        mux.outputFileType = .mov
        await mux.export()
        print("Audio fixture mux:", mux.status.rawValue, String(describing: mux.error))
        XCTAssertEqual(mux.status, .completed, mux.error?.localizedDescription ?? "Fixture mux failed")
        let inputAudio = try await AVURLAsset(url: fixture).loadTracks(withMediaType: .audio)
        XCTAssertEqual(inputAudio.count, 1)
        for muted in [false, true] {
            print("Export audio muted:", muted)
            var edit = EditState()
            edit.audioMuted = muted
            if !muted { edit.playbackSpeed = 2 }
            let destination = root.appendingPathComponent(muted ? "muted.mp4" : "audible.mp4")
            _ = try await VideoExporter().export(sourceURL: fixture, edit: edit,
                                                 destinationURL: destination, progress: { _ in })
            let outputAudio = try await AVURLAsset(url: destination).loadTracks(withMediaType: .audio)
            XCTAssertEqual(outputAudio.count, muted ? 0 : 1)
            if !muted {
                let frequency = try await Self.frequency(of: destination)
                XCTAssertEqual(frequency, 440, accuracy: 15)
            }
        }
    }

    private static func frequency(of url: URL) async throws -> Double {
        let asset = AVURLAsset(url: url)
        let tracks = try await asset.loadTracks(withMediaType: .audio)
        let track = try XCTUnwrap(tracks.first)
        let reader = try AVAssetReader(asset: asset)
        let output = AVAssetReaderTrackOutput(track: track, outputSettings: [
            AVFormatIDKey: kAudioFormatLinearPCM, AVSampleRateKey: 44_100,
            AVNumberOfChannelsKey: 1, AVLinearPCMBitDepthKey: 32,
            AVLinearPCMIsFloatKey: true, AVLinearPCMIsNonInterleaved: false])
        reader.add(output); XCTAssertTrue(reader.startReading())
        var samples: [Float] = []
        while let sample = output.copyNextSampleBuffer() {
            guard let block = CMSampleBufferGetDataBuffer(sample) else { continue }
            let length = CMBlockBufferGetDataLength(block)
            var bytes = Data(count: length)
            let status = bytes.withUnsafeMutableBytes { raw in
                CMBlockBufferCopyDataBytes(block, atOffset: 0, dataLength: length, destination: raw.baseAddress!)
            }
            XCTAssertEqual(status, kCMBlockBufferNoErr)
            bytes.withUnsafeBytes { raw in samples.append(contentsOf: raw.bindMemory(to: Float.self)) }
        }
        XCTAssertEqual(reader.status, .completed)
        let first = 4_410, last = min(samples.count, 17_640)
        XCTAssertGreaterThan(last, first + 4_410)
        guard last > first + 1 else { return 0 }
        let segment = Array(samples[first..<last])
        let crossings = zip(segment, segment.dropFirst()).filter { ($0 >= 0) != ($1 >= 0) }.count
        return Double(crossings) * 44_100 / (2 * Double(segment.count - 1))
    }

    private static func writeTone(to url: URL) throws {
        let format = try XCTUnwrap(AVAudioFormat(standardFormatWithSampleRate: 44_100, channels: 1))
        let buffer = try XCTUnwrap(AVAudioPCMBuffer(pcmFormat: format, frameCapacity: 44_100))
        buffer.frameLength = 44_100
        let channel = try XCTUnwrap(buffer.floatChannelData?.pointee)
        for index in 0..<44_100 { channel[index] = Float(sin(Double(index) * 2 * .pi * 440 / 44_100) * 0.05) }
        let settings: [String: Any] = [AVFormatIDKey: kAudioFormatLinearPCM, AVSampleRateKey: 44_100,
                                      AVNumberOfChannelsKey: 1, AVLinearPCMBitDepthKey: 16,
                                      AVLinearPCMIsFloatKey: false, AVLinearPCMIsBigEndianKey: false]
        let file = try AVAudioFile(forWriting: url, settings: settings)
        try file.write(from: buffer)
        if #available(iOS 18.0, *) { file.close() }
    }

    func testCancelledExportRemovesPartialOutput() async throws {
        let source = try XCTUnwrap(Bundle.main.url(forResource: "people_sample", withExtension: "mp4"))
        let destination = FileManager.default.temporaryDirectory
            .appendingPathComponent("openvideo-cancel-\(UUID().uuidString).mp4")
        defer { try? FileManager.default.removeItem(at: destination) }
        var edit = EditState()
        edit.trimOutMicros = 5_000_000
        edit.playbackSpeed = 0.25
        edit.activeFilter = .cinema
        edit.audioMuted = true
        let started = expectation(description: "Export reports progress")
        started.assertForOverFulfill = false
        let task = Task {
            try await VideoExporter().export(sourceURL: source, edit: edit,
                                              destinationURL: destination, progress: { _ in started.fulfill() })
        }
        await fulfillment(of: [started], timeout: 10)
        task.cancel()
        do {
            _ = try await task.value
            XCTFail("Cancelled export unexpectedly completed")
        } catch is CancellationError {}
        XCTAssertFalse(FileManager.default.fileExists(atPath: destination.path))
    }

    func testExportPreservesSpeedCurveInsteadOfAveragingIt() async throws {
        let source = try XCTUnwrap(Bundle.main.url(forResource: "people_sample", withExtension: "mp4"))
        let destination = FileManager.default.temporaryDirectory
            .appendingPathComponent("openvideo-ramp-\(UUID().uuidString).mp4")
        defer { try? FileManager.default.removeItem(at: destination) }
        var edit = EditState()
        edit.trimOutMicros = 2_000_000
        edit.audioMuted = true
        edit.speedKeyframes = [.init(timeMicros: 0, value: 0.25),
                               .init(timeMicros: 2_000_000, value: 4)]
        _ = try await VideoExporter().export(sourceURL: source, edit: edit,
                                             destinationURL: destination, progress: { _ in })
        let output = AVURLAsset(url: destination)
        let duration = try await output.load(.duration)
        // Integral of 1 / easeInOut(0.25 ... 4) over two source seconds.
        // A single midpoint-speed segment incorrectly produces about 0.94 s.
        XCTAssertEqual(duration.seconds, 2.08886164, accuracy: 0.04)
        let generator = AVAssetImageGenerator(asset: output)
        _ = try await generator.image(at: CMTime(seconds: duration.seconds - 0.05, preferredTimescale: 600))
    }

    @MainActor
    func testTrimClampsLikeAndroidAndPreservesUndo() async throws {
        let productionSession = UserDefaults.standard.string(forKey: "openvideo.lastProjectID")
        let storage = ProjectStorage(rootName: "openVideoTrimTests-\(UUID().uuidString)")
        defer {
            try? FileManager.default.removeItem(at: storage.rootURL)
            UserDefaults.standard.removeObject(forKey: storage.lastProjectPreferenceKey)
        }
        let model = EditorViewModel(storage: storage)
        model.loadTestVideo()
        for _ in 0..<100 where model.durationMicros == 0 {
            try await Task.sleep(for: .milliseconds(50))
        }
        XCTAssertGreaterThan(model.durationMicros, 500_000)
        model.seek(toMicros: 0)
        model.markTrimOut()
        XCTAssertEqual(model.edit.trimOutMicros, 500_000)
        model.seek(toMicros: model.durationMicros)
        model.markTrimIn()
        XCTAssertEqual(model.edit.trimInMicros, 0)
        model.clearTrim()
        XCTAssertEqual(model.trimEndMicros, model.durationMicros)
        model.undo()
        XCTAssertEqual(model.edit.trimOutMicros, 500_000)
        XCTAssertEqual(UserDefaults.standard.string(forKey: "openvideo.lastProjectID"), productionSession)
        XCTAssertNotNil(UserDefaults.standard.string(forKey: storage.lastProjectPreferenceKey))
    }

    func testTrimmedMutedVideoExportProducesPlayableResult() async throws {
        let source = try XCTUnwrap(Bundle.main.url(forResource: "people_sample", withExtension: "mp4"))
        let destination = FileManager.default.temporaryDirectory
            .appendingPathComponent("openvideo-video-\(UUID().uuidString).mp4")
        defer { try? FileManager.default.removeItem(at: destination) }
        var edit = EditState()
        edit.trimInMicros = 250_000
        edit.trimOutMicros = 1_250_000
        edit.playbackSpeed = 2
        edit.audioMuted = true
        edit.aspectCrop = .ratio1x1
        _ = try await VideoExporter().export(sourceURL: source, edit: edit,
                                             destinationURL: destination, progress: { _ in })
        let output = AVURLAsset(url: destination)
        let duration = try await output.load(.duration)
        XCTAssertEqual(duration.seconds, 0.5, accuracy: 0.08)
        let videos = try await output.loadTracks(withMediaType: .video)
        let audio = try await output.loadTracks(withMediaType: .audio)
        XCTAssertEqual(videos.count, 1)
        XCTAssertTrue(audio.isEmpty)
        let size = try await XCTUnwrap(videos.first).load(.naturalSize)
        XCTAssertEqual(size.width, size.height)
    }

    func testKeyframeInterpolationMatchesEaseInOutContract() {
        let points = [
            ValueKeyframe(timeMicros: 0, value: 1),
            ValueKeyframe(timeMicros: 1_000_000, value: 3),
        ]
        XCTAssertEqual(ValueKeyframe.value(at: 0, in: points, fallback: 0), 1, accuracy: 0.0001)
        XCTAssertEqual(ValueKeyframe.value(at: 500_000, in: points, fallback: 0), 2, accuracy: 0.0001)
        XCTAssertEqual(ValueKeyframe.value(at: 1_000_000, in: points, fallback: 0), 3, accuracy: 0.0001)
    }

    func testExportDimensionsRemainEvenAndBounded() {
        let source = CGSize(width: 1920, height: 1080)
        XCTAssertEqual(source.exportDimensions(for: .ratio9x16), ExportDimensions(width: 1080, height: 1920))
        XCTAssertEqual(source.exportDimensions(for: .ratio1x1), ExportDimensions(width: 1080, height: 1080))
        XCTAssertEqual(source.exportDimensions(for: .ratio21x9), ExportDimensions(width: 1920, height: 824))
    }

    func testExportNameEdgeCasesNeverOverwriteExistingOutput() throws {
        let storage = ProjectStorage(rootName: "openVideoNames-\(UUID())")
        defer { try? FileManager.default.removeItem(at: storage.rootURL) }
        for name in ["", "   ", "../..", "🎬 Film / Test.mp4", "clip.mp4", String(repeating: "x", count: 200)] {
            let first = storage.uniqueExportURL(baseName: name, extension: "mp4")
            XCTAssertEqual(first.deletingLastPathComponent().standardizedFileURL, storage.exportsURL.standardizedFileURL)
            XCTAssertEqual(first.pathExtension, "mp4")
            XCTAssertFalse(first.lastPathComponent.hasSuffix(".mp4.mp4"))
            XCTAssertLessThanOrEqual(first.lastPathComponent.count, 84)
            let sentinel = Data("existing export must survive".utf8)
            try sentinel.write(to: first)
            let second = storage.uniqueExportURL(baseName: name, extension: "mp4")
            XCTAssertNotEqual(first, second)
            XCTAssertEqual(try Data(contentsOf: first), sentinel)
        }
    }

    func testWorkspaceBackupExclusionAndMissingMediaRecovery() throws {
        let storage = ProjectStorage(rootName: "openVideoBoundary-\(UUID())")
        defer { try? FileManager.default.removeItem(at: storage.rootURL) }
        XCTAssertEqual(try storage.rootURL.resourceValues(forKeys: [.isExcludedFromBackupKey]).isExcludedFromBackup, true)
        var project = OpenVideoProject(name: "Boundary", mediaFileName: "missing.mp4", edit: EditState())
        try storage.save(project)
        XCTAssertThrowsError(try storage.load(id: project.id))
        let source = try XCTUnwrap(Bundle.main.url(forResource: "people_sample", withExtension: "mp4"))
        let imported = try storage.importMedia(from: source)
        project.mediaFileName = imported.lastPathComponent
        try storage.save(project)
        XCTAssertEqual(try storage.load(id: project.id), project)
        XCTAssertEqual(try Data(contentsOf: imported), try Data(contentsOf: source))
        project.mediaFileName = "../outside.mp4"
        try storage.save(project)
        XCTAssertThrowsError(try storage.load(id: project.id))
    }

    func testProjectRoundTripPreservesAllEditState() throws {
        var edit = EditState()
        edit.audioMuted = true
        edit.zoomFactor = 2.25
        edit.aspectCrop = .ratio9x16
        edit.activeFilter = .cinema
        edit.textOverlay = TextOverlayState(text: "Hallo")
        edit.stickerOverlay = StickerOverlayState(sticker: "🚀")
        let project = OpenVideoProject(name: "Test", mediaFileName: "fixture.mp4", edit: edit)
        let data = try JSONEncoder().encode(project)
        let decoded = try JSONDecoder().decode(OpenVideoProject.self, from: data)
        XCTAssertEqual(decoded, project)
    }

    func testEditedFrameExportFromBundledFixture() async throws {
        let source = try XCTUnwrap(Bundle.main.url(forResource: "people_sample", withExtension: "mp4"))
        let destination = FileManager.default.temporaryDirectory
            .appendingPathComponent("openvideo-frame-\(UUID().uuidString).png")
        defer { try? FileManager.default.removeItem(at: destination) }

        var edit = EditState()
        edit.aspectCrop = .ratio9x16
        edit.activeFilter = .cinema
        edit.filterIntensity = 0.8
        edit.textOverlay = TextOverlayState(text: "openVideo")
        _ = try await VideoExporter().exportFrame(
            sourceURL: source,
            edit: edit,
            sourceMicros: 250_000,
            destinationURL: destination
        )

        let values = try destination.resourceValues(forKeys: [.fileSizeKey])
        XCTAssertGreaterThan(values.fileSize ?? 0, 1_000)
    }
}
