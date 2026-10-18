import CoreTransferable
import PhotosUI
import SwiftUI
import UniformTypeIdentifiers

struct EditorView: View {
    @EnvironmentObject private var editor: EditorViewModel
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    @Environment(\.verticalSizeClass) private var verticalSizeClass
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize
    @State private var selectedMovie: PhotosPickerItem?
    @State private var showPicker = false
    @State private var showProjects = false
    @State private var showExport = false
    @State private var exportName = "mein_video"
    @State private var importTask: Task<Void, Never>?
    @State private var importing = false

    var body: some View {
        VStack(spacing: 0) {
            if dynamicTypeSize.isAccessibilitySize {
                ScrollView {
                    VStack(spacing: 8) {
                        topBar
                        portraitPreview
                        TimelinePanel()
                        ControlPanel(scrollsVertically: false)
                    }
                }
                .scrollDismissesKeyboard(.interactively)
                .accessibilityIdentifier("editor_controls")
            } else {
            topBar
            GeometryReader { geometry in
                // Keyboard avoidance changes the available height in portrait.
                // Window traits remain stable when the keyboard appears.
                if editor.hasVideo && (geometry.size.width >= 840 || horizontalSizeClass == .regular || verticalSizeClass == .compact) {
                    HStack(spacing: 0) {
                        VStack(spacing: 8) {
                            PreviewSurface(importAction: presentPicker)
                            TimelinePanel()
                        }
                        .padding(8)
                        .frame(width: geometry.size.width * (geometry.size.width >= 840 ? 0.67 : 0.58))
                        ControlPanel()
                    }
                } else {
                    ScrollView {
                      VStack(spacing: 8) {
                        portraitPreview
                        TimelinePanel()
                        ControlPanel(scrollsVertically: false)
                      }
                    }
                    .scrollDismissesKeyboard(.interactively)
                    .accessibilityIdentifier("editor_controls")
                }
            }
            }
        }
        .background(AppColors.background.ignoresSafeArea())
        .foregroundStyle(.white)
        .photosPicker(
            isPresented: $showPicker,
            selection: $selectedMovie,
            matching: .videos,
            photoLibrary: .shared()
        )
        .onChange(of: selectedMovie) { _, item in
            guard let item else { return }
            importTask?.cancel()
            let selectionVersion = editor.mediaSelectionVersion
            importing = true
            importTask = Task {
                defer { if !Task.isCancelled { importing = false } }
                do {
                    let movie = try await item.loadTransferable(type: ImportedMovie.self)
                    if let movie {
                        defer { try? FileManager.default.removeItem(at: movie.url) }
                        guard !Task.isCancelled, editor.mediaSelectionVersion == selectionVersion else { return }
                        editor.importVideo(from: movie.url)
                    } else if !Task.isCancelled, editor.mediaSelectionVersion == selectionVersion { editor.message = "Video konnte nicht ausgewählt werden." }
                } catch {
                    if !Task.isCancelled, editor.mediaSelectionVersion == selectionVersion { editor.message = "Video konnte nicht ausgewählt werden: \(error.localizedDescription)" }
                }
                if !Task.isCancelled { selectedMovie = nil }
            }
        }
        .sheet(isPresented: $showProjects) { ProjectPicker() }
        .sheet(
            isPresented: Binding(
                get: { editor.shareURL != nil },
                set: { if !$0 { editor.shareURL = nil } }
            )
        ) {
            if let url = editor.shareURL { ShareSheet(items: [url]) }
        }
        .alert("Video exportieren", isPresented: $showExport) {
            TextField("Dateiname", text: $exportName)
            Button("Abbrechen", role: .cancel) {}
            Button("Exportieren") { editor.exportVideo(named: exportName) }
        } message: {
            Text("Bitte die App während des Exports geöffnet lassen. Danach kannst du das Video teilen oder in Fotos bzw. Dateien sichern.")
        }
        .overlay(alignment: .bottom) {
            if let message = editor.message, editor.shareURL == nil {
                Text(message).font(.callout).padding(12)
                    .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 12))
                    .padding().accessibilityIdentifier("editor_notice").allowsHitTesting(false)
            }
        }
        .overlay(alignment: .top) {
            if importing {
                ProgressView("Video wird geladen…").padding(12)
                    .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 12))
                    .accessibilityIdentifier("import_progress").allowsHitTesting(false)
                    .padding(.top, 56)
            }
        }
        .task(id: editor.message) {
            let notice = editor.message
            guard notice != nil else { return }
            try? await Task.sleep(for: .seconds(4))
            if !Task.isCancelled, editor.message == notice { editor.message = nil }
        }
    }

    private func presentPicker() {
        importTask?.cancel()
        importing = false
        selectedMovie = nil
        showPicker = true
    }

    @ViewBuilder
    private var portraitPreview: some View {
        if editor.hasVideo {
            PreviewSurface(importAction: presentPicker)
                .aspectRatio(16 / 9, contentMode: .fit)
                .padding(.horizontal, 8)
        } else {
            PreviewSurface(importAction: presentPicker)
                .padding(.horizontal, 8)
        }
    }

    private var brand: some View {
        HStack(spacing: 7) {
            Image(systemName: "play.rectangle.fill").foregroundStyle(AppColors.lime)
            VStack(alignment: .leading, spacing: 0) {
                Text("openVideo").font(.headline.bold()).fixedSize(horizontal: false, vertical: true)
                Text(editor.exporting ? editor.processingProgress.map { "Export: \(Int($0 * 100)) %" } ?? "Export läuft …" : (editor.saveStatus.isEmpty ? "Studio" : editor.saveStatus))
                    .font(dynamicTypeSize.isAccessibilitySize ? .caption2 : .system(size: 9, weight: .medium))
                    .foregroundStyle(AppColors.secondaryText)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
    }

    private var topActions: some View {
        Group {
            TopBarButton(symbol: "plus", label: "Import", identifier: "import_top", action: presentPicker)
            TopBarButton(symbol: "folder", label: "Laden", identifier: "load_project") {
                editor.refreshSavedProjects(); showProjects = true
            }
            TopBarButton(symbol: "square.and.arrow.down", label: "Sichern", identifier: "save_project",
                         enabled: editor.hasVideo, action: { editor.saveProject() })
            TopBarButton(symbol: editor.exporting ? "xmark" : "square.and.arrow.up",
                         label: editor.exporting ? "Stop" : "Export",
                         identifier: editor.exporting ? "export_cancel" : "export",
                         enabled: editor.hasVideo,
                         action: editor.exporting ? editor.cancelExport : { exportName = editor.project?.name ?? "mein_video"; showExport = true })
        }
    }

    @ViewBuilder
    private var topBar: some View {
        if dynamicTypeSize.isAccessibilitySize {
            VStack(alignment: .leading, spacing: 12) {
                brand
                LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 12) { topActions }
            }
            .padding(12)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Color(red: 0.055, green: 0.063, blue: 0.086))
        } else {
            HStack(spacing: 4) { brand; Spacer(); topActions }
                .padding(.horizontal, 10)
                .frame(height: 54)
                .background(Color(red: 0.055, green: 0.063, blue: 0.086))
        }
    }

}

