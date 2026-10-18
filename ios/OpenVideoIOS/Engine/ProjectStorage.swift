import Foundation

final class ProjectStorage {
    enum StorageError: LocalizedError {
        case invalidProject
        case missingMedia
        case emptyName

        var errorDescription: String? {
            switch self {
            case .invalidProject: "Das Projekt ist ungültig."
            case .missingMedia: "Die Videodatei des Projekts fehlt."
            case .emptyName: "Bitte einen Projektnamen eingeben."
            }
        }
    }

    private let fileManager: FileManager
    let rootURL: URL
    let projectsURL: URL
    let mediaURL: URL
    let exportsURL: URL
    let trashURL: URL

    let lastProjectPreferenceKey: String

    init(fileManager: FileManager = .default, rootName: String = "openVideo", rootURL: URL? = nil) {
        self.fileManager = fileManager
        let support = fileManager.urls(for: .applicationSupportDirectory, in: .userDomainMask).first!
        self.rootURL = rootURL ?? support.appendingPathComponent(rootName, isDirectory: true)
        lastProjectPreferenceKey = rootURL == nil && rootName == "openVideo"
            ? "openvideo.lastProjectID"
            : "openvideo.lastProjectID.\(self.rootURL.standardizedFileURL.path)"
        projectsURL = self.rootURL.appendingPathComponent("Projects", isDirectory: true)
        mediaURL = self.rootURL.appendingPathComponent("Media", isDirectory: true)
        exportsURL = self.rootURL.appendingPathComponent("Exports", isDirectory: true)
        trashURL = self.rootURL.appendingPathComponent("ProjectTrash", isDirectory: true)
        [self.rootURL, projectsURL, mediaURL, exportsURL, trashURL].forEach {
            try? fileManager.createDirectory(at: $0, withIntermediateDirectories: true)
        }
        // Android disables backup for this local-only media workspace.
        var root = self.rootURL
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try? root.setResourceValues(values)
    }

    func importMedia(from source: URL) throws -> URL {
        let didAccess = source.startAccessingSecurityScopedResource()
        defer { if didAccess { source.stopAccessingSecurityScopedResource() } }
        let ext = source.pathExtension.isEmpty ? "mov" : source.pathExtension.lowercased()
        let destination = mediaURL.appendingPathComponent("\(UUID().uuidString).\(ext)")
        do {
            try fileManager.copyItem(at: source, to: destination)
        } catch {
            guard source.isFileURL else { throw error }
            let data = try Data(contentsOf: source)
            try data.write(to: destination, options: .atomic)
        }
        return destination
    }

    func save(_ project: OpenVideoProject) throws {
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.prettyPrinted, .sortedKeys]
        encoder.dateEncodingStrategy = .custom { date, encoder in
            let formatter = ISO8601DateFormatter()
            formatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
            var container = encoder.singleValueContainer()
            try container.encode(formatter.string(from: date))
        }
        let data = try encoder.encode(project)
        try data.write(to: projectURL(project.id), options: .atomic)
    }

    func load(id: UUID) throws -> OpenVideoProject {
        let data = try Data(contentsOf: projectURL(id))
        let project = try Self.decode(data)
        guard project.id == id, !project.mediaFileName.isEmpty, project.mediaFileName != ".", project.mediaFileName != "..",
              project.mediaFileName == (project.mediaFileName as NSString).lastPathComponent,
              !project.mediaFileName.contains("\\") else { throw StorageError.invalidProject }
        guard fileManager.fileExists(atPath: mediaFileURL(for: project).path) else {
            throw StorageError.missingMedia
        }
        return project
    }

    func summaries() -> [StoredProjectSummary] {
        summaries(in: projectsURL)
    }

    func trashSummaries() -> [StoredProjectSummary] {
        summaries(in: trashURL)
    }

    private func summaries(in directory: URL) -> [StoredProjectSummary] {
        guard let files = try? fileManager.contentsOfDirectory(
            at: directory,
            includingPropertiesForKeys: [.contentModificationDateKey],
            options: [.skipsHiddenFiles]
        ) else { return [] }
        return files.compactMap { url in
            guard url.pathExtension == "json",
                  let id = UUID(uuidString: url.deletingPathExtension().lastPathComponent),
                  let data = try? Data(contentsOf: url),
                  let project = try? Self.decode(data), project.id == id else { return nil }
            return StoredProjectSummary(id: id, name: project.name, modifiedAt: project.modifiedAt)
        }.sorted { $0.modifiedAt > $1.modifiedAt }
    }

    func rename(id: UUID, name: String) throws -> OpenVideoProject {
        var project = try load(id: id)
        let cleaned = AndroidTextRules.projectName(name)
        guard !cleaned.isEmpty else { throw StorageError.emptyName }
        project.name = cleaned
        project.modifiedAt = .projectTimestamp
        try save(project)
        return project
    }

    func duplicate(id: UUID) throws -> OpenVideoProject {
        var project = try load(id: id)
        project.id = UUID()
        project.name = AndroidTextRules.prefix(project.name, utf16Limit: 90) + " – Kopie"
        project.createdAt = .projectTimestamp
        project.modifiedAt = project.createdAt
        try save(project)
        return project
    }

    // Move only the project record. Shared media is retained for duplicates and recovery.
    func moveToTrash(id: UUID) throws {
        try fileManager.moveItem(at: projectURL(id), to: trashURL.appendingPathComponent("\(id.uuidString).json"))
    }

    func restoreFromTrash(id: UUID) throws {
        try fileManager.moveItem(at: trashURL.appendingPathComponent("\(id.uuidString).json"), to: projectURL(id))
    }

    private static func decode(_ data: Data) throws -> OpenVideoProject {
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .custom { decoder in
            let container = try decoder.singleValueContainer()
            let value = try container.decode(String.self)
            let formatter = ISO8601DateFormatter()
            formatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
            if let date = formatter.date(from: value) { return date }
            formatter.formatOptions = [.withInternetDateTime]
            if let date = formatter.date(from: value) { return date }
            throw DecodingError.dataCorruptedError(in: container, debugDescription: "Invalid project date")
        }
        return try decoder.decode(OpenVideoProject.self, from: data)
    }

    func mediaFileURL(for project: OpenVideoProject) -> URL {
        mediaURL.appendingPathComponent(project.mediaFileName)
    }

    func uniqueExportURL(baseName: String, extension ext: String) -> URL {
        var base = baseName.trimmingCharacters(in: .whitespacesAndNewlines)
        if base.hasSuffix(".\(ext)") { base.removeLast(ext.count + 1) }
        let cleaned = base
            .replacingOccurrences(of: "[^A-Za-z0-9._ -]", with: "_", options: .regularExpression)
            .replacingOccurrences(of: "\\s+", with: "_", options: .regularExpression)
            .trimmingCharacters(in: CharacterSet(charactersIn: "._- "))
        let safe = cleaned.isEmpty ? "export_\(Int64(Date().timeIntervalSince1970 * 1000))" : String(cleaned.prefix(80))
        var candidate = exportsURL.appendingPathComponent("\(safe).\(ext)")
        var suffix = 2
        while fileManager.fileExists(atPath: candidate.path) {
            candidate = exportsURL.appendingPathComponent("\(safe)_\(suffix).\(ext)")
            suffix += 1
        }
        return candidate
    }

    private func projectURL(_ id: UUID) -> URL {
        projectsURL.appendingPathComponent("\(id.uuidString).json")
    }
}
