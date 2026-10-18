import XCTest
import UIKit

final class OpenVideoUITests: XCTestCase {
    private var app: XCUIApplication!

    override func setUpWithError() throws {
        continueAfterFailure = false
        // A failed XCTest assertion may bypass the previous case's defer.
        // Each scenario owns its orientation precondition.
        XCUIDevice.shared.orientation = .portrait
        app = XCUIApplication()
        app.launchEnvironment["OPENVIDEO_UI_TEST"] = "1"
        app.launchEnvironment["OPENVIDEO_UI_TEST_STORE"] = "openVideoUITests-\(UUID())"
        print("Isolated UI storage:", app.launchEnvironment["OPENVIDEO_UI_TEST_STORE"] ?? "")
        app.launch()
    }

    func testEmptyImportAndTimelineControlsAreFullyVisible() throws {
        let hint = app.staticTexts["preview_hint"]
        swipeUntilVisible(hint)
        XCTAssertTrue(fullyVisible(hint, in: controls))
        capture("empty-hint-readable")
        showAppButton("import_video")
        XCTAssertTrue(fullyVisible(app.buttons["import_video"], in: controls))
        capture("empty-import-readable")
        loadFixture()
        tapAppButton("frame_forward")
        let precise = app.staticTexts["playhead_precise"]
        swipeUntilVisible(precise)
        XCTAssertTrue(fullyVisible(precise, in: controls))
        XCTAssertNotEqual(precise.label, "0.000 s")
        capture("timeline-readable")
    }

    func testLoadBundledVideoAndCoreEditorActions() throws {
        XCTAssertTrue(app.otherElements["preview_surface"].waitForExistence(timeout: 8))
        let testVideo = app.buttons["load_test_video"]
        XCTAssertTrue(testVideo.waitForExistence(timeout: 3))
        capture("empty-editor")
        tapAppButton("load_test_video")
        waitReady()
        XCTAssertTrue(app.sliders["timeline_scrubber"].waitForExistence(timeout: 10))

        let save = app.buttons["save_project"]
        XCTAssertTrue(save.isEnabled)
        capture("loaded-editor")
        tapAppButton("save_project")
        dismissAlertIfPresent()

        tapQuickAction("action_mute")
        XCTAssertTrue(app.buttons["action_mute"].label.contains("Ton an"))
        tapQuickAction("action_text")
        swipeUntilVisible(app.textFields["text_overlay_input"])
        XCTAssertTrue(app.textFields["text_overlay_input"].exists)
        swipeUntilVisible(app.sliders["text_size_slider"])
        XCTAssertTrue(app.sliders["text_size_slider"].exists)
        capture("text-controls")

        swipeUntilVisible(app.buttons["trim_in"], upwards: false)
        tapVisible(app.buttons["trim_in"], in: controls)
        tapVisible(app.buttons["trim_out"], in: controls)
        dismissAlertIfPresent()
        swipeUntilVisible(app.textFields["text_overlay_input"])
        XCTAssertTrue(app.textFields["text_overlay_input"].isHittable)
        capture("trim-and-text")
    }

