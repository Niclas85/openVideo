import SwiftUI

struct ControlPanel: View {
    @EnvironmentObject private var editor: EditorViewModel
    var scrollsVertically = true

    @ViewBuilder
    var body: some View {
        if scrollsVertically {
            ScrollView { content }
                .scrollDismissesKeyboard(.interactively)
                .accessibilityIdentifier("editor_controls")
                .background(AppColors.panel)
        } else {
            content.background(AppColors.panel)
        }
    }

    private var content: some View {
            LazyVStack(spacing: 14) {
                header
                if editor.hasVideo {
                quickActions
                status
                presets
                zoom
                speed
                format
                trim
                if editor.edit.textOverlay != nil { textControls }
                if editor.edit.stickerOverlay != nil { stickerControls }
                filters
                }
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 12)
    }

    private var header: some View {
        HStack {
            VStack(alignment: .leading, spacing: 2) {
                Text("Werkzeuge").font(.headline)
                Text(editor.project?.name ?? "Kein Projekt")
                    .font(.caption)
                    .foregroundStyle(AppColors.secondaryText)
            }
            Spacer()
            if editor.previewOriginal {
                Text("ORIGINAL")
                    .font(.caption2.bold())
                    .padding(.horizontal, 7)
                    .padding(.vertical, 4)
                    .background(AppColors.format, in: Capsule())
                    .foregroundStyle(.black)
            }
        }
    }

