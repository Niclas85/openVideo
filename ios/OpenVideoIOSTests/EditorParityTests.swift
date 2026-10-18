import AVFoundation
import CoreImage
import XCTest
@testable import OpenVideoIOS

@MainActor
final class EditorParityTests: XCTestCase {
    private func editor() async throws -> (EditorViewModel, ProjectStorage) {
        let storage = ProjectStorage(rootName: "openVideoParity-\(UUID())")
        let model = EditorViewModel(storage: storage)
        model.loadTestVideo()
        for _ in 0..<200 where !model.hasVideo { try await Task.sleep(for: .milliseconds(50)) }
        XCTAssertTrue(model.hasVideo, model.message ?? "Fixture did not load")
        model.pauseForBackground(); model.seek(toMicros: 0)
        return (model, storage)
    }

    private func clean(_ model: EditorViewModel, _ storage: ProjectStorage) {
        model.pauseForBackground()
        try? FileManager.default.removeItem(at: storage.rootURL)
        UserDefaults.standard.removeObject(forKey: storage.lastProjectPreferenceKey)
    }

    func testPendingColorPreviewCannotOverwriteOriginalOrNewSource() async throws {
        let (model, storage) = try await editor()
        defer { clean(model, storage) }
        model.setFilter(.warm)
        try await Task.sleep(for: .milliseconds(110))
        model.toggleOriginalPreview()
        try await Task.sleep(for: .milliseconds(400))
        XCTAssertTrue(model.previewOriginal)
        XCTAssertNil(model.player.currentItem?.videoComposition)
        model.toggleOriginalPreview()
        model.setFilter(.mono)
        let previous = model.player.currentItem
        let previousID = model.project?.id
        model.loadTestVideo()
        for _ in 0..<200 where !model.hasVideo || model.project?.id == previousID {
            try await Task.sleep(for: .milliseconds(50))
        }
        model.pauseForBackground()
        try await Task.sleep(for: .milliseconds(400))
        XCTAssertTrue(model.hasVideo)
        XCTAssertFalse(model.player.currentItem === previous)
        XCTAssertEqual(model.edit.activeFilter, .none)
        XCTAssertFalse(model.previewOriginal)
    }

    func testCorruptSavedProjectPreservesCurrentEditorAndCanRecover() async throws {
        let (model, storage) = try await editor()
        defer { clean(model, storage) }
        model.setFilter(.warm)
        let currentID = model.project?.id
        let currentEdit = model.edit
        let currentItem = model.player.currentItem
        let invalidID = UUID()
        let record = storage.projectsURL.appendingPathComponent("\(invalidID.uuidString).json")
        try Data("{broken".utf8).write(to: record, options: .atomic)
        model.loadProject(id: invalidID)
        XCTAssertEqual(model.project?.id, currentID)
        XCTAssertEqual(model.edit, currentEdit)
        XCTAssertTrue(model.player.currentItem === currentItem)
        XCTAssertTrue(model.message?.hasPrefix("Projekt konnte nicht geladen werden") == true)
        var repaired = try XCTUnwrap(model.project)
        repaired.id = invalidID; repaired.name = "Recovered test record"; repaired.edit = currentEdit
        try storage.save(repaired)
        model.loadProject(id: invalidID)
        for _ in 0..<200 where !model.hasVideo { try await Task.sleep(for: .milliseconds(50)) }
        XCTAssertEqual(model.project?.id, invalidID)
        XCTAssertEqual(model.edit.activeFilter, .warm)
        XCTAssertTrue(model.hasVideo)
        XCTAssertEqual(model.player.rate, 0)
    }

    func testRapidSavedProjectLoadsStayPausedAcrossPeriodicUpdates() async throws {
        let (model, storage) = try await editor()
        defer { clean(model, storage) }
        let id = try XCTUnwrap(model.project?.id)
        for _ in 0..<8 {
            model.togglePlayPause()
            try await Task.sleep(for: .milliseconds(80))
            model.loadProject(id: id)
            for _ in 0..<200 where !model.hasVideo { try await Task.sleep(for: .milliseconds(50)) }
            XCTAssertTrue(model.hasVideo)
            for _ in 0..<10 {
                try await Task.sleep(for: .milliseconds(50))
                XCTAssertEqual(model.player.rate, 0, "Periodic observation must not restart a loaded project")
            }
        }
    }

    func testNewImportAutoplaysAndSavedProjectLoadsPaused() async throws {
        let storage = ProjectStorage(rootName: "openVideoAutoplay-\(UUID())")
        let model = EditorViewModel(storage: storage)
        defer { clean(model, storage) }
        model.loadTestVideo()
        for _ in 0..<200 where !model.hasVideo { try await Task.sleep(for: .milliseconds(50)) }
        XCTAssertTrue(model.hasVideo)
        XCTAssertGreaterThan(model.player.rate, 0)
        model.pauseForBackground()
        let id = try XCTUnwrap(model.project?.id)
        model.loadProject(id: id)
        for _ in 0..<200 where !model.hasVideo { try await Task.sleep(for: .milliseconds(50)) }
        XCTAssertTrue(model.hasVideo)
        XCTAssertEqual(model.player.rate, 0)
    }

