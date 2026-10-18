import AVFoundation
import Combine
import Foundation

@MainActor
final class EditorViewModel: ObservableObject {
    @Published private(set) var project: OpenVideoProject?
    @Published var edit = EditState()
    @Published private(set) var mediaURL: URL?
    @Published private(set) var durationMicros: Int64 = 0
    @Published private(set) var playheadMicros: Int64 = 0
    @Published private(set) var isPlaying = false
    @Published private(set) var sourceSize = CGSize(width: 1920, height: 1080)
    @Published private(set) var frameStepMicros: Int64 = 33_000
    @Published private(set) var sourceFrameRate: Float = 30
    @Published var detectedBoxes: [DetectedBox] = []
    @Published var selectedBoxID: UUID?
    @Published var previewOriginal = false
    @Published private(set) var canUndo = false
    @Published private(set) var canRedo = false
    @Published private(set) var detecting = false
    @Published private(set) var trackingQuality: TrackingQuality?
    @Published private(set) var processingLabel: String?
    @Published private(set) var processingProgress: Double?
    @Published private(set) var exporting = false
    @Published private(set) var savedProjects: [StoredProjectSummary] = []
    @Published private(set) var trashedProjects: [StoredProjectSummary] = []
    @Published private(set) var lastDeletedProjectID: UUID?
    @Published var message: String?
    @Published var shareURL: URL?
    @Published private(set) var saveStatus = ""

    let player = AVPlayer()

    private let storage: ProjectStorage
    private let analyzer = VisionAnalyzer()
    private let exporter = VideoExporter()
    private var periodicObserver: Any?
    private var playerStatusObserver: NSKeyValueObservation?
    private var autosaveTask: Task<Void, Never>?
    private var previewTask: Task<Void, Never>?
    private var exportTask: Task<Void, Never>?
    private var configureTask: Task<Void, Never>?
    private var mediaGeneration = UUID()
    private var exportGeneration = UUID()
    private var followGeneration = UUID()
    private var optimizeGeneration = UUID()
    private var stabilizeGeneration = UUID()
    private var pendingImportID: UUID?
    private var followJob: AnalysisJob?
    private var optimizeJob: AnalysisJob?
    private var stabilizeJob: AnalysisJob?
    private var audioObservers: [NSObjectProtocol] = []
    private struct Snapshot {
        var edit: EditState
        var boxes: [DetectedBox]
        var selection: UUID?
        var quality: TrackingQuality?
    }
    private var undoStack: [Snapshot] = []
    private var redoStack: [Snapshot] = []
    private var continuousEditSnapshot: Snapshot?
    private var lastProjectKey: String { storage.lastProjectPreferenceKey }

    init(storage: ProjectStorage? = nil) {
        let isUITesting = ProcessInfo.processInfo.environment["OPENVIDEO_UI_TEST"] == "1"
        let requestedRoot = ProcessInfo.processInfo.environment["OPENVIDEO_UI_TEST_STORE"] ?? "openVideoUITests"
        let testRoot = requestedRoot.hasPrefix("openVideoUITests") && !requestedRoot.contains("/") ? requestedRoot : "openVideoUITests"
        self.storage = storage ?? ProjectStorage(rootName: isUITesting ? testRoot : "openVideo")
        installPlayerObservers()
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
        audioObservers.append(NotificationCenter.default.addObserver(forName: AVAudioSession.interruptionNotification, object: nil, queue: .main) { [weak self] note in
            guard let raw = note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt,
                  AVAudioSession.InterruptionType(rawValue: raw) == .began else { return }
            Task { @MainActor in self?.pauseForBackground() }
        })
        audioObservers.append(NotificationCenter.default.addObserver(forName: AVAudioSession.routeChangeNotification, object: nil, queue: .main) { [weak self] note in
            guard let raw = note.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt,
                  AVAudioSession.RouteChangeReason(rawValue: raw) == .oldDeviceUnavailable else { return }
            Task { @MainActor in self?.pauseForBackground() }
        })
        refreshSavedProjects()
        if !isUITesting || ProcessInfo.processInfo.environment["OPENVIDEO_UI_TEST_RESTORE"] == "1" { restoreLastSession() }
    }

    deinit {
        if let periodicObserver { player.removeTimeObserver(periodicObserver) }
        audioObservers.forEach(NotificationCenter.default.removeObserver)
        playerStatusObserver?.invalidate()
    }

    var hasVideo: Bool { project != nil && mediaURL != nil && durationMicros > 0 }
    var mediaSelectionVersion: UUID { mediaGeneration }
    var canvasSize: CGSize { CGSize(width: max(2, project?.canvasWidth ?? 1920), height: max(2, project?.canvasHeight ?? 1080)) }
    var trimEndMicros: Int64 {
        edit.trimOutMicros > edit.trimInMicros ? edit.trimOutMicros : durationMicros
    }