    private var quickActions: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 9) {
                QuickAction(
                    label: editor.detecting ? "Suche \(Int((editor.processingProgress ?? 0) * 100))%" :
                        (!editor.edit.followKeyframes.isEmpty || !editor.detectedBoxes.isEmpty ? "Folgen aus" : "Folgen"),
                    symbol: "scope",
                    active: editor.detecting || !editor.edit.followKeyframes.isEmpty || !editor.detectedBoxes.isEmpty,
                    identifier: "action_follow",
                    action: editor.toggleFollow
                )
                QuickAction(label: "Zurück", symbol: "arrow.uturn.backward", active: false,
                            enabled: editor.canUndo, identifier: "action_undo", action: editor.undo)
                QuickAction(label: "Wieder", symbol: "arrow.uturn.forward", active: false,
                            enabled: editor.canRedo, identifier: "action_redo", action: editor.redo)
                QuickAction(label: editor.previewOriginal ? "Bearbeitet" : "Original", symbol: "rectangle.on.rectangle",
                            active: editor.previewOriginal, identifier: "action_original_preview", action: editor.toggleOriginalPreview)
                QuickAction(label: "Bild speichern", symbol: "photo.badge.arrow.down", active: false,
                            identifier: "action_export_frame", action: { editor.exportCurrentFrame() })
                QuickAction(label: "Originalbild", symbol: "photo", active: false,
                            identifier: "action_export_original_frame", action: { editor.exportCurrentFrame(original: true) })
                QuickAction(label: editor.edit.audioMuted ? "Ton an" : "Ton aus",
                            symbol: editor.edit.audioMuted ? "speaker.wave.2" : "speaker.slash",
                            active: editor.edit.audioMuted, identifier: "action_mute", action: editor.toggleAudio)
                QuickAction(label: editor.edit.textOverlay == nil ? "Text" : "Text aus", symbol: "textformat",
                            active: editor.edit.textOverlay != nil, identifier: "action_text", action: editor.toggleText)
                QuickAction(label: editor.edit.stickerOverlay == nil ? "Sticker" : "Sticker aus", symbol: "star.fill",
                            active: editor.edit.stickerOverlay != nil, tint: AppColors.sticker,
                            identifier: "action_sticker", action: editor.toggleSticker)
                QuickAction(label: editor.edit.autoOptimizeEnabled ? "Optimiert" : "Optimieren", symbol: "wand.and.stars",
                            active: editor.edit.autoOptimizeEnabled, tint: AppColors.optimize,
                            identifier: "action_optimize", action: editor.toggleOptimize)
                QuickAction(label: editor.edit.stabilizationEnabled ? "Stabil" : "Stabilisieren", symbol: "camera.aperture",
                            active: editor.edit.stabilizationEnabled, tint: AppColors.stabilize,
                            identifier: "action_stabilize", action: editor.toggleStabilize)
            }
            .padding(1)
        }
        .accessibilityIdentifier("quick_actions")
    }

    @ViewBuilder
    private var status: some View {
        if let quality = editor.trackingQuality {
            Text(quality.displayName)
                .font(.caption.bold())
                .foregroundStyle(quality == .good ? .green : quality == .medium ? .yellow : .red)
                .frame(maxWidth: .infinity, alignment: .leading)
                .accessibilityIdentifier("tracking_quality")
        }
        if let progress = editor.processingProgress {
            VStack(alignment: .leading, spacing: 5) {
                Text("\(editor.processingLabel ?? "Verarbeitung") \(Int(progress * 100))%")
                    .font(.caption)
                ProgressView(value: progress)
                    .tint(AppColors.lime)
                    .accessibilityIdentifier("processing_progress")
            }
        }
    }

    private var presets: some View {
        ControlBlock(title: "Presets", value: "", color: AppColors.format) {
            ChoiceRow(EditorPreset.allCases, identifier: "preset_choices") { preset in
                Button(preset.displayName) { editor.applyPreset(preset) }
                    .chip(active: false, color: AppColors.format)
                    .accessibilityIdentifier("preset_\(preset.rawValue)")
            }
        }
    }

    private var zoom: some View {
        ControlBlock(
            title: "Zoom",
            value: String(format: "%.2fx%@", editor.edit.zoomFactor,
                          editor.edit.zoomKeyframes.isEmpty ? "" : " · \(editor.edit.zoomKeyframes.count) Punkte"),
            color: AppColors.zoom
        ) {
            Slider(
                value: Binding(get: { editor.edit.zoomFactor }, set: editor.setZoom),
                in: 1...5,
                onEditingChanged: { if !$0 { editor.finishContinuousEdit() } }
            )
            .tint(AppColors.zoom)
            .accessibilityIdentifier("zoom_slider")
            KeyframeButtons(
                canSmooth: editor.edit.zoomKeyframes.count >= 3,
                color: AppColors.zoom,
                setIdentifier: "zoom_keyframe_set",
                smoothIdentifier: "zoom_keyframe_smooth",
                setAction: editor.addZoomKeyframe,
                smoothAction: editor.smoothZoomKeyframes
            )
            ResetButton(label: "Zoom reset", color: AppColors.zoom, identifier: "zoom_reset", action: editor.resetZoom)
        }
    }

    private var speed: some View {
        ControlBlock(
            title: "Tempo",
            value: String(format: "%.2fx%@", editor.edit.playbackSpeed,
                          editor.edit.speedKeyframes.isEmpty ? "" : " · \(editor.edit.speedKeyframes.count) Punkte"),
            color: AppColors.speed
        ) {
            Slider(
                value: Binding(get: { editor.edit.playbackSpeed }, set: editor.setSpeed),
                in: 0.25...4,
                step: 0.25,
                onEditingChanged: { if !$0 { editor.finishContinuousEdit() } }
            )
            .tint(AppColors.speed)
            .accessibilityIdentifier("speed_slider")
            KeyframeButtons(
                canSmooth: editor.edit.speedKeyframes.count >= 3,
                color: AppColors.speed,
                setIdentifier: "speed_keyframe_set",
                smoothIdentifier: "speed_keyframe_smooth",
                setAction: editor.addSpeedKeyframe,
                smoothAction: editor.smoothSpeedKeyframes
            )
            ResetButton(label: "Tempo reset", color: AppColors.speed, identifier: "speed_reset", action: editor.resetSpeed)
        }
    }

    private var format: some View {
        ControlBlock(title: "Format", value: editor.edit.aspectCrop.displayName, color: AppColors.format) {
            ChoiceRow(AspectRatio.allCases, identifier: "aspect_choices") { ratio in
                Button(ratio.displayName) { editor.setAspect(ratio) }
                    .chip(active: editor.edit.aspectCrop == ratio, color: AppColors.format)
                    .accessibilityIdentifier("aspect_\(ratio.rawValue)")
            }
            ResetButton(label: "Format reset", color: AppColors.format, identifier: "format_reset", action: editor.resetFormat)
        }
    }

    private var trim: some View {
        ControlBlock(
            title: "Schneiden",
            value: "\(formatMicros(editor.edit.trimInMicros)) – \(formatMicros(editor.trimEndMicros))",
            color: AppColors.trim
        ) {
            HStack {
                ActionButton("Start", identifier: "trim_in", color: AppColors.trim, action: editor.markTrimIn)
                ActionButton("Ende", identifier: "trim_out", color: AppColors.trim, action: editor.markTrimOut)
                ActionButton("Reset", identifier: "trim_clear", color: AppColors.trim, action: editor.clearTrim)
            }
        }
    }

    private var textControls: some View {
        ControlBlock(
            title: "Text",
            value: "\(editor.edit.textOverlay?.font.displayName ?? "") · \(Int(editor.edit.textOverlay?.size ?? 0))pt",
            color: .white
        ) {
            TextField(
                "Text",
                text: Binding(get: { editor.edit.textOverlay?.text ?? "" }, set: editor.setText)
            )
            .textFieldStyle(.roundedBorder)
            .submitLabel(.done)
            .accessibilityIdentifier("text_overlay_input")
            Text("Größe \(Int(editor.edit.textOverlay?.size ?? 0))pt").font(.caption)
            Slider(
                value: Binding(get: { editor.edit.textOverlay?.size ?? 42 }, set: editor.setTextSize),
                in: 18...96,
                onEditingChanged: { if !$0 { editor.finishContinuousEdit() } }
            )
            .accessibilityIdentifier("text_size_slider")
            ChoiceRow(TextFont.allCases, identifier: "text_font_choices") { font in
                Button(font.displayName) { editor.setTextFont(font) }
                    .chip(active: editor.edit.textOverlay?.font == font, color: .white)
                    .accessibilityIdentifier("text_font_\(font.rawValue)")
            }
            positionChoices(prefix: "text_position", selected: editor.edit.textOverlay?.position, set: editor.setTextPosition)
            rangeButtons(prefix: "text", setStart: editor.setTextStart, setEnd: editor.setTextEnd)
        }
    }

    private var stickerControls: some View {
        ControlBlock(
            title: "Sticker",
            value: "\(editor.edit.stickerOverlay?.sticker ?? "") · \(Int(editor.edit.stickerOverlay?.size ?? 0))pt",
            color: AppColors.sticker
        ) {
            ChoiceRow(["⭐", "🔥", "❤️", "✅", "🎯", "🚀"], identifier: "sticker_choices") { sticker in
                Button(sticker) { editor.setSticker(sticker) }
                    .chip(active: editor.edit.stickerOverlay?.sticker == sticker, color: AppColors.sticker)
                    .accessibilityIdentifier("sticker_\(sticker)")
            }
            ChoiceRow(["STAR", "FIRE", "HEART", "OK", "TARGET", "GO", "WOW", "NEW", "SALE", "LIKE"], identifier: "sticker_ascii_choices") { sticker in
                Button(sticker) { editor.setSticker(sticker) }
                    .chip(active: editor.edit.stickerOverlay?.sticker == sticker, color: AppColors.sticker)
                    .accessibilityIdentifier("sticker_ascii_\(sticker.lowercased())")
            }
            Text("Größe \(Int(editor.edit.stickerOverlay?.size ?? 0))pt").font(.caption)
            Slider(
                value: Binding(get: { editor.edit.stickerOverlay?.size ?? 72 }, set: editor.setStickerSize),
                in: 32...120,
                onEditingChanged: { if !$0 { editor.finishContinuousEdit() } }
            )
            .accessibilityIdentifier("sticker_size_slider")
            positionChoices(prefix: "sticker_position", selected: editor.edit.stickerOverlay?.position, set: editor.setStickerPosition)
            rangeButtons(prefix: "sticker", setStart: editor.setStickerStart, setEnd: editor.setStickerEnd)
        }
    }

    private var filters: some View {
        ControlBlock(
            title: "Filter",
            value: editor.edit.activeFilter == .none
                ? editor.edit.activeFilter.displayName
                : "\(editor.edit.activeFilter.displayName) · \(Int(editor.edit.filterIntensity * 100))%",
            color: AppColors.filter
        ) {
            ChoiceRow(FilterPreset.allCases, identifier: "filter_choices") { preset in
                Button(preset.displayName) { editor.setFilter(preset) }
                    .chip(active: editor.edit.activeFilter == preset, color: AppColors.filter)
                    .accessibilityIdentifier("filter_\(preset.rawValue)")
            }
            if editor.edit.activeFilter != .none {
                AdjustmentSlider(
                    title: "Intensität", value: editor.edit.filterIntensity, range: 0...2,
                    color: AppColors.filter, identifier: "intensity_slider",
                    set: editor.setFilterIntensity, finish: editor.finishContinuousEdit
                )
            }
            Text("Feinabstimmung").font(.caption.bold()).foregroundStyle(AppColors.secondaryText)
            adjustment("Belichtung", \.exposure, "adjustment_exposure", -1...1)
            adjustment("Kontrast", \.contrast, "adjustment_contrast", -1...1)
            adjustment("Sättigung", \.saturation, "adjustment_saturation", -1...1)
            adjustment("Temperatur", \.temperature, "adjustment_temperature", -1...1)
            adjustment("Tönung", \.tint, "adjustment_tint", -1...1)
            adjustment("Fade", \.fade, "adjustment_fade", 0...1)
            ResetButton(label: "Filter reset", color: AppColors.filter, identifier: "filter_reset", action: editor.resetFilter)
        }
    }

    private func adjustment(
        _ title: String,
        _ keyPath: WritableKeyPath<ColorAdjustments, Double>,
        _ identifier: String,
        _ range: ClosedRange<Double>
    ) -> some View {
        AdjustmentSlider(
            title: title,
            value: editor.edit.colorAdjustments[keyPath: keyPath],
            range: range,
            color: AppColors.filter,
            identifier: identifier,
            set: { value in editor.updateColorAdjustments { $0[keyPath: keyPath] = value } },
            finish: editor.finishContinuousEdit
        )
    }

    private func positionChoices(
        prefix: String,
        selected: OverlayPosition?,
        set: @escaping (OverlayPosition) -> Void
    ) -> some View {
        ChoiceRow(OverlayPosition.allCases, identifier: "\(prefix)_choices") { position in
            Button(position.displayName) { set(position) }
                .chip(active: selected == position, color: .white)
                .accessibilityIdentifier("\(prefix)_\(position.rawValue)")
        }
    }

    private func rangeButtons(prefix: String, setStart: @escaping () -> Void, setEnd: @escaping () -> Void) -> some View {
        HStack {
            ActionButton("Start hier", identifier: "\(prefix)_start", color: .white, action: setStart)
            ActionButton("Ende hier", identifier: "\(prefix)_end", color: .white, action: setEnd)
        }
    }

    private func formatMicros(_ micros: Int64) -> String {
        let seconds = max(0, Double(micros) / 1_000_000)
        return String(format: "%02d:%02d.%d", Int(seconds) / 60, Int(seconds) % 60, Int(seconds * 10) % 10)
    }
}

