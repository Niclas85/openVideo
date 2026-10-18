import SwiftUI

struct TimelinePanel: View {
    @EnvironmentObject private var editor: EditorViewModel
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize

    var body: some View {
        VStack(spacing: 3) {
            if dynamicTypeSize.isAccessibilitySize {
                ViewThatFits(in: .horizontal) {
                    HStack { currentTime; Spacer(); durationTime }
                    VStack(alignment: .leading) { currentTime; durationTime }
                }
                playbackButtons.frame(maxWidth: .infinity)
            } else {
                HStack { currentTime; Spacer(); playbackButtons; Spacer(); durationTime }
            }

            Slider(
                value: Binding(
                    get: { Double(min(editor.trimEndMicros, max(editor.edit.trimInMicros, editor.playheadMicros))) },
                    set: { editor.seek(toMicros: Int64($0.rounded())) }
                ),
                in: Double(editor.edit.trimInMicros)...Double(max(editor.edit.trimInMicros + 1, editor.trimEndMicros))
            )
            .tint(AppColors.lime)
            .disabled(!editor.hasVideo)
            .accessibilityIdentifier("timeline_scrubber")

            if dynamicTypeSize.isAccessibilitySize {
                preciseTime
                HStack { frameBack; Spacer(); frameForward }
                    .font(.caption)
                    .disabled(!editor.hasVideo)
            } else {
                HStack { frameBack; Spacer(); preciseTime; Spacer(); frameForward }
                    .font(.caption)
                    .disabled(!editor.hasVideo)
            }

            EffectTimeline()
                .frame(height: 88)
                .accessibilityIdentifier("timeline_effect_overview")
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 6)
        .background(AppColors.panel)
    }

    private var currentTime: some View {
        Text(format(max(0, editor.playheadMicros - editor.edit.trimInMicros)))
            .font(.caption.monospacedDigit()).fixedSize()
    }

    private var durationTime: some View {
        Text(format(editor.trimEndMicros - editor.edit.trimInMicros))
            .font(.caption.monospacedDigit()).foregroundStyle(AppColors.secondaryText).fixedSize()
    }

    private var playbackButtons: some View {
        HStack {
            Button { editor.skip(seconds: -10) } label: { Image(systemName: "gobackward.10") }
                .accessibilityIdentifier("skip_back")
            Button(action: editor.togglePlayPause) {
                Image(systemName: editor.isPlaying ? "pause.fill" : "play.fill").font(.title3)
            }
            .accessibilityIdentifier("playback_toggle")
            .accessibilityLabel(editor.isPlaying ? "Pause" : "Abspielen")
            .accessibilityValue(editor.isPlaying ? "playing" : "paused")
            Button { editor.skip(seconds: 10) } label: { Image(systemName: "goforward.10") }
                .accessibilityIdentifier("skip_forward")
        }
        .buttonStyle(.plain)
        .disabled(!editor.hasVideo)
    }

    private var preciseTime: some View {
        Text(String(format: "%.3f s", Double(max(0, editor.playheadMicros - editor.edit.trimInMicros)) / 1_000_000))
            .font(.caption.monospacedDigit()).fixedSize()
            .accessibilityIdentifier("playhead_precise")
    }

    private var frameBack: some View {
        Button("−1 Bild") { editor.stepFrame(-1) }.fixedSize()
            .accessibilityIdentifier("frame_back")
    }

    private var frameForward: some View {
        Button("+1 Bild") { editor.stepFrame(1) }.fixedSize()
            .accessibilityIdentifier("frame_forward")
    }

    private func format(_ micros: Int64) -> String {
        let total = max(0, micros / 1_000_000)
        let hours = total / 3600
        let minutes = (total % 3600) / 60
        let seconds = total % 60
        return hours > 0
            ? String(format: "%d:%02d:%02d", hours, minutes, seconds)
            : String(format: "%02d:%02d", minutes, seconds)
    }
}

private struct EffectTimeline: View {
    @EnvironmentObject private var editor: EditorViewModel

