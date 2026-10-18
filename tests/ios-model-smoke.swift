// Compile with production EditorModels.swift, ProjectStorage.swift and MediaAnalysisRules.swift.
// These checks run on macOS; they do not replace iPhone media or UI tests.
import CoreGraphics
import Foundation

@main
struct IOSModelSmoke {
    static func main() throws {
        let root = FileManager.default.temporaryDirectory
            .appendingPathComponent("openvideo-model-check-\(UUID().uuidString)")
        let storage = ProjectStorage(rootURL: root)
        precondition(storage.lastProjectPreferenceKey != "openvideo.lastProjectID")
        precondition(storage.lastProjectPreferenceKey !=
                     ProjectStorage(rootURL: root.appendingPathComponent("other")).lastProjectPreferenceKey)
        precondition(ProjectStorage(rootURL: root.appendingPathComponent("openVideo"))
            .lastProjectPreferenceKey != "openvideo.lastProjectID")
        defer { try? FileManager.default.removeItem(at: root) }
        let source = root.appendingPathComponent("source.mp4")
        let bytes = Data([0, 1, 2, 3, 255])
        try bytes.write(to: source)
        let media = try storage.importMedia(from: source)
        let importedBytes = try Data(contentsOf: media)
        precondition(importedBytes == bytes)

        var edit = EditState()
        edit.audioMuted = true
        edit.zoomFactor = 2.25
        edit.zoomStartMicros = 750_000
        edit.zoomKeyframes = [.init(timeMicros: 0, value: 1), .init(timeMicros: 1_000_000, value: 3)]
        edit.focusPoint = .init(x: 0.3, y: 0.7)
        let box = DetectedBox(left: 0.1, top: 0.2, right: 0.4, bottom: 0.8,
                              label: "Person", score: 0.9)
        edit.followKeyframes = [.init(timeMicros: 0, box: box, zoomFactor: 1.6)]
        edit.followZoomMultiplier = 1.25
        edit.activeFilter = .cinema
        edit.filterIntensity = 0.85
        edit.colorAdjustments = .init(exposure: 0.1, contrast: 0.2, saturation: 0.3,
                                      temperature: 0.4, tint: 0.5, fade: 0.6)
        edit.playbackSpeed = 1.4
        edit.speedKeyframes = [.init(timeMicros: 0, value: 1), .init(timeMicros: 2_000_000, value: 2)]
        edit.aspectCrop = .ratio9x16
        edit.autoOptimizeEnabled = true
        edit.stabilizationEnabled = true
        edit.stabilizationKeyframes = [.init(timeMicros: 100_000, focusPoint: .init(x: 0.4, y: 0.6),
                                             zoomFactor: 1.1, intensity: 0.5)]
        edit.trimInMicros = 250_000
        edit.trimOutMicros = 1_750_000
        edit.textOverlay = .init(text: "Grüezi 🎬", size: 38, position: .center, font: .serif,
                                 startMicros: 300_000, endMicros: 1_500_000)
        edit.stickerOverlay = .init(sticker: "🚀", size: 60, position: .topLeft,
                                    startMicros: 400_000, endMicros: 1_250_000)
        var project = OpenVideoProject(name: "Grüezi 🎬", mediaFileName: media.lastPathComponent, edit: edit)
        project.createdAt = Date(timeIntervalSince1970: 1_700_000_000.123)
        project.modifiedAt = project.createdAt
        try storage.save(project)
        let reloaded = try ProjectStorage(rootURL: root).load(id: project.id)
        precondition(reloaded == project, "Project fields changed across storage and reopen")
        precondition(storage.summaries().map(\.id) == [project.id])
        // Decode the already shipped whole-second timestamp representation as well.
        let legacyFile = storage.projectsURL.appendingPathComponent("\(project.id).json")
        let originalJSON = try String(contentsOf: legacyFile, encoding: .utf8)
        try originalJSON.replacingOccurrences(of: ".123Z", with: "Z").write(to: legacyFile, atomically: true, encoding: .utf8)
        let legacy = try storage.load(id: project.id)
        precondition(legacy.createdAt.timeIntervalSince1970 == 1_700_000_000)
        try storage.save(project)
        print("PASS full edit/project round-trip, reopen, Unicode and media-byte copy")

        let renamed = try storage.rename(id: project.id, name: "  Mein Film 🎬  ")
        precondition(renamed.name == "Mein Film 🎬" && renamed.edit == project.edit)
        do { _ = try storage.rename(id: project.id, name: "  "); preconditionFailure("Blank name accepted") }
        catch ProjectStorage.StorageError.emptyName {}
        let copy = try storage.duplicate(id: project.id)
        precondition(copy.id != project.id && copy.name == "Mein Film 🎬 – Kopie")
        precondition(copy.mediaFileName == project.mediaFileName && copy.edit == project.edit)
        let reopenedCopy = try storage.load(id: copy.id)
        precondition(reopenedCopy.createdAt == copy.createdAt, "Millisecond creation timestamp changed")
        try storage.moveToTrash(id: project.id)
        precondition(storage.summaries().map(\.id) == [copy.id])
        precondition(ProjectStorage(rootURL: root).trashSummaries().map(\.id) == [project.id])
        let retainedMedia = try Data(contentsOf: media)
        precondition(retainedMedia == bytes)
        // A destination conflict must preserve both records and allow a later retry.
        try storage.save(project)
        do { try storage.restoreFromTrash(id: project.id); preconditionFailure("Restore overwrote an existing record") }
        catch {}
        precondition(storage.trashSummaries().count == 1)
        try FileManager.default.removeItem(at: storage.projectsURL.appendingPathComponent("\(project.id).json"))
        try storage.restoreFromTrash(id: project.id)
        let restored = try storage.load(id: project.id)
        precondition(restored.name == renamed.name)
        try storage.moveToTrash(id: copy.id)
        try storage.save(project)
        print("PASS rename/blank validation, duplicate identity/media, recoverable trash, reopen, conflict/retry")

        let longSamples = MediaAnalysisRules.sampleTimes(start: 123_456, end: 14_400_123_456,
                                                          step: 450_000, maximum: 120)
        precondition(longSamples.count == 120 && longSamples.first == 123_456 && longSamples.last == 14_400_123_456)
        precondition(zip(longSamples, longSamples.dropFirst()).allSatisfy { $0 < $1 })
        precondition(MediaAnalysisRules.sampleTimes(start: 5, end: 5, step: 450_000, maximum: 120) == [5])
        for (rgb, expected) in [([UInt8](arrayLiteral: 255, 0, 0, 255), FilterPreset.cool),
                                ([UInt8](arrayLiteral: 0, 0, 255, 255), FilterPreset.warm),
                                ([UInt8](arrayLiteral: 200, 200, 200, 255), FilterPreset.fade)] {
            let frame = AnalysisFrame(width: 1, height: 1, rgba: rgb)
            precondition(FrameStatistics.recommendation([frame.stats]).0 == expected)
            precondition(frame.stats.contrast == 0)
        }
        var previousPixels = [UInt8](repeating: 255, count: 256 * 256 * 4)
        for y in 0..<256 { for x in 0..<256 {
            let v = UInt8((x * 31 + y * 43 + x * y * 7) % 256)
            for channel in 0..<3 { previousPixels[(y * 256 + x) * 4 + channel] = v }
        } }
        var shiftedPixels = previousPixels
        for y in 0..<256 { for x in 0..<256 {
            let oldX = max(0, x - 4), oldY = min(255, y + 4)
            for channel in 0..<3 { shiftedPixels[(y * 256 + x) * 4 + channel] = previousPixels[(oldY * 256 + oldX) * 4 + channel] }
        } }
        let motion = MediaAnalysisRules.frameShift(previous: .init(width: 256, height: 256, rgba: previousPixels),
                                                   current: .init(width: 256, height: 256, rgba: shiftedPixels))
        precondition(motion.x == 0.016 && motion.y == -0.016, "Known image translation not recovered")
        print("PASS full-range bounded sampling, Android optimization branches, known two-axis frame motion")

        let points = edit.zoomKeyframes.reversed().map { $0 }
        precondition(ValueKeyframe.value(at: 500_000, in: points, fallback: 0) == 2)
        precondition(ValueKeyframe.value(at: -1, in: points, fallback: 0) == 1)
        precondition(ValueKeyframe.value(at: 2_000_000, in: points, fallback: 0) == 3)
        precondition(ValueKeyframe.value(at: 0, in: [], fallback: 1.4) == 1.4)
        for aspect in AspectRatio.allCases {
            for size in [CGSize(width: 1920, height: 1080), CGSize(width: 1081, height: 1921)] {
                let dimensions = size.exportDimensions(for: aspect)
                precondition(dimensions.width >= 2 && dimensions.height >= 2)
                precondition(dimensions.width % 2 == 0 && dimensions.height % 2 == 0)
                precondition(max(dimensions.width, dimensions.height) <= 1922)
            }
        }
        print("PASS keyframe boundaries/interpolation and all aspect-ratio dimensions")

        let export = storage.uniqueExportURL(baseName: " test/name ", extension: "mp4")
        try bytes.write(to: export)
        let second = storage.uniqueExportURL(baseName: " test/name ", extension: "mp4")
        precondition(second != export && second.lastPathComponent == "test_name_2.mp4")
        precondition(storage.uniqueExportURL(baseName: "  ", extension: "png").lastPathComponent.hasPrefix("export_"))
        precondition(storage.uniqueExportURL(baseName: " ._Film  Test.mp4 ", extension: "mp4").lastPathComponent == "Film_Test.mp4")
        let retained = try Data(contentsOf: export)
        precondition(retained == bytes)
        print("PASS export-name normalization, fallback and non-overwriting collisions")

        let projectFile = storage.projectsURL.appendingPathComponent("\(project.id).json")
        let savedData = try Data(contentsOf: projectFile)
        var mismatched = try JSONSerialization.jsonObject(with: savedData) as! [String: Any]
        mismatched["id"] = UUID().uuidString
        try JSONSerialization.data(withJSONObject: mismatched).write(to: projectFile)
        do {
            _ = try storage.load(id: project.id)
            preconditionFailure("Mismatched project identity was accepted")
        } catch ProjectStorage.StorageError.invalidProject {}
        try storage.save(project)
        var invalidFocus = try JSONSerialization.jsonObject(with: Data(contentsOf: projectFile)) as! [String: Any]
        var invalidEdit = invalidFocus["edit"] as! [String: Any]
        invalidEdit["focusPoint"] = ["x": 2.0, "y": 0.5]
        invalidFocus["edit"] = invalidEdit
        try JSONSerialization.data(withJSONObject: invalidFocus).write(to: projectFile)
        do { _ = try storage.load(id: project.id); preconditionFailure("Invalid normalized focus accepted") }
        catch is DecodingError {}
        try storage.save(project)
        var escaped = try JSONSerialization.jsonObject(with: Data(contentsOf: projectFile)) as! [String: Any]
        escaped["mediaFileName"] = "../source.mp4"
        try JSONSerialization.data(withJSONObject: escaped).write(to: projectFile)
        do { _ = try storage.load(id: project.id); preconditionFailure("Escaping media path accepted") }
        catch ProjectStorage.StorageError.invalidProject {}
        try Data("{broken".utf8).write(to: projectFile)
        do {
            _ = try storage.load(id: project.id)
            preconditionFailure("Malformed JSON was accepted")
        } catch is DecodingError {}
        precondition(storage.summaries().isEmpty)
        try storage.save(project)
        try FileManager.default.removeItem(at: media)
        do {
            _ = try storage.load(id: project.id)
            preconditionFailure("Missing media was accepted")
        } catch ProjectStorage.StorageError.missingMedia {}
        precondition(storage.summaries().map(\.id) == [project.id], "Missing media must remain selectable for visible load failure")
        print("PASS mismatched identity, malformed-project and missing-media recovery")
    }
}