private struct ControlBlock<Content: View>: View {
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize
    let title: String
    let value: String
    let color: Color
    @ViewBuilder let content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: 9) {
            if dynamicTypeSize.isAccessibilitySize {
                VStack(alignment: .leading, spacing: 4) {
                    Text(title).font(.subheadline.bold()).foregroundStyle(color)
                    Text(value).font(.caption.monospacedDigit()).foregroundStyle(AppColors.secondaryText)
                        .fixedSize(horizontal: false, vertical: true)
                }
            } else {
                HStack {
                    Text(title).font(.subheadline.bold()).foregroundStyle(color)
                    Spacer()
                    Text(value).font(.caption.monospacedDigit()).foregroundStyle(AppColors.secondaryText)
                }
            }
            content
        }
        .editorCard()
    }
}

private struct ChoiceRow<Data: RandomAccessCollection, Content: View>: View where Data.Element: Hashable {
    let data: Data
    let identifier: String
    let content: (Data.Element) -> Content

    init(_ data: Data, identifier: String, @ViewBuilder content: @escaping (Data.Element) -> Content) {
        self.data = data
        self.identifier = identifier
        self.content = content
    }

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 7) { ForEach(Array(data), id: \.self, content: content) }
                .padding(1)
        }
        .accessibilityIdentifier(identifier)
    }
}