    func importVideo(from url: URL) {
        cancelProjectWork()
        message = nil
        do {
            let copied = try storage.importMedia(from: url)
            let formatter = DateFormatter()
            formatter.locale = .current
            formatter.dateFormat = "yyyy-MM-dd HH:mm:ss"
            let name = "Video " + formatter.string(from: Date())
            let newProject = OpenVideoProject(name: name, mediaFileName: copied.lastPathComponent)
            project = newProject
            pendingImportID = newProject.id
            edit = newProject.edit
            durationMicros = 0
            playheadMicros = 0
            mediaURL = copied
            undoStack.removeAll()
            redoStack.removeAll()
            updateHistoryFlags()
            configurePlayer(url: copied)
            saveProject(showMessage: false)
        } catch {
            message = "Video konnte nicht importiert werden: \(error.localizedDescription)"
        }
    }

    func loadTestVideo() {
        guard let url = Bundle.main.url(forResource: "people_sample", withExtension: "mp4") else {
            message = "Das Testvideo fehlt im App-Bundle."
            return
        }
        importVideo(from: url)
    }

    func refreshSavedProjects() {
        savedProjects = storage.summaries()
        trashedProjects = storage.trashSummaries()
    }

    func renameProject(id: UUID, name: String) {
        do {
            let cleaned = AndroidTextRules.projectName(name)
            guard !cleaned.isEmpty else { throw ProjectStorage.StorageError.emptyName }
            if project?.id == id {
                project?.name = cleaned
                saveProject(showMessage: false)
            } else { _ = try storage.rename(id: id, name: cleaned) }
            refreshSavedProjects()
        } catch { message = error.localizedDescription }
    }

    func duplicateProject(id: UUID) {
        do {
            if project?.id == id { saveProject(showMessage: false) }
            _ = try storage.duplicate(id: id)
            refreshSavedProjects()
        } catch { message = error.localizedDescription }
    }

    func deleteProject(id: UUID) {
        do {
            if project?.id == id {
                autosaveTask?.cancel()
                saveProject(showMessage: false)
            }
            try storage.moveToTrash(id: id)
            if project?.id == id { clearCurrentVideo() }
            lastDeletedProjectID = id
            refreshSavedProjects()
        } catch { message = error.localizedDescription }
    }

    func restoreProject(id: UUID) {
        do {
            try storage.restoreFromTrash(id: id)
            if lastDeletedProjectID == id { lastDeletedProjectID = nil }
            refreshSavedProjects()
        } catch { message = error.localizedDescription }
    }

    func saveProject(showMessage: Bool = true) {
        guard pendingImportID == nil else { return }
        guard var current = project else {
            if showMessage { message = "Bitte zuerst ein Video auswählen." }
            return
        }
        current.edit = edit
        current.modifiedAt = .projectTimestamp
        saveStatus = "Speichern …"
        do {
            try storage.save(current)
            project = current
            saveStatus = "Gespeichert"
            UserDefaults.standard.set(current.id.uuidString, forKey: lastProjectKey)
            refreshSavedProjects()
            if showMessage { message = "Projekt gespeichert: \(current.name)" }
        } catch {
            saveStatus = "Speichern fehlgeschlagen – bitte erneut speichern"
            message = "Projekt konnte nicht gespeichert werden: \(error.localizedDescription)"
        }
    }

    func loadProject(id: UUID) {
        do {
            let stored = try storage.load(id: id)
            cancelProjectWork()
            project = stored
            saveStatus = "Gespeichert"
            edit = stored.edit
            edit.autoOptimizeEnabled = false
            edit.stabilizationEnabled = !edit.stabilizationKeyframes.isEmpty
            durationMicros = 0
            playheadMicros = 0
            mediaURL = storage.mediaFileURL(for: stored)
            undoStack.removeAll()
            redoStack.removeAll()
            updateHistoryFlags()
            configurePlayer(url: storage.mediaFileURL(for: stored))
            UserDefaults.standard.set(stored.id.uuidString, forKey: lastProjectKey)
            message = "Projekt geladen: \(stored.name)"
        } catch {
            refreshSavedProjects()
            message = "Projekt konnte nicht geladen werden: \(error.localizedDescription)"
        }
    }

    func togglePlayPause() {
        guard hasVideo else { return }
        if player.timeControlStatus == .playing {
            player.pause()
        } else {
            try? AVAudioSession.sharedInstance().setActive(true)
            if playheadMicros >= trimEndMicros - 50_000 {
                seek(toMicros: edit.trimInMicros)
            }
            player.playImmediately(atRate: playbackRate(at: playheadMicros))
        }
    }

    func seek(toMicros value: Int64) {
        guard hasVideo else { return }
        let clamped = min(max(0, value), durationMicros)
        player.seek(
            to: CMTime(value: clamped, timescale: 1_000_000),
            toleranceBefore: .zero,
            toleranceAfter: .zero
        )
        playheadMicros = clamped
    }

    func skip(seconds: Double) {
        seek(toMicros: min(trimEndMicros, max(edit.trimInMicros, playheadMicros + Int64(seconds * 1_000_000))))
    }

    func stepFrame(_ direction: Int) {
        player.pause()
        isPlaying = false
        seek(toMicros: min(trimEndMicros, max(edit.trimInMicros, playheadMicros + Int64(direction) * frameStepMicros)))
    }