private struct TopBarButton: View {
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize
    let symbol: String
    let label: String
    let identifier: String
    var enabled = true
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            VStack(spacing: 1) {
                Image(systemName: symbol).font(dynamicTypeSize.isAccessibilitySize ? .title3 : .system(size: 15, weight: .semibold))
                Text(label).font(dynamicTypeSize.isAccessibilitySize ? .caption2 : .system(size: 8, weight: .medium))
                    .fixedSize(horizontal: false, vertical: true)
            }
            .frame(width: dynamicTypeSize.isAccessibilitySize ? nil : 42,
                   height: dynamicTypeSize.isAccessibilitySize ? nil : 42)
            .frame(maxWidth: dynamicTypeSize.isAccessibilitySize ? .infinity : nil, minHeight: 42)
        }
        .disabled(!enabled)
        .opacity(enabled ? 1 : 0.35)
        .accessibilityIdentifier(identifier)
    }
}

private struct ProjectPicker: View {
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize
    @EnvironmentObject private var editor: EditorViewModel
    @Environment(\.dismiss) private var dismiss
    @State private var renameID: UUID?
    @State private var renameName = ""
    @State private var deleteID: UUID?

    private var actionLayout: AnyLayout {
        dynamicTypeSize.isAccessibilitySize
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: 12))
            : AnyLayout(HStackLayout())
    }

    var body: some View {
        NavigationStack {
            Group {
                if editor.savedProjects.isEmpty && editor.trashedProjects.isEmpty {
                    ContentUnavailableView(
                        "Keine Projekte",
                        systemImage: "folder",
                        description: Text("Noch keine gespeicherten Projekte vorhanden.")
                    )
                } else {
                    List {
                    ForEach(editor.savedProjects) { project in
                        VStack(alignment: .leading) {
                        Button {
                            editor.loadProject(id: project.id)
                            dismiss()
                        } label: {
                            VStack(alignment: .leading, spacing: 4) {
                                Text(project.name).foregroundStyle(.primary)
                                Text(project.modifiedAt.formatted(date: .abbreviated, time: .shortened))
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                        }
                        .accessibilityIdentifier("load_saved_project_\(project.id.uuidString)")
                        actionLayout {
                            Button("Umbenennen") { renameName = project.name; renameID = project.id }
                                .accessibilityIdentifier("rename_project_\(project.id.uuidString)")
                            Button("Kopie") { editor.duplicateProject(id: project.id) }
                                .accessibilityIdentifier("duplicate_project_\(project.id.uuidString)")
                            Button("Löschen", role: .destructive) { deleteID = project.id }
                                .accessibilityIdentifier("delete_project_\(project.id.uuidString)")
                        }
                        .font(.caption)
                        .fixedSize(horizontal: false, vertical: true)
                        .buttonStyle(.borderless)
                        }
                    }
                    if !editor.trashedProjects.isEmpty {
                        Section("Papierkorb") {
                            ForEach(editor.trashedProjects) { project in
                                Button("Wiederherstellen: \(project.name)") { editor.restoreProject(id: project.id) }
                                    .accessibilityIdentifier("restore_project_\(project.id.uuidString)")
                            }
                        }
                    }
                    if let id = editor.lastDeletedProjectID {
                        Button("Löschen rückgängig") { editor.restoreProject(id: id) }
                            .accessibilityIdentifier("restore_last_project")
                    }
                    }
                }
            }
            .navigationTitle("Projekt laden")
            .navigationBarTitleDisplayMode(dynamicTypeSize.isAccessibilitySize ? .inline : .automatic)
            .alert("Projekt umbenennen", isPresented: Binding(get: { renameID != nil }, set: { if !$0 { renameID = nil } })) {
                TextField("Projektname", text: $renameName)
                    .accessibilityIdentifier("project_name_input")
                    .onChange(of: renameName) { _, value in renameName = AndroidTextRules.prefix(value, utf16Limit: 100) }
                Button("Abbrechen", role: .cancel) { renameID = nil }
                Button("Speichern") {
                    if let id = renameID { editor.renameProject(id: id, name: renameName) }
                    renameID = nil
                }.disabled(AndroidTextRules.trimmed(renameName).isEmpty)
            }
            .alert("Projekt löschen?", isPresented: Binding(get: { deleteID != nil }, set: { if !$0 { deleteID = nil } })) {
                Button("Abbrechen", role: .cancel) { deleteID = nil }
                Button("In Papierkorb", role: .destructive) {
                    if let id = deleteID { editor.deleteProject(id: id) }
                    deleteID = nil
                }
            } message: { Text("Das Projekt wird in den Papierkorb verschoben. Das Quellvideo bleibt unverändert.") }
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Schließen") { dismiss() }
                }
            }
        }
    }
}

private final class ImportedMovie: Transferable {
    let url: URL
    init(url: URL) { self.url = url }
    deinit { try? FileManager.default.removeItem(at: url) }

    static var transferRepresentation: some TransferRepresentation {
        FileRepresentation(importedContentType: .movie) { received in
            let temporary = FileManager.default.temporaryDirectory
                .appendingPathComponent("\(UUID().uuidString).\(received.file.pathExtension.isEmpty ? "mov" : received.file.pathExtension)")
            try FileManager.default.copyItem(at: received.file, to: temporary)
            return ImportedMovie(url: temporary)
        }
    }
}

private struct ShareSheet: UIViewControllerRepresentable {
    let items: [Any]

    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }

    func updateUIViewController(_ controller: UIActivityViewController, context: Context) {}
}