    func testPresetContractsMatchAndroid() async throws {
        let (model, storage) = try await editor()
        defer { clean(model, storage) }
        model.setZoom(2); model.finishContinuousEdit()
        model.applyPreset(.reels)
        XCTAssertEqual(model.edit.aspectCrop, .ratio9x16)
        XCTAssertEqual(model.edit.activeFilter, .vivid)
        XCTAssertEqual(model.edit.filterIntensity, 0.75)
        XCTAssertEqual(model.edit.zoomFactor, 2, "Android presets preserve zoom")
        model.applyPreset(.youtube)
        XCTAssertEqual(model.edit.aspectCrop, .ratio16x9)
        XCTAssertEqual(model.edit.activeFilter, .none)
        XCTAssertEqual(model.edit.filterIntensity, 1)
        model.applyPreset(.cinematic)
        XCTAssertEqual(model.edit.aspectCrop, .ratio21x9)
        XCTAssertEqual(model.edit.activeFilter, .vintage)
        XCTAssertEqual(model.edit.filterIntensity, 0.7)
        XCTAssertEqual(model.edit.playbackSpeed, 0.9)
        model.seek(toMicros: 2_000_000)
        model.applyPreset(.fastCut)
        XCTAssertEqual(model.edit.playbackSpeed, 1.35)
        XCTAssertEqual(model.edit.speedKeyframes.map(\.timeMicros), [1_400_000, 2_000_000, 2_900_000])
        XCTAssertEqual(model.edit.speedKeyframes.map(\.value), [1, 1.35, 1])
        XCTAssertEqual(model.edit.activeFilter, .vintage, "Fast Cut must preserve the current filter")
        model.undo()
        XCTAssertTrue(model.edit.speedKeyframes.isEmpty)
        XCTAssertEqual(model.edit.playbackSpeed, 0.9)
        model.redo()
        XCTAssertEqual(model.edit.speedKeyframes.count, 3)
    }

    func testOverlayRangesLimitsAndEveryChoice() async throws {
        let (model, storage) = try await editor()
        defer { clean(model, storage) }
        model.toggleText(); model.toggleSticker()
        XCTAssertEqual(model.edit.textOverlay?.endMicros, 5_000_000)
        XCTAssertEqual(model.edit.stickerOverlay?.endMicros, 5_000_000)
        model.setText(String(repeating: "x", count: 80))
        XCTAssertEqual(model.edit.textOverlay?.text.count, 60)
        model.setTextSize(200); model.finishContinuousEdit()
        XCTAssertEqual(model.edit.textOverlay?.size, 96)
        model.setTextSize(0); model.finishContinuousEdit()
        XCTAssertEqual(model.edit.textOverlay?.size, 18)
        model.setStickerSize(200); model.finishContinuousEdit()
        XCTAssertEqual(model.edit.stickerOverlay?.size, 120)
        model.setStickerSize(0); model.finishContinuousEdit()
        XCTAssertEqual(model.edit.stickerOverlay?.size, 32)
        for position in OverlayPosition.allCases {
            model.setTextPosition(position); model.setStickerPosition(position)
            XCTAssertEqual(model.edit.textOverlay?.position, position)
            XCTAssertEqual(model.edit.stickerOverlay?.position, position)
        }
        for font in TextFont.allCases { model.setTextFont(font); XCTAssertEqual(model.edit.textOverlay?.font, font) }
        model.seek(toMicros: 0); model.setTextEnd(); model.setStickerEnd()
        XCTAssertEqual(model.edit.textOverlay?.endMicros, 250_000)
        XCTAssertEqual(model.edit.stickerOverlay?.endMicros, 250_000)
        model.seek(toMicros: 2_000_000); model.setTextStart(); model.setStickerStart()
        XCTAssertEqual(model.edit.textOverlay?.startMicros, 2_000_000)
        XCTAssertEqual(model.edit.textOverlay?.endMicros, 2_250_000)
        XCTAssertEqual(model.edit.stickerOverlay?.endMicros, 2_250_000)
        model.setSticker("SALE"); XCTAssertEqual(model.edit.stickerOverlay?.sticker, "SALE")
        model.toggleText(); model.toggleSticker()
        XCTAssertNil(model.edit.textOverlay); XCTAssertNil(model.edit.stickerOverlay)
        model.undo(); XCTAssertNotNil(model.edit.stickerOverlay)
    }