    func pauseForBackground() { player.pause(); isPlaying = false }

    func previewTapped(_ point: NormalizedPoint) {
        guard hasVideo else { return }
        cancelFollowAnalysis()
        mutate { $0.focusPoint = point; $0.followKeyframes = []; $0.followZoomMultiplier = 1; $0.zoomStartMicros = playheadMicros }
        selectedBoxID = detectedBoxes.min {
            hypot($0.center.x - point.x, $0.center.y - point.y) <
            hypot($1.center.x - point.x, $1.center.y - point.y)
        }?.id
    }

    func toggleFollow() {
        guard let mediaURL else { return }
        if detecting {
            followJob?.cancel()
            followGeneration = UUID()
            detecting = false
            processingLabel = nil
            processingProgress = nil
            return
        }
        if !detectedBoxes.isEmpty || !edit.followKeyframes.isEmpty {
            followGeneration = UUID()
            edit.followKeyframes = []
            edit.followZoomMultiplier = 1
            edit.focusPoint = .init(x: 0.5, y: 0.5)
            edit.zoomStartMicros = 0
            afterEditChanged()
            detectedBoxes = []
            selectedBoxID = nil
            trackingQuality = nil
            return
        }
        detecting = true
        let generation = UUID()
        followGeneration = generation
        processingLabel = "Objekte suchen"
        processingProgress = 0
        followJob?.cancel()
        followJob = analyzer.detectObjects(sourceURL: mediaURL, at: playheadMicros) { [weak self] result in
            guard let self, self.followGeneration == generation else { return }
            self.detecting = false
            self.processingLabel = nil
            self.processingProgress = nil
            switch result {
            case .success(let boxes):
                self.detectedBoxes = boxes
                self.selectedBoxID = nil
                self.message = "Motiv antippen, um die Verfolgung zu starten."
            case .failure(let error):
                self.message = error.localizedDescription
            }
        }
    }

    func selectDetectedBox(_ box: DetectedBox) {
        guard let mediaURL else { return }
        mutate {
            $0.followKeyframes = []
            $0.followZoomMultiplier = 1
            $0.zoomFactor = box.recommendedFollowZoom
            $0.zoomStartMicros = 0
            $0.focusPoint = box.center
        }
        selectedBoxID = box.id
        detectedBoxes = [box]
        detecting = true
        let generation = UUID()
        followGeneration = generation
        processingLabel = "Folgen berechnen"
        processingProgress = 0
        let start = max(edit.trimInMicros, playheadMicros)
        let end = max(start + 100_000, trimEndMicros)
        followJob?.cancel()
        followJob = analyzer.trackObject(
            sourceURL: mediaURL,
            initial: box,
            startMicros: start,
            endMicros: end,
            progress: { [weak self] value in
                guard let self, self.followGeneration == generation else { return }
                self.processingProgress = value
            },
            completion: { [weak self] result in
                guard let self, self.followGeneration == generation else { return }
                self.detecting = false
                self.processingLabel = nil
                self.processingProgress = nil
                switch result {
                case .success(let path):
                    self.edit.followKeyframes = path
                    self.edit.focusPoint = path.first?.box.center ?? box.center
                    self.edit.zoomFactor = path.first?.zoomFactor ?? box.recommendedFollowZoom
                    self.edit.followZoomMultiplier = 1
                    self.afterEditChanged()
                    self.trackingQuality = (path.last?.timeMicros ?? 0) < end - 300_000
                        ? .uncertain : MediaAnalysisRules.trackingQuality(path)
                    self.message = "Objektverfolgung berechnet."
                case .failure(let error):
                    self.message = "Objektverfolgung fehlgeschlagen: \(error.localizedDescription)"
                }
            }
        )
    }

    func undo() {
        guard let previous = undoStack.popLast() else { return }
        redoStack.append(snapshot())
        restore(previous)
        afterEditChanged()
        updateHistoryFlags()
    }

    func redo() {
        guard let next = redoStack.popLast() else { return }
        undoStack.append(snapshot())
        restore(next)
        afterEditChanged()
        updateHistoryFlags()
    }

    func beginContinuousEdit() {
        if continuousEditSnapshot == nil { continuousEditSnapshot = snapshot() }
    }

    func finishContinuousEdit() {
        if let snapshot = continuousEditSnapshot, snapshot.edit != edit {
            undoStack.append(snapshot)
            if undoStack.count > 80 { undoStack.removeFirst() }
            redoStack.removeAll()
        }
        continuousEditSnapshot = nil
        updateHistoryFlags()
        scheduleAutosave()
    }

    func setZoom(_ value: Double) {
        beginContinuousEdit()
        edit.zoomFactor = value.clamped(to: 1...5)
        edit.zoomStartMicros = playheadMicros
        if let frame = edit.followKeyframes.min(by: { abs($0.timeMicros - playheadMicros) < abs($1.timeMicros - playheadMicros) }) {
            edit.followZoomMultiplier = (edit.zoomFactor / max(1, frame.zoomFactor)).clamped(to: 0.35...2.4)
        } else { edit.followZoomMultiplier = 1 }
        afterEditChanged(save: false)
    }