    func testCaptureStoreScreenshots() throws {
        // Capture real editor screens for each required App Store viewport.
        loadFixture()
        showStorePreview()
        capture("store-01-editor")
        tapChoice("preset_cinematic", row: "preset_choices")
        showStorePreview()
        capture("store-02-cinematic")
        tapQuickAction("action_text")
        let field = app.textFields["text_overlay_input"]
        swipeUntilVisible(field)
        tapVisible(field, in: controls)
        field.coordinate(withNormalizedOffset: CGVector(dx: 0.98, dy: 0.5)).tap()
        field.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: 9) + "Dein Moment\n")
        XCTAssertEqual(field.value as? String, "Dein Moment")
        showStorePreview()
        capture("store-03-text")
    }

    private func showStorePreview() {
        let preview = app.otherElements["preview_surface"]
        // On iPad the preview is alongside, rather than inside, the controls.
        if !fullyVisible(preview, in: app) {
            swipeUntilVisible(preview, upwards: false)
        }
        XCTAssertTrue(fullyVisible(preview, in: app))
    }

    func testUndoRedoAndProjectReload() throws {
        loadFixture()
        XCTAssertTrue(app.sliders["timeline_scrubber"].waitForExistence(timeout: 10))
        tapQuickAction("action_mute")
        XCTAssertTrue(app.buttons["action_mute"].label.contains("Ton an"))
        XCTAssertTrue(app.buttons["action_undo"].isEnabled)
        tapQuickAction("action_undo")
        XCTAssertTrue(app.buttons["action_redo"].isEnabled)
        tapQuickAction("action_mute", activate: false)
        XCTAssertTrue(app.buttons["action_mute"].label.contains("Ton aus"))
        tapQuickAction("action_redo")
        tapQuickAction("action_mute", activate: false)
        XCTAssertTrue(app.buttons["action_mute"].label.contains("Ton an"))
        tapAppButton("save_project")
        dismissAlertIfPresent()
        tapAppButton("load_project")
        let saved = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH 'load_saved_project_'")).firstMatch
        XCTAssertTrue(saved.waitForExistence(timeout: 5))
        saved.tap()
        dismissAlertIfPresent()
        tapQuickAction("action_mute", activate: false)
        XCTAssertTrue(app.buttons["action_mute"].label.contains("Ton an"))
        capture("project-reloaded")
    }

    func testPhotosImportCanBeCancelledWithoutChangingProject() throws {
        tapAppButton("import_top")
        let cancel = app.buttons.matching(NSPredicate(format: "label IN {'Cancel', 'Abbrechen'}")).firstMatch
        XCTAssertTrue(cancel.waitForExistence(timeout: 10))
        capture("photos-picker")
        cancel.tap()
        XCTAssertTrue(app.buttons["load_test_video"].waitForExistence(timeout: 5))
        XCTAssertFalse(app.buttons["save_project"].isEnabled)
        capture("photos-picker-cancelled")
    }

    func testVideoExportPresentsNativeShareSheet() throws {
        loadFixture()
        XCTAssertTrue(app.buttons["export"].waitForExistence(timeout: 5))
        XCTAssertTrue(app.buttons["export"].isEnabled)
        tapChoice("preset_reels", row: "preset_choices")
        tapAppButton("export")
        let exportAlert = app.alerts["Video exportieren"]
        XCTAssertTrue(exportAlert.waitForExistence(timeout: 5))
        exportAlert.buttons["Exportieren"].tap()
        let close = app.buttons.matching(NSPredicate(format: "label IN {'Close', 'Schließen'}")).firstMatch
        let shared = close.waitForExistence(timeout: 30)
        capture("video-export-result")
        XCTAssertTrue(shared)
        capture("video-export-share-sheet")
        close.tap()
        dismissAlertIfPresent()
        XCTAssertTrue(app.buttons["export"].isEnabled)
        capture("video-export-completed")
    }

    func testPlaybackFramesOriginalAndBackground() throws {
        XCTAssertFalse(app.buttons["save_project"].isEnabled)
        XCTAssertFalse(app.buttons["export"].isEnabled)
        XCTAssertFalse(app.buttons["action_mute"].exists)
        loadFixture()
        tapAppButton("frame_forward")
        XCTAssertNotEqual(app.staticTexts["playhead_precise"].label, "0.000 s")
        tapAppButton("frame_back")
        XCTAssertEqual(app.staticTexts["playhead_precise"].label, "0.000 s")
        tapAppButton("skip_forward")
        tapAppButton("skip_back")
        XCTAssertEqual(app.staticTexts["playhead_precise"].label, "0.000 s")
        setPlayback(playing: true)
        XCUIDevice.shared.press(.home)
        app.activate()
        XCTAssertEqual(app.buttons["playback_toggle"].value as? String, "paused")
        tapChoice("filter_mono", row: "filter_choices")
        tapQuickAction("action_original_preview")
        XCTAssertEqual(app.buttons["action_original_preview"].label, "Bearbeitet")
        XCTAssertFalse(app.staticTexts["filter_active_marker"].exists)
        tapQuickAction("action_original_preview")
        XCTAssertTrue(app.staticTexts["filter_active_marker"].exists)
        capture("playback-original-background")
    }

    func testAllFormatsAndPresetControls() throws {
        loadFixture()
        for ratio in ["original", "ratio16x9", "ratio9x16", "ratio1x1", "ratio4x3", "ratio3x4", "ratio21x9"] {
            tapChoice("aspect_\(ratio)", row: "aspect_choices")
            XCTAssertEqual(app.buttons["aspect_\(ratio)"].value as? String, "selected")
            capture("format-\(ratio)")
            let preview = app.otherElements["preview_surface"]
            swipeUntilVisible(preview, upwards: false)
            XCTAssertTrue(fullyVisible(preview, in: controls))
            XCTAssertEqual(app.staticTexts["playhead_precise"].label, "0.000 s")
            Thread.sleep(forTimeInterval: 0.5)
            capture("format-preview-\(ratio)")
        }
        tapControl("format_reset")
        tapChoice("aspect_original", row: "aspect_choices", activate: false)
        XCTAssertEqual(app.buttons["aspect_original"].value as? String, "selected")
        for preset in ["reels", "youtube", "cinematic", "fastCut", "smoothFollow"] {
            tapChoice("preset_\(preset)", row: "preset_choices")
            if preset == "smoothFollow" {
                waitForProcessing()
                tapQuickAction("action_stabilize", activate: false)
                XCTAssertEqual(app.buttons["action_stabilize"].label, "Stabil")
                tapQuickAction("action_stabilize")
            }
            capture("preset-\(preset)")
        }
    }

    func testPresetColorPreviews() throws {
        loadFixture()
        for preset in ["reels", "youtube", "cinematic", "fastCut", "smoothFollow"] {
            tapChoice("preset_\(preset)", row: "preset_choices")
            if preset == "smoothFollow" { waitForProcessing() }
            let preview = app.otherElements["preview_surface"]
            swipeUntilVisible(preview, upwards: false)
            XCTAssertTrue(fullyVisible(preview, in: controls))
            XCTAssertEqual(app.staticTexts["playhead_precise"].label, "0.000 s")
            Thread.sleep(forTimeInterval: 0.5)
            capture("preset-preview-\(preset)")
        }
    }

    func testZoomSpeedKeyframesAndResets() throws {
        loadFixture()
        for progress: CGFloat in [0.05, 0.4, 0.8] {
            adjust("timeline_scrubber", to: progress)
            adjust("zoom_slider", to: progress)
            tapControl("zoom_keyframe_set")
            adjust("speed_slider", to: progress)
            tapControl("speed_keyframe_set")
        }
        tapControl("zoom_keyframe_smooth")
        tapControl("speed_keyframe_smooth")
        capture("zoom-speed-curves")
        tapControl("zoom_reset")
        swipeUntilVisible(app.buttons["zoom_keyframe_smooth"])
        XCTAssertFalse(app.buttons["zoom_keyframe_smooth"].isEnabled)
        tapControl("speed_reset")
        swipeUntilVisible(app.buttons["speed_keyframe_smooth"])
        XCTAssertFalse(app.buttons["speed_keyframe_smooth"].isEnabled)
        tapControl("trim_in")
        adjust("timeline_scrubber", to: 0.8)
        tapControl("trim_out")
        tapControl("trim_clear")
        capture("curves-and-trim-reset")
    }

    func testTextControlsAndAllPositionsFonts() throws {
        loadFixture(); tapQuickAction("action_text")
        swipeUntilVisible(app.textFields["text_overlay_input"])
        let field = app.textFields["text_overlay_input"]
        tapVisible(field, in: controls)
        // Large fonts can place a centre tap inside the existing text.
        // Move the insertion point to the visible trailing edge first.
        field.coordinate(withNormalizedOffset: CGVector(dx: 0.98, dy: 0.5)).tap()
        field.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: 9) + "QA Film\n")
        XCTAssertEqual(field.value as? String, "QA Film")
        adjust("text_size_slider", to: 0.6)
        for font in ["bold", "serif", "mono"] {
            tapChoice("text_font_\(font)", row: "text_font_choices")
            XCTAssertEqual(app.buttons["text_font_\(font)"].value as? String, "selected")
        }
        for position in ["top", "center", "bottom", "topLeft", "topRight"] {
            tapChoice("text_position_\(position)", row: "text_position_choices")
            XCTAssertEqual(app.buttons["text_position_\(position)"].value as? String, "selected")
        }
        tapControl("text_start")
        adjust("timeline_scrubber", to: 0.6)
        tapControl("text_end")
        capture("text-all-controls")
        tapQuickAction("action_text")
        XCTAssertFalse(app.textFields["text_overlay_input"].exists)
        tapQuickAction("action_text")
    }

    func testEveryStickerAndPosition() throws {
        loadFixture(); tapQuickAction("action_sticker")
        for sticker in ["⭐", "🔥", "❤️", "✅", "🎯", "🚀"] {
            tapChoice("sticker_\(sticker)", row: "sticker_choices")
            XCTAssertEqual(app.buttons["sticker_\(sticker)"].value as? String, "selected")
        }
        for sticker in ["star", "fire", "heart", "ok", "target", "go", "wow", "new", "sale", "like"] {
            tapChoice("sticker_ascii_\(sticker)", row: "sticker_ascii_choices")
            XCTAssertEqual(app.buttons["sticker_ascii_\(sticker)"].value as? String, "selected")
        }
        adjust("sticker_size_slider", to: 0.65)
        for position in ["top", "center", "bottom", "topLeft", "topRight"] {
            tapChoice("sticker_position_\(position)", row: "sticker_position_choices")
        }
        tapControl("sticker_start")
        adjust("timeline_scrubber", to: 0.6)
        tapControl("sticker_end")
        capture("sticker-all-controls")
        tapQuickAction("action_sticker")
        XCTAssertFalse(app.sliders["sticker_size_slider"].exists)
    }

    func testEveryFilterAdjustmentAndReset() throws {
        loadFixture()
        for filter in ["none", "natural", "warm", "cool", "vivid", "portrait", "landscape", "night", "mono", "vintage", "retro", "fade", "cinema", "gold", "teal", "rose"] {
            tapChoice("filter_\(filter)", row: "filter_choices")
            XCTAssertEqual(app.buttons["filter_\(filter)"].value as? String, "selected")
            XCTAssertEqual(app.sliders["intensity_slider"].exists, filter != "none")
            let preview = app.otherElements["preview_surface"]
            swipeUntilVisible(preview, upwards: false)
            XCTAssertTrue(fullyVisible(preview, in: controls))
            XCTAssertEqual(app.staticTexts["playhead_precise"].label, "0.000 s")
            Thread.sleep(forTimeInterval: 0.5)
            capture("filter-preview-\(filter)")
        }
        for slider in ["intensity_slider", "adjustment_exposure", "adjustment_contrast", "adjustment_saturation", "adjustment_temperature", "adjustment_tint", "adjustment_fade"] {
            adjust(slider, to: 0.7)
        }
        capture("filters-and-manual-grade")
        tapControl("filter_reset")
        tapChoice("filter_none", row: "filter_choices", activate: false)
        XCTAssertEqual(app.buttons["filter_none"].value as? String, "selected")
        XCTAssertFalse(app.staticTexts["filter_active_marker"].exists)
        XCTAssertFalse(app.sliders["intensity_slider"].exists)
    }

    func testObjectFollowCompleteAndStop() throws {
        loadFixture(); tapQuickAction("action_follow")
        let candidate = app.buttons["detected_object_0"]
        XCTAssertTrue(candidate.waitForExistence(timeout: 30))
        swipeUntilVisible(candidate, upwards: false)
        XCTAssertTrue(app.frame.contains(candidate.frame))
        capture("follow-candidates")
        candidate.coordinate(withNormalizedOffset: CGVector(dx: 0.15, dy: 0.2)).tap()
        XCTAssertTrue(app.staticTexts["tracking_quality"].waitForExistence(timeout: 90))
        capture("follow-complete")
        setPlayback(playing: true)
        setPlayback(playing: false)
        tapQuickAction("action_follow")
        XCTAssertFalse(candidate.exists)
        XCTAssertEqual(app.buttons["action_follow"].label, "Folgen")
        tapQuickAction("action_follow"); tapQuickAction("action_follow")
        XCTAssertFalse(candidate.exists)
        capture("follow-stopped")
    }

    func testOptimizationAndStabilizationOnOff() throws {
        loadFixture(); tapQuickAction("action_optimize")
        waitForProcessing()
        XCTAssertEqual(app.buttons["action_optimize"].label, "Optimiert")
        capture("optimized")
        tapQuickAction("action_optimize")
        XCTAssertEqual(app.buttons["action_optimize"].label, "Optimieren")
        tapQuickAction("action_stabilize")
        waitForProcessing()
        XCTAssertEqual(app.buttons["action_stabilize"].label, "Stabil")
        capture("stabilized")
        tapQuickAction("action_stabilize")
        XCTAssertEqual(app.buttons["action_stabilize"].label, "Stabilisieren")
    }

    func testProjectRenameCopyTrashCancelRestoreAndRelaunch() throws {
        loadFixture(); tapAppButton("load_project")
        let firstRow = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH 'load_saved_project_'")).firstMatch
        XCTAssertTrue(firstRow.waitForExistence(timeout: 5))
        let id = String(firstRow.identifier.dropFirst("load_saved_project_".count))
        let row = app.buttons["load_saved_project_\(id)"]
        tapProjectElement(app.buttons["rename_project_\(id)"])
        let name = app.alerts.textFields.firstMatch
        // Alert fields already have focus. Tapping their centre moves the
        // caret into the existing name, leaving its suffix after backspace.
        name.coordinate(withNormalizedOffset: CGVector(dx: 0.95, dy: 0.5)).tap()
        name.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: (name.value as? String ?? "").count))
        let clearedName = name.value as? String ?? ""
        // XCTest reports the placeholder as value for an empty alert field.
        XCTAssertTrue(clearedName.isEmpty || clearedName == "Projektname",
                      "The rename fixture must be empty before checking validation: \(clearedName)")
        XCTAssertFalse(app.alerts.buttons["Speichern"].isEnabled)
        name.typeText("QA Projekt")
        app.alerts.buttons["Speichern"].tap()
        XCTAssertTrue(row.label.contains("QA Projekt"))
        tapProjectElement(app.buttons["duplicate_project_\(id)"])
        let copy = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH 'load_saved_project_' AND label CONTAINS 'Kopie'")).firstMatch
        revealProjectElement(copy, towardBottom: false)
        tapProjectElement(app.buttons["delete_project_\(id)"])
        app.alerts.buttons["Abbrechen"].tap()
        XCTAssertTrue(row.exists)
        tapProjectElement(app.buttons["delete_project_\(id)"])
        app.alerts.buttons["In Papierkorb"].tap()
        XCTAssertFalse(row.exists)
        XCTAssertTrue(copy.exists, "Deleting the original must preserve its copy")
        let restore = app.buttons["restore_project_\(id)"]
        revealProjectElement(restore)
        capture("project-trash")
        app.buttons["Schließen"].tap()
        app.terminate(); app.launch()
        tapAppButton("load_project")
        revealProjectElement(restore)
        tapProjectElement(restore)
        revealProjectElement(row, towardBottom: false)
        tapProjectElement(row, towardBottom: false)
        XCTAssertTrue(app.buttons["export"].waitForExistence(timeout: 5))
        app.launchEnvironment["OPENVIDEO_UI_TEST_RESTORE"] = "1"
        app.terminate(); app.launch()
        XCTAssertTrue(app.sliders["timeline_scrubber"].waitForExistence(timeout: 10))
        XCTAssertTrue(app.buttons["save_project"].isEnabled)
        capture("project-restored-after-relaunch")
    }

    func testEditedAndOriginalFrameShareSheets() throws {
        loadFixture(); tapChoice("aspect_ratio1x1", row: "aspect_choices")
        tapQuickAction("action_text")
        for action in ["action_export_frame", "action_export_original_frame"] {
            tapQuickAction(action)
            let close = app.buttons.matching(NSPredicate(format: "label IN {'Close', 'Schließen'}")).firstMatch
            XCTAssertTrue(close.waitForExistence(timeout: 30))
            capture(action + "-share-sheet")
            close.tap()
        }
        capture("frame-exports-complete")
    }

    func testLandscapeControlsAndRotationRecovery() throws {
        loadFixture()
        defer { XCUIDevice.shared.orientation = .portrait }
        for orientation in [UIDeviceOrientation.landscapeLeft, .landscapeRight] {
            XCUIDevice.shared.orientation = orientation
            XCTAssertTrue(app.buttons["export"].waitForExistence(timeout: 5))
            // The accessibility layout deliberately scrolls its large header.
            // Reveal it explicitly instead of assuming the normal fixed header.
            showAppButton("export")
            XCTAssertTrue(fullyVisible(app.buttons["export"], in: app))
            tapQuickAction("action_mute")
            tapControl("zoom_keyframe_set")
            // Let the rotation/player layer and SF Symbol transitions settle.
            Thread.sleep(forTimeInterval: 2)
            capture(orientation == .landscapeLeft ? "landscape-left" : "landscape-right")
        }
        XCUIDevice.shared.orientation = .portrait
        tapQuickAction("action_mute")
        Thread.sleep(forTimeInterval: 2)
        capture("portrait-after-rotation")
    }

    func testEmptyProjectsAndExportNameCancellation() throws {
        tapAppButton("load_project")
        XCTAssertTrue(app.staticTexts["Keine Projekte"].waitForExistence(timeout: 5))
        app.buttons["Schließen"].tap()
        loadFixture()
        tapAppButton("export")
        XCTAssertTrue(app.alerts["Video exportieren"].waitForExistence(timeout: 5))
        app.alerts.buttons["Abbrechen"].tap()
        XCTAssertTrue(app.buttons["export"].isEnabled)
        XCTAssertFalse(app.buttons["export_cancel"].exists)
        capture("export-name-cancelled")
    }

    func testVideoExportStopAndRetry() throws {
        // Cancellation needs a render long enough for physical XCTest taps.
        // The optional root contains only an owned 120-second fixture project,
        // prepared outside the normal workspace; this is not an import test.
        if let root = ProcessInfo.processInfo.environment["OPENVIDEO_LONG_CANCEL_ROOT"] {
            app.terminate()
            app.launchEnvironment["OPENVIDEO_UI_TEST_STORE"] = root
            app.launch()
            tapAppButton("load_project")
            let saved = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH 'load_saved_project_'" )).firstMatch
            XCTAssertTrue(saved.waitForExistence(timeout: 5))
            XCTAssertTrue(app.frame.contains(saved.frame))
            saved.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap()
            waitReady()
            setPlayback(playing: false)
        } else {
            loadFixture()
        }
        tapChoice("aspect_ratio9x16", row: "aspect_choices")
        tapChoice("filter_cinema", row: "filter_choices")
        adjust("speed_slider", to: 0)
        tapAppButton("export")
        app.alerts["Video exportieren"].buttons["Exportieren"].tap()
        let stop = app.buttons["export_cancel"]
        XCTAssertTrue(stop.waitForExistence(timeout: 5))
        XCTAssertTrue(app.frame.contains(stop.frame))
        stop.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap()
        XCTAssertTrue(app.buttons["export"].waitForExistence(timeout: 5))
        let notice = app.staticTexts["editor_notice"]
        XCTAssertTrue(notice.waitForExistence(timeout: 5))
        XCTAssertEqual(notice.label, "Export abgebrochen.")
        capture("video-export-cancelled")
        tapControl("speed_reset")
        capture("video-retry-speed-reset")
        let resetSpeed = try XCTUnwrap(Double(app.sliders["speed_slider"].value as? String ?? ""))
        XCTAssertEqual(resetSpeed, 1, accuracy: 0.001)
        tapAppButton("export")
        app.alerts["Video exportieren"].buttons["Exportieren"].tap()
        let close = app.buttons.matching(NSPredicate(format: "label IN {'Close', 'Schließen'}")).firstMatch
        XCTAssertTrue(close.waitForExistence(timeout: 90))
        capture("video-export-retry-shared")
        close.tap()
    }

    private func loadFixture() {
        let button = app.buttons["load_test_video"]
        XCTAssertTrue(button.waitForExistence(timeout: 5))
        tapAppButton("load_test_video")
        showAppButton("export")
        XCTAssertTrue(app.buttons["export"].waitForExistence(timeout: 5))
        waitReady()
    }

    private func waitReady() {
        let ready = XCTNSPredicateExpectation(predicate: NSPredicate(format: "enabled == true"), object: app.buttons["export"])
        XCTAssertEqual(XCTWaiter.wait(for: [ready], timeout: 10), .completed)
        setPlayback(playing: false)
        tapAppButton("skip_back")
    }

    private func setPlayback(playing: Bool) {
        // The button stays identifiable when the short fixture reaches its
        // end while XCTest scrolls or takes a snapshot.
        showAppButton("playback_toggle")
        let toggle = app.buttons["playback_toggle"]
        let expected = playing ? "playing" : "paused"
        for _ in 0..<3 {
            if toggle.value as? String == expected { return }
            // showAppButton already revealed the control. Avoid several extra
            // geometry snapshots here: on a busy simulator the ten-second
            // sample can end between reading the state and tapping the button.
            toggle.tap()
            let settled = XCTNSPredicateExpectation(
                predicate: NSPredicate(format: "value == %@", expected), object: toggle
            )
            if XCTWaiter.wait(for: [settled], timeout: 2) == .completed { return }
        }
        XCTAssertEqual(toggle.value as? String, expected)
    }

    private func showAppButton(_ identifier: String) {
        let element = app.buttons[identifier].firstMatch
        if !fullyVisible(element, in: app) { swipeUntilVisible(element, upwards: false) }
    }

    private func tapAppButton(_ identifier: String) {
        showAppButton(identifier)
        tapVisible(app.buttons[identifier].firstMatch, in: app)
    }

    private func tapControl(_ identifier: String) {
        let element = app.buttons[identifier]
        swipeUntilVisible(element)
        tapVisible(element, in: controls)
    }

    private func adjust(_ identifier: String, to value: CGFloat) {
        let slider = app.sliders[identifier]
        swipeUntilVisible(slider)
        XCTAssertTrue(fullyVisible(slider, in: controls))
        print("Visible slider \(identifier): \(slider.frame)")
        slider.adjust(toNormalizedSliderPosition: value)
    }

    private func tapChoice(_ identifier: String, row: String, activate: Bool = true) {
        let strip = app.scrollViews[row]
        swipeUntilVisible(strip)
        let element = app.buttons[identifier]
        for attempt in 0..<18 {
            if attempt == 0 || attempt == 9 { reportVisibility(element, in: strip) }
            if fullyVisible(element, in: strip) {
                Thread.sleep(forTimeInterval: 0.5)
                if !fullyVisible(element, in: strip) { continue }
                if activate {
                    tapVisible(element, in: strip)
                    if ProcessInfo.processInfo.environment["OPENVIDEO_CAPTURE_CHOICES"] == "1" {
                        Thread.sleep(forTimeInterval: 0.5)
                        capture("choice-\(identifier)")
                    }
                }
                return
            }
            let distance = element.exists ? strip.frame.midX - element.frame.midX : -strip.frame.width * 0.4
            let limit = strip.frame.width * 0.6
            drag(strip, by: CGVector(dx: min(limit, max(-limit, distance)), dy: 0))
        }
        reportVisibility(element, in: strip)
        capture("unreachable-choice-\(identifier)")
        XCTFail("Choice not fully visible: \(identifier)")
    }

    private var projectList: XCUIElement {
        app.collectionViews.firstMatch.exists ? app.collectionViews.firstMatch : app.tables.firstMatch
    }

    private func revealProjectElement(_ element: XCUIElement, towardBottom: Bool = true) {
        let list = projectList
        XCTAssertTrue(list.waitForExistence(timeout: 5))
        for _ in 0..<12 {
            if fullyVisible(element, in: list) { return }
            let down = element.exists ? element.frame.midY >= list.frame.midY : towardBottom
            drag(list, by: CGVector(dx: 0, dy: list.frame.height * (down ? -0.45 : 0.45)))
        }
        capture("unreachable-project-row")
        XCTFail("Project action not fully visible: \(element.identifier)")
    }

    private func tapProjectElement(_ element: XCUIElement, towardBottom: Bool = true) {
        revealProjectElement(element, towardBottom: towardBottom)
        if element.identifier.hasPrefix("rename_project_") { capture("project-rename-action-visible") }
        tapVisible(element, in: projectList)
    }

    private func waitForProcessing() {
        let notice = app.staticTexts["editor_notice"]
        XCTAssertTrue(notice.waitForExistence(timeout: 90))
        XCTAssertTrue(["Video automatisch optimiert.", "Stabilisierung berechnet."].contains(notice.label), notice.label)
        XCTAssertFalse(app.descendants(matching: .any)["processing_progress"].exists)
    }

    private var controls: XCUIElement { app.scrollViews["editor_controls"] }

    private func swipeUntilVisible(_ element: XCUIElement, upwards: Bool = true, attempts: Int = 12) {
        var direction: CGFloat = upwards ? -1 : 1
        var previousSnapshot: String?
        var reversed = false
        for attempt in 0..<(attempts * 2) {
            if fullyVisible(element, in: controls) { return }
            if attempt == 0 || attempt == attempts { reportVisibility(element, in: controls) }
            if element.exists {
                direction = element.frame.midY < controls.frame.midY ? 1 : -1
            } else {
                // LazyVStack removes distant controls from accessibility. Scan
                // back from an edge instead of repeatedly swiping past them.
                let snapshot = controls.debugDescription
                if !reversed && (snapshot == previousSnapshot || attempt == attempts) {
                    direction *= -1
                    reversed = true
                }
                previousSnapshot = snapshot
            }
            drag(controls, by: CGVector(dx: 0, dy: direction * controls.frame.height * 0.55))
        }
        reportVisibility(element, in: controls)
        capture("unreachable-editor-control")
        XCTFail("Control is not fully visible after explicit scrolling")
    }

    private func tapQuickAction(_ identifier: String, activate: Bool = true) {
        let strip = app.scrollViews["quick_actions"]
        swipeUntilVisible(strip, upwards: false)
        let button = app.buttons[identifier]
        for _ in 0..<12 {
            if fullyVisible(button, in: strip) {
                if activate { tapVisible(button, in: strip) }
                return
            }
            let distance = button.exists ? strip.frame.midX - button.frame.midX : -strip.frame.width * 0.4
            let limit = strip.frame.width * 0.6
            drag(strip, by: CGVector(dx: min(limit, max(-limit, distance)), dy: 0))
        }
        XCTFail("Quick action is not fully visible: \(identifier)")
    }

    private func fullyVisible(_ element: XCUIElement, in container: XCUIElement) -> Bool {
        element.exists && element.isHittable &&
            container.frame.intersection(app.frame).contains(element.frame) && !element.frame.isEmpty
    }

    private func reportVisibility(_ element: XCUIElement, in container: XCUIElement) {
        guard element.exists else {
            print("Visibility: query not materialized, container=\(container.frame), app=\(app.frame)")
            return
        }
        print("Visibility \(element.identifier): exists=true, hittable=\(element.isHittable), element=\(element.frame), container=\(container.frame), app=\(app.frame)")
    }

    private func drag(_ container: XCUIElement, by delta: CGVector) {
        // Vertical navigation must start in the empty outer gutter. A drag
        // beginning on a slider can change its value instead of scrolling,
        // especially on the 375×667 viewport.
        let horizontalOrigin: CGFloat = delta.dy != 0 && container.identifier == "editor_controls" ? 0.015 : 0.5
        let center = container.coordinate(withNormalizedOffset: CGVector(dx: horizontalOrigin, dy: 0.5))
        let start = center.withOffset(CGVector(dx: -delta.dx / 2, dy: -delta.dy / 2))
        let end = center.withOffset(CGVector(dx: delta.dx / 2, dy: delta.dy / 2))
        start.press(forDuration: 0.05, thenDragTo: end, withVelocity: .slow, thenHoldForDuration: 0.3)
        Thread.sleep(forTimeInterval: 0.5)
    }

    private func tapVisible(_ element: XCUIElement, in container: XCUIElement) {
        guard fullyVisible(element, in: container) else {
            XCTFail("Cannot tap clipped/off-screen control: \(element.identifier)")
            return
        }
        print("Visible tap \(element.identifier): \(element.frame); viewport: \(container.frame)")
        element.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap()
    }

    private func capture(_ name: String) {
        // Capture the screen rather than the application crop: on the physical
        // iPhone, the latter can crop against portrait bounds after rotation.
        let screenshot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        screenshot.name = name
        screenshot.lifetime = .keepAlways
        add(screenshot)
        let hierarchy = XCTAttachment(string: app.debugDescription)
        hierarchy.name = "\(name)-hierarchy"
        hierarchy.lifetime = .keepAlways
        add(hierarchy)
    }

    private func dismissAlertIfPresent() {
        let ok = app.alerts.buttons["OK"]
        if ok.waitForExistence(timeout: 1) { ok.tap() }
    }
    func testInspectClockTimerControls() throws {
        let clock = XCUIApplication(bundleIdentifier: "com.apple.mobiletimer")
        clock.activate()
        let timers = clock.buttons.matching(NSPredicate(format: "label IN {'Timer', 'Timers'}"))
        if timers.count == 1 {
            let timer = timers.firstMatch
            if clock.frame.contains(timer.frame) { timer.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap() }
        }
        let screenshot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        screenshot.name = "private-clock-timer-inspection"
        screenshot.lifetime = .keepAlways
        add(screenshot)
        let hierarchy = XCTAttachment(string: clock.debugDescription)
        hierarchy.name = "private-clock-timer-hierarchy"
        hierarchy.lifetime = .keepAlways
        add(hierarchy)
        app.activate()
    }

    func testRealSystemTimerPausesPlayback() throws {
        guard let root = ProcessInfo.processInfo.environment["OPENVIDEO_LONG_CANCEL_ROOT"] else { throw XCTSkip("Needs owned long fixture") }
        app.terminate()
        app.launchEnvironment["OPENVIDEO_UI_TEST_STORE"] = root
        app.launch()
        tapAppButton("load_project")
        let saved = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH 'load_saved_project_'" )).firstMatch
        XCTAssertTrue(saved.waitForExistence(timeout: 5))
        saved.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap()
        waitReady()
        let clock = XCUIApplication(bundleIdentifier: "com.apple.mobiletimer")
        clock.activate()
        clock.buttons["Timer"].tap()
        XCTAssertEqual(clock.pickerWheels.count, 3)
        XCTAssertFalse(clock.buttons["Abbrechen"].isEnabled, "Do not replace an existing timer")
        let previous = clock.pickerWheels.allElementsBoundByIndex.map { $0.value as? String ?? "" }
        clock.pickerWheels.element(boundBy: 0).adjust(toPickerWheelValue: "0 Std.")
        clock.pickerWheels.element(boundBy: 1).adjust(toPickerWheelValue: "0 Min.")
        clock.pickerWheels.element(boundBy: 2).adjust(toPickerWheelValue: "30 Sek.")
        let title = "openVideo QA10 Timer"
        let field = clock.textFields.firstMatch
        XCTAssertEqual(field.value as? String, "Timer")
        field.tap()
        field.typeText(title + "\n")
        clock.buttons["Start"].tap()
        app.activate()
        setPlayback(playing: true)
        capture("timer-before-playing")
        let paused = NSPredicate(format: "value == 'paused'")
        let wait = XCTNSPredicateExpectation(predicate: paused, object: app.buttons["playback_toggle"])
        let outcome = XCTWaiter.wait(for: [wait], timeout: 45)
        let system = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        let shot = XCTAttachment(screenshot: XCUIScreen.main.screenshot()); shot.name = "private-timer-expired"; shot.lifetime = .keepAlways; add(shot)
        let tree = XCTAttachment(string: system.debugDescription); tree.name = "private-timer-expired-hierarchy"; tree.lifetime = .keepAlways; add(tree)
        let stop = system.buttons.matching(NSPredicate(format: "label IN {'Stopp', 'Stop'}")).firstMatch
        if stop.exists { stop.tap() }
        clock.activate()
        if clock.buttons["Abbrechen"].exists && clock.buttons["Abbrechen"].isEnabled { clock.buttons["Abbrechen"].tap() }
        if clock.pickerWheels.count == 3 {
            for index in 0..<3 { clock.pickerWheels.element(boundBy: index).adjust(toPickerWheelValue: previous[index]) }
        }
        let currentField = clock.textFields.firstMatch
        if currentField.exists && currentField.value as? String == title {
            currentField.tap(); currentField.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: title.count) + "\n")
        }
        let cleanup = XCTAttachment(string: clock.debugDescription); cleanup.name = "private-timer-cleanup-hierarchy"; cleanup.lifetime = .keepAlways; add(cleanup)
        app.activate()
        XCTAssertEqual(outcome, .completed)
        XCTAssertEqual(app.buttons["playback_toggle"].value as? String, "paused")
        capture("timer-return-paused")
        setPlayback(playing: true)
        capture("timer-manual-resume")
        setPlayback(playing: false)
    }

    func testCleanOwnedTimerHistory() throws {
        let clock = XCUIApplication(bundleIdentifier: "com.apple.mobiletimer")
        clock.activate()
        clock.buttons["Timer"].tap()
        let row = clock.cells.matching(NSPredicate(format: "label == %@", "openVideo QA10 Timer, dreissig Sekunden")).firstMatch
        let before = XCTAttachment(string: clock.debugDescription); before.name = "private-timer-history-before"; before.lifetime = .keepAlways; add(before)
        XCTAssertTrue(row.waitForExistence(timeout: 3))
        XCTAssertTrue(clock.frame.contains(row.frame))
        if !clock.buttons["Papierkorb"].exists { row.swipeLeft() }
        let remove = clock.buttons.matching(NSPredicate(format: "label IN {'Löschen', 'Delete', 'Papierkorb'}")).firstMatch
        XCTAssertTrue(remove.waitForExistence(timeout: 3))
        remove.tap()
        XCTAssertFalse(row.exists)
        let after = XCTAttachment(string: clock.debugDescription); after.name = "private-timer-history-after"; after.lifetime = .keepAlways; add(after)
        if clock.buttons["Fertig"].exists { clock.buttons["Fertig"].tap() }
        app.activate()
    }

}