    func testKeyframeReplacementSmoothingAndReset() async throws {
        let (model, storage) = try await editor()
        defer { clean(model, storage) }
        model.setZoom(2); model.finishContinuousEdit(); model.addZoomKeyframe()
        model.seek(toMicros: 159_999)
        model.setZoom(3); model.finishContinuousEdit(); model.addZoomKeyframe()
        XCTAssertEqual(model.edit.zoomKeyframes.count, 1)
        model.seek(toMicros: 320_000); model.addZoomKeyframe()
        XCTAssertEqual(model.edit.zoomKeyframes.count, 2)
        let points = [ValueKeyframe(timeMicros: 0, value: 1), .init(timeMicros: 500_000, value: 5), .init(timeMicros: 1_000_000, value: 1)]
        let smoothed = EditorViewModel.smoothed(points, range: 1...5)
        let androidGolden = [1.8228571428571427, 2.2692571428571426, 1.9924891428571427]
        for (point, expected) in zip(smoothed, androidGolden) { XCTAssertEqual(point.value, expected, accuracy: 0.00001) }
        XCTAssertEqual(smoothed.map(\.timeMicros), points.map(\.timeMicros))
        model.setSpeed(3); model.finishContinuousEdit(); model.addSpeedKeyframe()
        model.resetSpeed(); XCTAssertTrue(model.edit.speedKeyframes.isEmpty); XCTAssertEqual(model.edit.playbackSpeed, 1)
        model.undo(); XCTAssertEqual(model.edit.playbackSpeed, 3)
        model.resetZoom(); XCTAssertTrue(model.edit.zoomKeyframes.isEmpty); XCTAssertEqual(model.edit.zoomFactor, 1)
    }

    func testAutosaveRelaunchOriginalPreviewAndTrashRecovery() async throws {
        let (model, storage) = try await editor()
        defer { clean(model, storage) }
        model.toggleOriginalPreview()
        model.setFilter(.mono); model.toggleAudio(); model.toggleText(); model.setText("Grüezi 🎬")
        try await Task.sleep(for: .milliseconds(1200))
        let id = try XCTUnwrap(model.project?.id)
        let saved = try storage.load(id: id)
        XCTAssertEqual(saved.edit.activeFilter, .mono)
        XCTAssertEqual(saved.edit.textOverlay?.text, "Grüezi 🎬")
        let restored = EditorViewModel(storage: ProjectStorage(rootURL: storage.rootURL))
        // Injected roots use their path as their recovery key, regardless of rootName.
        for _ in 0..<200 where !restored.hasVideo { try await Task.sleep(for: .milliseconds(50)) }
        XCTAssertEqual(restored.project?.id, id)
        XCTAssertEqual(restored.edit, saved.edit)
        XCTAssertFalse(restored.previewOriginal)
        model.renameProject(id: id, name: "  Mein Film  ")
        XCTAssertEqual(model.project?.name, "Mein Film")
        model.duplicateProject(id: id)
        let duplicate = try XCTUnwrap(model.savedProjects.first { $0.id != id })
        model.deleteProject(id: id)
        XCTAssertFalse(model.hasVideo)
        XCTAssertTrue(model.trashedProjects.contains { $0.id == id })
        XCTAssertNotNil(try storage.load(id: duplicate.id))
        try await Task.sleep(for: .milliseconds(1100))
        XCTAssertFalse(storage.summaries().contains { $0.id == id }, "Delayed autosave recreated deleted record")
        model.restoreProject(id: id); model.loadProject(id: id)
        for _ in 0..<200 where !model.hasVideo { try await Task.sleep(for: .milliseconds(50)) }
        XCTAssertEqual(model.edit, saved.edit)
        XCTAssertEqual(model.project?.name, "Mein Film")
        restored.pauseForBackground()
    }

    func testInvalidImportClearsStateAndCanRetry() async throws {
        let storage = ProjectStorage(rootName: "openVideoInvalid-\(UUID())")
        UserDefaults.standard.set(UUID().uuidString, forKey: storage.lastProjectPreferenceKey)
        let model = EditorViewModel(storage: storage)
        XCTAssertNil(UserDefaults.standard.string(forKey: storage.lastProjectPreferenceKey))
        defer { clean(model, storage) }
        let source = storage.rootURL.appendingPathComponent("not-video.mp4")
        try Data("not a video".utf8).write(to: source)
        model.importVideo(from: source)
        for _ in 0..<200 where model.message == nil { try await Task.sleep(for: .milliseconds(50)) }
        XCTAssertNotNil(model.message)
        XCTAssertFalse(model.hasVideo); XCTAssertNil(model.project)
        XCTAssertTrue(storage.summaries().isEmpty)
        XCTAssertTrue(try FileManager.default.contentsOfDirectory(at: storage.mediaURL, includingPropertiesForKeys: nil).isEmpty)
        model.loadTestVideo()
        for _ in 0..<200 where !model.hasVideo { try await Task.sleep(for: .milliseconds(50)) }
        XCTAssertTrue(model.hasVideo)
        model.toggleAudio(); XCTAssertTrue(model.edit.audioMuted)
    }