    func addZoomKeyframe() {
        mutate {
            $0.zoomKeyframes.removeAll { abs($0.timeMicros - playheadMicros) < 160_000 }
            $0.zoomKeyframes.append(ValueKeyframe(timeMicros: playheadMicros, value: $0.zoomFactor))
            $0.zoomKeyframes.sort { $0.timeMicros < $1.timeMicros }
            $0.zoomStartMicros = 0
            $0.followKeyframes = []
            $0.followZoomMultiplier = 1
        }
    }

    func smoothZoomKeyframes() {
        mutate { $0.zoomKeyframes = Self.smoothed($0.zoomKeyframes, range: 1...5) }
    }

    func resetZoom() {
        cancelFollowAnalysis()
        mutate {
            $0.zoomFactor = 1
            $0.zoomKeyframes = []
            $0.followKeyframes = []
            $0.focusPoint = NormalizedPoint(x: 0.5, y: 0.5)
            $0.zoomStartMicros = 0
            $0.followZoomMultiplier = 1
            $0.stabilizationKeyframes = []
        }
        detectedBoxes = []
        selectedBoxID = nil
        trackingQuality = nil
    }

    func setSpeed(_ value: Double) {
        beginContinuousEdit()
        edit.playbackSpeed = value.clamped(to: 0.25...4)
        player.rate = isPlaying ? Float(edit.playbackSpeed) : 0
        afterEditChanged(save: false)
    }

    func addSpeedKeyframe() {
        mutate {
            $0.speedKeyframes.removeAll { abs($0.timeMicros - playheadMicros) < 160_000 }
            $0.speedKeyframes.append(ValueKeyframe(timeMicros: playheadMicros, value: $0.playbackSpeed))
            $0.speedKeyframes.sort { $0.timeMicros < $1.timeMicros }
        }
    }

    func smoothSpeedKeyframes() {
        mutate { $0.speedKeyframes = Self.smoothed($0.speedKeyframes, range: 0.25...4) }
    }

    func resetSpeed() {
        mutate {
            $0.playbackSpeed = 1
            $0.speedKeyframes = []
        }
        player.rate = isPlaying ? 1 : 0
    }

    func setFilter(_ preset: FilterPreset) {
        mutate { $0.activeFilter = preset }
    }

    func setFilterIntensity(_ value: Double) {
        beginContinuousEdit()
        edit.filterIntensity = value.clamped(to: 0...2)
        afterEditChanged(save: false)
    }

    func updateColorAdjustments(_ update: (inout ColorAdjustments) -> Void) {
        beginContinuousEdit()
        update(&edit.colorAdjustments)
        edit.colorAdjustments.exposure = edit.colorAdjustments.exposure.clamped(to: -1...1)
        edit.colorAdjustments.contrast = edit.colorAdjustments.contrast.clamped(to: -1...1)
        edit.colorAdjustments.saturation = edit.colorAdjustments.saturation.clamped(to: -1...1)
        edit.colorAdjustments.temperature = edit.colorAdjustments.temperature.clamped(to: -1...1)
        edit.colorAdjustments.tint = edit.colorAdjustments.tint.clamped(to: -1...1)
        edit.colorAdjustments.fade = edit.colorAdjustments.fade.clamped(to: 0...1)
        afterEditChanged(save: false)
    }

    func resetFilter() {
        optimizeJob?.cancel()
        optimizeGeneration = UUID()
        if processingLabel == "Optimieren" { processingLabel = nil; processingProgress = nil }
        mutate {
            $0.activeFilter = .none
            $0.filterIntensity = 1
            $0.colorAdjustments = ColorAdjustments()
            $0.autoOptimizeEnabled = false
        }
    }

    func setAspect(_ value: AspectRatio) {
        mutate { $0.aspectCrop = value }
    }

    func resetFormat() { setAspect(.original) }

    func markTrimIn() {
        let end = trimEndMicros
        let start = min(playheadMicros, max(0, end - min(500_000, durationMicros)))
        mutate { $0.trimInMicros = start }
    }

    func markTrimOut() {
        let end = min(durationMicros, max(playheadMicros, edit.trimInMicros + min(500_000, durationMicros)))
        mutate { $0.trimOutMicros = end }
    }

    func clearTrim() {
        mutate {
            $0.trimInMicros = 0
            $0.trimOutMicros = durationMicros
        }
    }

    func toggleAudio() { mutate { $0.audioMuted.toggle() } }

    func toggleText() {
        mutate {
            $0.textOverlay = $0.textOverlay == nil
                ? TextOverlayState(startMicros: playheadMicros, endMicros: max(playheadMicros + 500_000, min(trimEndMicros, playheadMicros + 5_000_000)))
                : nil
        }
    }

    func toggleSticker() {
        mutate {
            $0.stickerOverlay = $0.stickerOverlay == nil
                ? StickerOverlayState(startMicros: playheadMicros, endMicros: max(playheadMicros + 500_000, min(trimEndMicros, playheadMicros + 5_000_000)))
                : nil
        }
    }