private struct QuickAction: View {
    let label: String
    let symbol: String
    let active: Bool
    var enabled = true
    var tint = AppColors.lime
    let identifier: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            VStack(spacing: 5) {
                Image(systemName: symbol).font(.title3)
                Text(label).font(.caption2).lineLimit(1)
            }
            .frame(minWidth: 66)
            .padding(.horizontal, 5)
            .padding(.vertical, 9)
            .foregroundStyle(active ? .black : .white)
            .background(active ? tint : Color.white.opacity(0.09), in: RoundedRectangle(cornerRadius: 10))
            .overlay(RoundedRectangle(cornerRadius: 10).stroke(tint.opacity(0.5)))
        }
        .disabled(!enabled)
        .opacity(enabled ? 1 : 0.4)
        .accessibilityIdentifier(identifier)
        .accessibilityValue(active ? "selected" : "unselected")
    }
}

private struct KeyframeButtons: View {
    let canSmooth: Bool
    let color: Color
    let setIdentifier: String
    let smoothIdentifier: String
    let setAction: () -> Void
    let smoothAction: () -> Void

    var body: some View {
        HStack {
            ActionButton("Punkt setzen", identifier: setIdentifier, color: color, action: setAction)
            ActionButton("Glätten", identifier: smoothIdentifier, color: color, enabled: canSmooth, action: smoothAction)
        }
    }
}