    func testAnalysisCompletionCancellationAndProjectIsolation() async throws {
        let (model, storage) = try await editor()
        defer { clean(model, storage) }
        model.toggleOptimize()
        XCTAssertTrue(model.edit.autoOptimizeEnabled)
        for _ in 0..<600 where model.processingLabel != nil { try await Task.sleep(for: .milliseconds(50)) }
        XCTAssertTrue(model.edit.autoOptimizeEnabled, model.message ?? "Optimization failed")
        XCTAssertNotEqual(model.edit.activeFilter, .none)
        XCTAssertTrue(model.edit.colorAdjustments.isNeutral)
        model.toggleOptimize()
        XCTAssertFalse(model.edit.autoOptimizeEnabled); XCTAssertEqual(model.edit.activeFilter, .none)
        model.toggleStabilize()
        for _ in 0..<600 where model.processingLabel != nil { try await Task.sleep(for: .milliseconds(50)) }
        XCTAssertTrue(model.edit.stabilizationEnabled, model.message ?? "Stabilization failed")
        XCTAssertGreaterThan(model.edit.stabilizationKeyframes.count, 2)
        XCTAssertEqual(model.edit.stabilizationKeyframes.first?.timeMicros, 0)
        XCTAssertEqual(model.edit.stabilizationKeyframes.last?.timeMicros, model.durationMicros)
        model.toggleStabilize()
        XCTAssertFalse(model.edit.stabilizationEnabled); XCTAssertTrue(model.edit.stabilizationKeyframes.isEmpty)
        model.toggleStabilize(); model.toggleStabilize()
        model.toggleOptimize(); model.resetFilter()
        model.toggleFollow(); model.loadTestVideo()
        for _ in 0..<200 where !model.hasVideo { try await Task.sleep(for: .milliseconds(50)) }
        try await Task.sleep(for: .seconds(3))
        XCTAssertFalse(model.edit.stabilizationEnabled)
        XCTAssertFalse(model.edit.autoOptimizeEnabled)
        XCTAssertTrue(model.detectedBoxes.isEmpty)
        XCTAssertNil(model.processingLabel)
    }

    func testVisionDiscoveryTrackingAndUndoRestoreCandidateState() async throws {
        let (model, storage) = try await editor()
        defer { clean(model, storage) }
        model.toggleFollow()
        for _ in 0..<600 where model.detecting { try await Task.sleep(for: .milliseconds(50)) }
        XCTAssertFalse(model.detectedBoxes.isEmpty, model.message ?? "No candidate")
        let candidate = try XCTUnwrap(model.detectedBoxes.first)
        model.selectDetectedBox(candidate)
        for _ in 0..<1200 where model.detecting { try await Task.sleep(for: .milliseconds(50)) }
        XCTAssertGreaterThan(model.edit.followKeyframes.count, 1, model.message ?? "No follow path")
        XCTAssertNotNil(model.trackingQuality)
        let path = model.edit.followKeyframes
        model.undo()
        XCTAssertTrue(model.edit.followKeyframes.isEmpty)
        XCTAssertFalse(model.detectedBoxes.isEmpty)
        model.redo()
        XCTAssertEqual(model.edit.followKeyframes, path)
        model.setZoom(2); model.finishContinuousEdit()
        XCTAssertEqual(model.edit.followKeyframes, path, "Adjusting follow zoom must preserve its path")
        model.undo()
        XCTAssertEqual(model.edit.followKeyframes, path)
        XCTAssertFalse(model.detectedBoxes.isEmpty)
        model.redo()
        model.toggleFollow()
        XCTAssertTrue(model.detectedBoxes.isEmpty)
        XCTAssertTrue(model.edit.followKeyframes.isEmpty)
    }

    func testFrameSteppingSeekingAndBackgroundPause() async throws {
        let (model, storage) = try await editor()
        defer { clean(model, storage) }
        model.seek(toMicros: 0); model.stepFrame(-1)
        XCTAssertEqual(model.playheadMicros, 0)
        model.stepFrame(1)
        XCTAssertEqual(model.playheadMicros, model.frameStepMicros)
        model.skip(seconds: 100); XCTAssertEqual(model.playheadMicros, model.durationMicros)
        model.skip(seconds: -100); XCTAssertEqual(model.playheadMicros, 0)
        model.togglePlayPause()
        try await Task.sleep(for: .milliseconds(400))
        model.pauseForBackground()
        XCTAssertEqual(model.player.rate, 0)
        XCTAssertFalse(model.isPlaying)
    }
}