    func setText(_ value: String) { mutate { $0.textOverlay?.text = AndroidTextRules.prefix(value, utf16Limit: 60) } }
    func setTextSize(_ value: Double) {
        beginContinuousEdit(); edit.textOverlay?.size = Double(Int(value)).clamped(to: 18...96); afterEditChanged(save: false)
    }
    func setTextPosition(_ value: OverlayPosition) { mutate { $0.textOverlay?.position = value } }
    func setTextFont(_ value: TextFont) { mutate { $0.textOverlay?.font = value } }
    func setTextStart() {
        mutate { state in
            guard var overlay = state.textOverlay else { return }
            overlay.startMicros = playheadMicros
            overlay.endMicros = max(overlay.endMicros, playheadMicros + 250_000)
            state.textOverlay = overlay
        }
    }
    func setTextEnd() {
        mutate { state in
            guard var overlay = state.textOverlay else { return }
            let oldStart = overlay.startMicros
            overlay.startMicros = min(oldStart, max(0, playheadMicros - 250_000))
            overlay.endMicros = max(playheadMicros, oldStart + 250_000)
            state.textOverlay = overlay
        }
    }
    func setSticker(_ value: String) { mutate { $0.stickerOverlay?.sticker = value } }
    func setStickerSize(_ value: Double) {
        beginContinuousEdit(); edit.stickerOverlay?.size = Double(Int(value)).clamped(to: 32...120); afterEditChanged(save: false)
    }
    func setStickerPosition(_ value: OverlayPosition) { mutate { $0.stickerOverlay?.position = value } }
    func setStickerStart() {
        mutate { state in
            guard var overlay = state.stickerOverlay else { return }
            overlay.startMicros = playheadMicros
            overlay.endMicros = max(overlay.endMicros, playheadMicros + 250_000)
            state.stickerOverlay = overlay
        }
    }
    func setStickerEnd() {
        mutate { state in
            guard var overlay = state.stickerOverlay else { return }
            let oldStart = overlay.startMicros
            overlay.startMicros = min(oldStart, max(0, playheadMicros - 250_000))
            overlay.endMicros = max(playheadMicros, oldStart + 250_000)
            state.stickerOverlay = overlay
        }
    }

    func applyPreset(_ preset: EditorPreset) {
        mutate { state in
            switch preset {
            case .reels:
                state.aspectCrop = .ratio9x16
                state.activeFilter = .vivid
                state.filterIntensity = 0.75
                state.colorAdjustments = ColorAdjustments()
            case .youtube:
                state.aspectCrop = .ratio16x9
                state.activeFilter = .none
                state.filterIntensity = 1
                state.colorAdjustments = ColorAdjustments()
            case .cinematic:
                state.aspectCrop = .ratio21x9
                state.activeFilter = .vintage
                state.filterIntensity = 0.7
                state.colorAdjustments = ColorAdjustments()
                state.playbackSpeed = 0.9
            case .smoothFollow:
                state.stabilizationEnabled = true
                state.activeFilter = .vivid
                state.filterIntensity = 0.55
                state.colorAdjustments = ColorAdjustments()
            case .fastCut:
                state.playbackSpeed = 1.35
                state.speedKeyframes = [.init(timeMicros: max(0, playheadMicros - 600_000), value: 1),
                                        .init(timeMicros: playheadMicros, value: 1.35),
                                        .init(timeMicros: playheadMicros + 900_000, value: 1)]
            }
        }
        if preset == .smoothFollow, edit.stabilizationKeyframes.isEmpty { startStabilization(recordUndo: false) }
    }

    func toggleOriginalPreview() {
        previewOriginal.toggle()
        schedulePreviewUpdate()
    }

    func toggleOptimize() {
        guard let mediaURL, hasVideo else { return }
        if edit.autoOptimizeEnabled {
            resetFilter()
            return
        }
        mutate { $0.autoOptimizeEnabled = true }
        message = nil
        processingLabel = "Optimieren"
        processingProgress = 0.15
        let generation = UUID()
        optimizeGeneration = generation
        optimizeJob?.cancel()
        optimizeJob = analyzer.suggestedFilter(sourceURL: mediaURL, startMicros: edit.trimInMicros, endMicros: trimEndMicros,
            progress: { [weak self] value in
                guard let self, self.optimizeGeneration == generation else { return }; self.processingProgress = value
            }) { [weak self] result in
            guard let self, self.optimizeGeneration == generation else { return }
            self.processingLabel = nil
            self.processingProgress = nil
            switch result {
            case .success(let (preset, intensity)):
                self.edit.activeFilter = preset
                self.edit.filterIntensity = intensity
                self.edit.autoOptimizeEnabled = true
                self.edit.colorAdjustments = ColorAdjustments()
                self.afterEditChanged()
                self.message = "Video automatisch optimiert."
            case .failure(let error):
                self.edit.autoOptimizeEnabled = false
                self.afterEditChanged()
                self.message = "Optimierung fehlgeschlagen: \(error.localizedDescription)"
            }
        }
    }

