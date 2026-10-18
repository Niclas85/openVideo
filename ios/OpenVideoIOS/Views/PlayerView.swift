import AVKit
import SwiftUI

struct PlayerView: UIViewControllerRepresentable {
    let player: AVPlayer

    func makeUIViewController(context: Context) -> AVPlayerViewController {
        let controller = AVPlayerViewController()
        controller.player = player
        controller.showsPlaybackControls = false
        controller.videoGravity = .resizeAspect
        controller.view.backgroundColor = .black
        return controller
    }

    func updateUIViewController(_ controller: AVPlayerViewController, context: Context) {
        controller.player = player
    }
}

struct PreviewSurface: View {
    @EnvironmentObject private var editor: EditorViewModel
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize
    let importAction: () -> Void

    var body: some View {
        if !editor.hasVideo {
            emptyState
                .frame(maxWidth: .infinity)
                .background(Color.black.accessibilityIdentifier("preview_surface"))
                .clipShape(RoundedRectangle(cornerRadius: 8))
        } else {
        GeometryReader { geometry in
            ZStack {
                Color.black
                    .accessibilityIdentifier("preview_surface")
                if editor.hasVideo {
                    let output = editor.previewOriginal ? editor.sourceSize : EffectRenderer.outputSize(source: editor.sourceSize, aspect: editor.edit.aspectCrop, canvas: editor.canvasSize)
                    let scale = min(geometry.size.width / max(1, output.width), geometry.size.height / max(1, output.height))
                    let viewport = CGSize(width: output.width * scale, height: output.height * scale)
                    ZStack {
                    PlayerView(player: editor.player).allowsHitTesting(false)
                    Color.clear.contentShape(Rectangle()).gesture(
                        SpatialTapGesture().onEnded { event in
                            editor.previewTapped(.init(x: event.location.x / max(1, viewport.width),
                                                       y: event.location.y / max(1, viewport.height)))
                        }
                    )
                    previewOverlays(size: viewport)
                    Button(action: editor.togglePlayPause) {
                        Image(systemName: editor.isPlaying ? "pause.fill" : "play.fill")
                            .font(.title2)
                            .foregroundStyle(.white)
                            .padding(13)
                            .background(.black.opacity(0.55), in: Circle())
                    }
                    .accessibilityIdentifier(editor.isPlaying ? "pause" : "play")
                    }
                    .frame(width: viewport.width, height: viewport.height)
                    .clipped()
                    .position(x: geometry.size.width / 2, y: geometry.size.height / 2)
                } else {
                    emptyState
                }
            }
            .contentShape(Rectangle())
            .clipShape(RoundedRectangle(cornerRadius: 8))
        }
        }
    }

    private var emptyState: some View {
        VStack(spacing: 12) {
            Image(systemName: "film.stack")
                .font(.system(size: 38))
                .foregroundStyle(AppColors.lime)
            Text("Video auswählen und lokal bearbeiten")
                .font(.headline)
                .fixedSize(horizontal: false, vertical: true)
                .accessibilityIdentifier("preview_hint")
            Button("Video auswählen", systemImage: "video.badge.plus", action: importAction)
                .labelStyle(PreviewImportLabelStyle())
                .buttonStyle(.borderedProminent)
                .buttonBorderShape(dynamicTypeSize.isAccessibilitySize ? .roundedRectangle(radius: 12) : .automatic)
                .fixedSize(horizontal: false, vertical: true)
                .tint(AppColors.lime)
                .foregroundStyle(.black)
                .accessibilityIdentifier("import_video")
            Button("Testvideo laden", systemImage: "play.rectangle", action: editor.loadTestVideo)
                .labelStyle(PreviewImportLabelStyle())
                .buttonStyle(.bordered)
                .buttonBorderShape(dynamicTypeSize.isAccessibilitySize ? .roundedRectangle(radius: 12) : .automatic)
                .fixedSize(horizontal: false, vertical: true)
                .accessibilityIdentifier("load_test_video")
        }
        .multilineTextAlignment(.center)
        .padding()
    }

    @ViewBuilder
    private func previewOverlays(size: CGSize) -> some View {
        if !editor.previewOriginal {
            ForEach(editor.detectedBoxes) { box in
                let crop = EffectRenderer.normalizedCrop(edit: editor.edit, sourceMicros: editor.playheadMicros,
                    sourceSize: editor.sourceSize, outputSize: EffectRenderer.outputSize(source: editor.sourceSize, aspect: editor.edit.aspectCrop, canvas: editor.canvasSize))
                let rect = CGRect(x: (box.left - crop.minX) / crop.width, y: (box.top - crop.minY) / crop.height,
                    width: (box.right - box.left) / crop.width, height: (box.bottom - box.top) / crop.height)
                    .intersection(CGRect(x: 0, y: 0, width: 1, height: 1))
                if !rect.isNull && !rect.isEmpty {
                    Button { editor.selectDetectedBox(box) } label: {
                        Rectangle().stroke(box.id == editor.selectedBoxID ? AppColors.lime : .white, lineWidth: 3)
                            .contentShape(Rectangle())
                    }
                    .frame(width: size.width * rect.width, height: size.height * rect.height)
                    .position(x: size.width * rect.midX, y: size.height * rect.midY)
                    .accessibilityIdentifier("detected_object_\(editor.detectedBoxes.firstIndex(of: box) ?? 0)")
                }
            }
            if editor.edit.followKeyframes.isEmpty {
                Circle()
                    .stroke(AppColors.zoom, lineWidth: 2)
                    .frame(width: 22, height: 22)
                    .position(
                        x: size.width * editor.edit.focusPoint.x,
                        y: size.height * editor.edit.focusPoint.y
                    )
            }
            if editor.edit.activeFilter != .none || !editor.edit.colorAdjustments.isNeutral {
                Text(editor.edit.activeFilter.displayName)
                    .font(.caption2.bold())
                    .padding(.horizontal, 7)
                    .padding(.vertical, 4)
                    .background(AppColors.filter.opacity(0.9), in: Capsule())
                    .foregroundStyle(.black)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
                    .padding(8)
                    .accessibilityIdentifier("filter_active_marker")
            }
        }
    }

}

private struct PreviewImportLabelStyle: LabelStyle {
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize

    @ViewBuilder
    func makeBody(configuration: Configuration) -> some View {
        if dynamicTypeSize.isAccessibilitySize {
            VStack(spacing: 6) {
                configuration.icon
                configuration.title
                    .fixedSize(horizontal: false, vertical: true)
            }
        } else {
            Label(configuration).labelStyle(.titleAndIcon)
        }
    }
}