private struct ResetButton: View {
    let label: String
    let color: Color
    let identifier: String
    let action: () -> Void

    var body: some View {
        Button(label, action: action)
            .font(.caption.bold())
            .foregroundStyle(color)
            .accessibilityIdentifier(identifier)
    }
}

private struct ActionButton: View {
    let label: String
    let identifier: String
    let color: Color
    var enabled = true
    let action: () -> Void

    init(_ label: String, identifier: String, color: Color, enabled: Bool = true, action: @escaping () -> Void) {
        self.label = label
        self.identifier = identifier
        self.color = color
        self.enabled = enabled
        self.action = action
    }

    var body: some View {
        Button(label, action: action)
            .font(.caption.bold())
            .frame(maxWidth: .infinity)
            .padding(.vertical, 8)
            .background(color.opacity(enabled ? 0.20 : 0.07), in: RoundedRectangle(cornerRadius: 8))
            .foregroundStyle(color.opacity(enabled ? 1 : 0.35))
            .disabled(!enabled)
            .accessibilityIdentifier(identifier)
    }
}

private struct AdjustmentSlider: View {
    let title: String
    let value: Double
    let range: ClosedRange<Double>
    let color: Color
    let identifier: String
    let set: (Double) -> Void
    let finish: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 1) {
            HStack {
                Text(title).font(.caption)
                Spacer()
                Text(String(format: "%.2f", value)).font(.caption2.monospacedDigit())
            }
            Slider(
                value: Binding(get: { value }, set: set),
                in: range,
                onEditingChanged: { if !$0 { finish() } }
            )
            .tint(color)
            .accessibilityIdentifier(identifier)
        }
    }
}

private extension View {
    func chip(active: Bool, color: Color) -> some View {
        self
            .font(.caption)
            .padding(.horizontal, 10)
            .padding(.vertical, 7)
            .foregroundStyle(active ? .black : .white)
            .background(active ? color : Color.white.opacity(0.08), in: Capsule())
            .overlay(Capsule().stroke(color.opacity(0.55)))
            .accessibilityValue(active ? "selected" : "unselected")
    }
}