    func toggleStabilize() {
        guard hasVideo else { return }
        if edit.stabilizationEnabled {
            stabilizeJob?.cancel()
            stabilizeGeneration = UUID()
            if processingLabel == "Stabilisieren" { processingLabel = nil; processingProgress = nil }
            mutate {
                $0.stabilizationEnabled = false
                $0.stabilizationKeyframes = []
            }
            return
        }
        startStabilization()
    }

    private func startStabilization(recordUndo: Bool = true) {
        guard let mediaURL, hasVideo else { return }
        message = nil
        processingLabel = "Stabilisieren"
        processingProgress = 0
        let generation = UUID()
        stabilizeGeneration = generation
        if recordUndo { mutate { $0.stabilizationEnabled = true } }
        else { edit.stabilizationEnabled = true; afterEditChanged() }
        stabilizeJob?.cancel()
        stabilizeJob = analyzer.stabilizationPath(
            sourceURL: mediaURL,
            startMicros: edit.trimInMicros,
            endMicros: trimEndMicros,
            progress: { [weak self] value in
                guard let self, self.stabilizeGeneration == generation else { return }
                self.processingProgress = value
            },
            completion: { [weak self] result in
                guard let self, self.stabilizeGeneration == generation else { return }
                self.processingLabel = nil
                self.processingProgress = nil
                switch result {
                case .success(let path):
                    self.edit.stabilizationEnabled = true
                    self.edit.stabilizationKeyframes = path
                    self.afterEditChanged()
                    self.message = "Stabilisierung berechnet."
                case .failure(let error):
                    self.edit.stabilizationEnabled = false
                    self.edit.stabilizationKeyframes = []
                    self.afterEditChanged()
                    self.message = "Stabilisierung fehlgeschlagen: \(error.localizedDescription)"
                }
            }
        )
    }

    func exportVideo(named name: String) {
        guard let mediaURL, !exporting else { return }
        let snapshot = edit
        let canvas = canvasSize
        let generation = UUID()
        exportGeneration = generation
        let destination = storage.uniqueExportURL(baseName: name, extension: "mp4")
        exporting = true
        processingLabel = "Exportieren"
        processingProgress = 0
        exportTask = Task { [weak self] in
            guard let self else { return }
            do {
                let result = try await exporter.export(
                    sourceURL: mediaURL,
                    edit: snapshot,
                    destinationURL: destination,
                    canvasSize: canvas,
                    progress: { [weak self] value in
                        Task { @MainActor in
                            guard let self, self.exportGeneration == generation else { return }
                            self.processingProgress = value
                        }
                    }
                )
                guard exportGeneration == generation, !Task.isCancelled else { return }
                exporting = false
                processingLabel = nil
                processingProgress = nil
                shareURL = result
                message = "Export abgeschlossen."
            } catch is CancellationError {
                guard exportGeneration == generation else { return }
                exporting = false
                processingLabel = nil
                processingProgress = nil
                message = "Export abgebrochen."
            } catch {
                guard exportGeneration == generation else { return }
                exporting = false
                processingLabel = nil
                processingProgress = nil
                message = error.localizedDescription
            }
        }
    }

    func cancelExport() {
        exportGeneration = UUID()
        exportTask?.cancel()
        exportTask = nil
        exporting = false
        processingLabel = nil
        processingProgress = nil
        message = "Export abgebrochen."
    }

    func exportCurrentFrame(original: Bool = false) {
        guard let mediaURL, hasVideo, !exporting else { return }
        let generation = mediaGeneration
        let exportID = UUID()
        exportGeneration = exportID
        let snapshot = original ? EditState() : edit
        let canvas = canvasSize
        let micros = playheadMicros
        let destination = storage.uniqueExportURL(baseName: original ? "openvideo_original_frame" : "openvideo_frame", extension: "png")
        processingLabel = "Frame exportieren"
        processingProgress = 0.2
        exporting = true
        exportTask = Task {
            do {
                let result = try await exporter.exportFrame(
                    sourceURL: mediaURL,
                    edit: snapshot,
                    sourceMicros: micros,
                    destinationURL: destination,
                    canvasSize: canvas,
                    original: original
                )
                guard mediaGeneration == generation, exportGeneration == exportID else { return }
                exporting = false
                processingLabel = nil
                processingProgress = nil
                shareURL = result
                message = "Frame exportiert."
            } catch {
                guard mediaGeneration == generation, exportGeneration == exportID else { return }
                exporting = false
                processingLabel = nil
                processingProgress = nil
                message = error.localizedDescription
            }
        }
    }

    private func restoreLastSession() {
        guard let raw = UserDefaults.standard.string(forKey: lastProjectKey) else { return }
        guard let id = UUID(uuidString: raw), let stored = try? storage.load(id: id) else {
            UserDefaults.standard.removeObject(forKey: lastProjectKey)
            return
        }
        project = stored
        saveStatus = "Gespeichert"
        edit = stored.edit
        edit.autoOptimizeEnabled = false
        edit.stabilizationEnabled = !edit.stabilizationKeyframes.isEmpty
        let url = storage.mediaFileURL(for: stored)
        mediaURL = url
        configurePlayer(url: url)
    }