    var body: some View {
        Canvas { context, size in
            context.fill(Path(CGRect(origin: .zero, size: size)), with: .color(AppColors.timeline))
            guard editor.hasVideo, editor.durationMicros > 0 else { return }
            let duration = Double(editor.durationMicros)
            func x(_ micros: Int64) -> CGFloat {
                CGFloat((Double(micros) / duration).clamped(to: 0...1)) * size.width
            }
            let laneHeight = size.height * 0.10
            drawCurve(
                context: &context,
                size: size,
                points: zoomPoints,
                y: size.height * 0.04,
                height: size.height * 0.25,
                color: AppColors.zoom,
                x: x
            )
            drawCurve(
                context: &context,
                size: size,
                points: speedPoints,
                y: size.height * 0.34,
                height: size.height * 0.25,
                color: AppColors.speed,
                x: x
            )
            lane(context: &context, size: size, y: size.height * 0.64, height: laneHeight, color: AppColors.filter,
                 active: editor.edit.activeFilter != .none)
            lane(context: &context, size: size, y: size.height * 0.76, height: laneHeight, color: AppColors.format,
                 active: editor.edit.aspectCrop != .original)
            lane(context: &context, size: size, y: size.height * 0.88, height: laneHeight, color: AppColors.stabilize,
                 active: editor.edit.stabilizationEnabled)

            if editor.edit.trimInMicros > 0 || editor.edit.trimOutMicros < editor.durationMicros {
                var trimPath = Path()
                trimPath.move(to: CGPoint(x: x(editor.edit.trimInMicros), y: 0))
                trimPath.addLine(to: CGPoint(x: x(editor.edit.trimInMicros), y: size.height))
                trimPath.move(to: CGPoint(x: x(editor.trimEndMicros), y: 0))
                trimPath.addLine(to: CGPoint(x: x(editor.trimEndMicros), y: size.height))
                context.stroke(trimPath, with: .color(AppColors.trim), lineWidth: 2)
            }
            if let text = editor.edit.textOverlay {
                let rect = CGRect(x: x(text.startMicros), y: size.height - 9,
                                  width: max(4, x(min(text.endMicros, editor.durationMicros)) - x(text.startMicros)), height: 3)
                context.fill(Path(rect), with: .color(.white))
            }
            if let sticker = editor.edit.stickerOverlay {
                let rect = CGRect(x: x(sticker.startMicros), y: size.height - 4,
                                  width: max(4, x(min(sticker.endMicros, editor.durationMicros)) - x(sticker.startMicros)), height: 3)
                context.fill(Path(rect), with: .color(AppColors.sticker))
            }
        }
        .background(AppColors.timeline)
        .overlay(RoundedRectangle(cornerRadius: 2).stroke(.white.opacity(0.12)))
    }

    private var zoomPoints: [(Int64, Double)] {
        if !editor.edit.followKeyframes.isEmpty {
            return editor.edit.followKeyframes.map { ($0.timeMicros, (($0.zoomFactor - 1) / 1.8).clamped(to: 0...1)) }
        }
        if !editor.edit.zoomKeyframes.isEmpty {
            return editor.edit.zoomKeyframes.map { ($0.timeMicros, (($0.value - 1) / 1.8).clamped(to: 0...1)) }
        }
        let value = ((editor.edit.zoomFactor - 1) / 1.8).clamped(to: 0...1)
        return [(0, value), (editor.durationMicros, value)]
    }

    private var speedPoints: [(Int64, Double)] {
        if !editor.edit.speedKeyframes.isEmpty {
            return editor.edit.speedKeyframes.map { ($0.timeMicros, (($0.value - 0.25) / 1.75).clamped(to: 0...1)) }
        }
        let value = ((editor.edit.playbackSpeed - 0.25) / 1.75).clamped(to: 0...1)
        return [(0, value), (editor.durationMicros, value)]
    }

    private func lane(
        context: inout GraphicsContext,
        size: CGSize,
        y: CGFloat,
        height: CGFloat,
        color: Color,
        active: Bool
    ) {
        context.fill(Path(CGRect(x: 0, y: y, width: size.width, height: height)), with: .color(color.opacity(active ? 0.86 : 0.14)))
    }

    private func drawCurve(
        context: inout GraphicsContext,
        size: CGSize,
        points: [(Int64, Double)],
        y: CGFloat,
        height: CGFloat,
        color: Color,
        x: (Int64) -> CGFloat
    ) {
        context.fill(Path(CGRect(x: 0, y: y, width: size.width, height: height)), with: .color(color.opacity(0.14)))
        guard let first = points.first else { return }
        var path = Path()
        path.move(to: CGPoint(x: x(first.0), y: y + height * (1 - first.1)))
        for point in points.dropFirst() {
            path.addLine(to: CGPoint(x: x(point.0), y: y + height * (1 - point.1)))
        }
        context.stroke(path, with: .color(color), style: StrokeStyle(lineWidth: 4, lineCap: .round, lineJoin: .round))
    }
}