    private func configurePlayer(url: URL) {
        configureTask?.cancel()
        let generation = mediaGeneration
        let shouldAutoplay = pendingImportID != nil
        let asset = AVURLAsset(url: url)
        let item = AVPlayerItem(asset: asset)
        player.replaceCurrentItem(with: item)
        player.isMuted = edit.audioMuted
        playerStatusObserver = item.observe(\.status, options: [.new]) { [weak self] item, _ in
            guard item.status == .failed else { return }
            Task { @MainActor in
                guard let self, self.mediaGeneration == generation else { return }
                self.clearCurrentVideo()
                self.message = "Video konnte nicht geladen werden: \(item.error?.localizedDescription ?? "Unbekannter Fehler")"
            }
        }
        configureTask = Task {
            do {
                let duration = try await asset.load(.duration)
                let tracks = try await asset.loadTracks(withMediaType: .video)
                guard let video = tracks.first else { throw VideoExporter.ExportError.noVideoTrack }
                let natural = try await video.load(.naturalSize)
                let transform = try await video.load(.preferredTransform)
                let fps = try await video.load(.nominalFrameRate)
                let oriented = natural.applying(transform)
                guard !Task.isCancelled, mediaGeneration == generation else { return }
                guard duration.seconds.isFinite, duration.seconds > 0 else { throw VideoExporter.ExportError.noVideoTrack }
                durationMicros = max(0, Int64((duration.seconds * 1_000_000).rounded()))
                sourceSize = CGSize(width: abs(oriented.width), height: abs(oriented.height))
                sourceFrameRate = fps.isFinite && fps > 0 ? fps : 30
                frameStepMicros = max(1, Int64(1000 / max(1, sourceFrameRate))) * 1000
                if edit.trimOutMicros <= edit.trimInMicros || edit.trimOutMicros > durationMicros {
                    edit.trimOutMicros = durationMicros
                }
                if pendingImportID == project?.id {
                    pendingImportID = nil
                    saveProject(showMessage: false)
                }
                seek(toMicros: edit.trimInMicros)
                if shouldAutoplay {
                    try? AVAudioSession.sharedInstance().setActive(true)
                    player.playImmediately(atRate: playbackRate(at: edit.trimInMicros))
                }
                schedulePreviewUpdate()
            } catch {
                guard !Task.isCancelled, mediaGeneration == generation else { return }
                clearCurrentVideo()
                message = "Video konnte nicht geladen werden: \(error.localizedDescription)"
            }
        }
    }

    private func installPlayerObservers() {
        periodicObserver = player.addPeriodicTimeObserver(
            forInterval: CMTime(value: 1, timescale: 15),
            queue: .main
        ) { [weak self] time in
            guard let self else { return }
            Task { @MainActor in
                let seconds = self.player.currentTime().seconds
                guard seconds.isFinite else { return }
                self.playheadMicros = max(0, Int64((seconds * 1_000_000).rounded()))
                // timeControlStatus can lag a pause during an item replacement.
                // Never turn a paused player back on from a periodic observation.
                self.isPlaying = self.player.rate > 0 && self.player.timeControlStatus == .playing
                self.player.isMuted = self.edit.audioMuted
                if self.isPlaying {
                    self.player.rate = self.playbackRate(at: self.playheadMicros)
                }
                if self.isPlaying, self.playheadMicros >= self.trimEndMicros {
                    self.player.pause()
                    self.seek(toMicros: self.edit.trimInMicros)
                }
                self.updateTrackedBoxForPlayhead()
            }
        }
    }

    private func updateTrackedBoxForPlayhead() {
        guard !edit.followKeyframes.isEmpty else { return }
        let nearest = edit.followKeyframes.min {
            abs($0.timeMicros - playheadMicros) < abs($1.timeMicros - playheadMicros)
        }
        if let nearest {
            detectedBoxes = [nearest.box]
            selectedBoxID = nearest.box.id
        }
    }

    private func snapshot() -> Snapshot {
        Snapshot(edit: edit, boxes: detectedBoxes, selection: selectedBoxID, quality: trackingQuality)
    }

    private func restore(_ snapshot: Snapshot) {
        cancelFollowAnalysis()
        optimizeJob?.cancel()
        stabilizeJob?.cancel()
        optimizeGeneration = UUID()
        stabilizeGeneration = UUID()
        processingLabel = nil
        processingProgress = nil
        edit = snapshot.edit
        detectedBoxes = snapshot.boxes
        selectedBoxID = snapshot.selection
        trackingQuality = snapshot.quality
    }

    private func cancelFollowAnalysis() {
        followJob?.cancel()
        followGeneration = UUID()
        detecting = false
        if processingLabel == "Folgen berechnen" || processingLabel == "Objekte suchen" {
            processingLabel = nil; processingProgress = nil
        }
    }

    private func mutate(_ operation: (inout EditState) -> Void) {
        guard hasVideo else { return }
        finishContinuousEdit()
        undoStack.append(snapshot())
        if undoStack.count > 80 { undoStack.removeFirst() }
        redoStack.removeAll()
        operation(&edit)
        afterEditChanged()
        updateHistoryFlags()
    }

    private func cancelProjectWork() {
        followJob?.cancel()
        optimizeJob?.cancel()
        stabilizeJob?.cancel()
        if let pendingImportID, let project, pendingImportID == project.id {
            try? FileManager.default.removeItem(at: storage.mediaFileURL(for: project))
        }
        pendingImportID = nil
        mediaGeneration = UUID()
        followGeneration = UUID()
        optimizeJob?.cancel()
        stabilizeJob?.cancel()
        optimizeGeneration = UUID()
        stabilizeGeneration = UUID()
        exportGeneration = UUID()
        configureTask?.cancel()
        autosaveTask?.cancel()
        previewTask?.cancel()
        exportTask?.cancel()
        player.pause()
        isPlaying = false
        detecting = false
        processingLabel = nil
        processingProgress = nil
        exporting = false
        previewOriginal = false
        detectedBoxes = []
        selectedBoxID = nil
        trackingQuality = nil
        continuousEditSnapshot = nil
        shareURL = nil
    }

    private func clearCurrentVideo() {
        cancelProjectWork()
        player.replaceCurrentItem(with: nil)
        playerStatusObserver = nil
        project = nil
        saveStatus = ""
        mediaURL = nil
        durationMicros = 0
        playheadMicros = 0
        edit = EditState()
        undoStack = []
        redoStack = []
        updateHistoryFlags()
        UserDefaults.standard.removeObject(forKey: lastProjectKey)
    }

    private func afterEditChanged(save: Bool = true) {
        player.isMuted = edit.audioMuted
        if isPlaying { player.rate = playbackRate(at: playheadMicros) }
        schedulePreviewUpdate()
        if save { scheduleAutosave() }
    }

    private func scheduleAutosave() {
        autosaveTask?.cancel()
        autosaveTask = Task { [weak self] in
            try? await Task.sleep(for: .milliseconds(900))
            guard !Task.isCancelled else { return }
            self?.saveProject(showMessage: false)
        }
    }

    private func schedulePreviewUpdate() {
        previewTask?.cancel()
        previewTask = Task { [weak self] in
            try? await Task.sleep(for: .milliseconds(100))
            guard !Task.isCancelled, let self,
                  let item = self.player.currentItem else { return }
            if self.previewOriginal {
                item.videoComposition = nil
            } else {
                let composition = await VideoExporter.previewComposition(
                    asset: item.asset,
                    edit: self.edit,
                    sourceSize: self.sourceSize,
                    canvasSize: self.canvasSize,
                    frameRate: self.sourceFrameRate
                )
                guard !Task.isCancelled, self.player.currentItem === item else { return }
                item.videoComposition = composition
            }
            let current = self.player.currentTime()
            await self.player.seek(to: current, toleranceBefore: .zero, toleranceAfter: .zero)
        }
    }

    private func updateHistoryFlags() {
        canUndo = !undoStack.isEmpty
        canRedo = !redoStack.isEmpty
    }

    private func playbackRate(at timeMicros: Int64) -> Float {
        Float(ValueKeyframe.playbackValue(at: timeMicros, in: edit.speedKeyframes,
                                  fallback: edit.playbackSpeed).clamped(to: 0.25...4))
    }

    static func smoothed(_ values: [ValueKeyframe], range: ClosedRange<Double>) -> [ValueKeyframe] {
        let sorted = values.sorted { $0.timeMicros < $1.timeMicros }
        guard sorted.count >= 3 else { return sorted.map { var p = $0; p.value = p.value.clamped(to: range); return p } }
        let clean = sorted.map { $0.value.clamped(to: range) }
        var smoothed = clean.indices.map { index -> Double in
            let lower = max(0, index - 2), upper = min(clean.count - 1, index + 2)
            var sum = 0.0, weights = 0.0
            for neighbor in lower...upper {
                let distance = abs(neighbor - index)
                let weight = distance == 0 ? 4.0 : distance == 1 ? 2.0 : 1.0
                sum += clean[neighbor] * weight; weights += weight
            }
            return (clean[index] + (sum / weights - clean[index]) * 0.72).clamped(to: range)
        }
        let maxStep = (range.upperBound - range.lowerBound) * 0.18
        for index in 1..<smoothed.count {
            let previous = smoothed[index - 1]
            smoothed[index] = previous + (smoothed[index] - previous).clamped(to: -maxStep...maxStep) * 0.62
        }
        for index in stride(from: smoothed.count - 2, through: 0, by: -1) {
            let next = smoothed[index + 1], value = smoothed[index]
            let limited = next + (value - next).clamped(to: -maxStep...maxStep)
            smoothed[index] = value + (limited - value) * 0.42
        }
        return sorted.indices.map { index in
            var point = sorted[index]; point.value = smoothed[index]; return point
        }
    }
}
