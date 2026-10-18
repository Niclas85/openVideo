package com.openvideo.feature.editor

import android.app.Application
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.annotation.OptIn
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.openvideo.core.engine.EditorEngine
import com.openvideo.core.engine.storage.ProjectStorage
import com.openvideo.core.engine.storage.StoredProjectSummary
import com.openvideo.core.engine.tracking.FrameGrabber
import com.openvideo.core.engine.tracking.ObjectDetectorWrapper
import com.openvideo.core.model.AspectCrop
import com.openvideo.core.model.AspectRatio
import com.openvideo.core.model.AudioMute
import com.openvideo.core.model.Clip
import com.openvideo.core.model.ColorAdjustments
import com.openvideo.core.model.ColorFilter
import com.openvideo.core.model.Easing
import com.openvideo.core.model.Effect
import com.openvideo.core.model.FilterPreset
import com.openvideo.core.model.FloatKeyframe
import com.openvideo.core.model.NormalizedPoint
import com.openvideo.core.model.OverlayPosition
import com.openvideo.core.model.PointKeyframe
import com.openvideo.core.model.Project
import com.openvideo.core.model.SpeedRamp
import com.openvideo.core.model.StickerEffect
import com.openvideo.core.model.TextEffect
import com.openvideo.core.model.TextFont
import com.openvideo.core.model.Track
import com.openvideo.core.model.TrackKind
import com.openvideo.core.model.Zoom
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

private const val TAG = "EditorVM"
private const val PREFS = "openvideo"
private const val KEY_LAST_URI = "last_uri"
private const val KEY_LAST_PROJECT_ID = "last_project_id"
private const val AUTOSAVE_DELAY_MS = 900L
private const val TRACKING_INTERVAL_MS = 160L
private const val TRACKING_MIN_PLAYHEAD_STEP_MICROS = 80_000L
private const val TRACKING_MIN_MATCH_SCORE = 0.28f
private const val FOLLOW_SAMPLE_STEP_MICROS = 300_000L
private const val FOLLOW_MAX_SAMPLES = 160
private const val FOLLOW_PREVIEW_INTERVAL_MS = 45L
private const val TEMPLATE_GRID_SIZE = 9
private const val TEMPLATE_MAX_AVERAGE_DIFF = 54f
private const val TEST_VIDEO_ASSET = "people_sample.mp4"
private const val OPTIMIZE_MAX_SAMPLES = 18
private const val STABILIZE_MAX_SAMPLES = 120
private const val STABILIZE_SAMPLE_STEP_MICROS = 450_000L
private const val PROCESS_OPTIMIZE = "Optimieren"
private const val PROCESS_STABILIZE = "Stabilisieren"
private const val PROCESS_FOLLOW = "Folgen"

data class EditorUiState(
    val project: Project? = null,
    val timeline: TimelineState = TimelineState(),
    val selection: Selection? = null,
    val audioMuted: Boolean = false,
    val previewOriginal: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val zoomFactor: Float = 1f,
    val zoomKeyframes: List<ValueKeyframe> = emptyList(),
    val zoomStartMicros: Long = 0L,
    val activeFilter: FilterPreset = FilterPreset.NONE,
    val filterIntensity: Float = 1f,
    val colorAdjustments: ColorAdjustments = ColorAdjustments(),
    val playbackSpeed: Float = 1f,
    val speedKeyframes: List<ValueKeyframe> = emptyList(),
    val aspectCrop: AspectRatio = AspectRatio.ORIGINAL,
    val autoOptimizeEnabled: Boolean = false,
    val stabilizationEnabled: Boolean = false,
    val exporting: Boolean = false,
    val exportError: String? = null,
    val exportProgressPercent: Int? = null,
    val completedExport: CompletedExport? = null,
    val trimInMicros: Long = 0L,
    val trimOutMicros: Long = 0L,
    val textOverlay: TextOverlayState? = null,
    val stickerOverlay: StickerOverlayState? = null,
    val detectedBoxes: List<DetectedBox> = emptyList(),
    val followingBoxIndex: Int? = null,
    val calculatedFollowKeyframes: List<FollowKeyframe> = emptyList(),
    val followZoomMultiplier: Float = 1f,
    val stabilizationKeyframes: List<StabilizationKeyframe> = emptyList(),
    val trackingQuality: TrackingQuality? = null,
    val detecting: Boolean = false,
    val processingProgressPercent: Int? = null,
    val processingLabel: String? = null,
    val savedProjects: List<StoredProjectSummary> = emptyList(),
    val saveStatus: String = "",
    val canRestoreProject: Boolean = false,
    val trashedProjects: List<StoredProjectSummary> = emptyList(),
)

data class CompletedExport(val file: File, val uri: Uri?, val mimeType: String)

enum class EditorPreset(val displayName: String) {
    REELS("Reels 9:16"),
    YOUTUBE("YouTube 16:9"),
    CINEMATIC("Cinematic"),
    SMOOTH_FOLLOW("Smooth Follow"),
    FAST_CUT("Fast Cut"),
}

enum class TrackingQuality(val displayName: String) {
    GOOD("Tracking gut"),
    MEDIUM("Tracking mittel"),
    UNCERTAIN("Tracking unsicher"),
}

private data class EditSnapshot(
    val selection: Selection?,
    val audioMuted: Boolean,
    val zoomFactor: Float,
    val zoomKeyframes: List<ValueKeyframe>,
    val zoomStartMicros: Long,
    val activeFilter: FilterPreset,
    val filterIntensity: Float,
    val colorAdjustments: ColorAdjustments,
    val playbackSpeed: Float,
    val speedKeyframes: List<ValueKeyframe>,
    val aspectCrop: AspectRatio,
    val autoOptimizeEnabled: Boolean,
    val stabilizationEnabled: Boolean,
    val stabilizationKeyframes: List<StabilizationKeyframe>,
    val trimInMicros: Long,
    val trimOutMicros: Long,
    val textOverlay: TextOverlayState?,
    val stickerOverlay: StickerOverlayState?,
    val detectedBoxes: List<DetectedBox>,
    val followingBoxIndex: Int?,
    val calculatedFollowKeyframes: List<FollowKeyframe>,
    val followZoomMultiplier: Float,
    val trackingQuality: TrackingQuality?,
)

data class TimelineState(
    val playheadMicros: Long = 0L,
    val zoomLevel: Float = 1f,
)

data class Selection(
    val focusPoint: NormalizedPoint,
)

data class TextOverlayState(
    val text: String = "openVideo",
    val sizeSp: Int = 42,
    val position: OverlayPosition = OverlayPosition.BOTTOM,
    val font: TextFont = TextFont.BOLD,
    val startMicros: Long = 0L,
    val endMicros: Long = Long.MAX_VALUE,
)

data class StickerOverlayState(
    val sticker: String = "⭐",
    val sizeSp: Int = 72,
    val position: OverlayPosition = OverlayPosition.TOP_RIGHT,
    val startMicros: Long = 0L,
    val endMicros: Long = Long.MAX_VALUE,
)

data class DetectedBox(
    val left: Float, val top: Float, val right: Float, val bottom: Float,
    val label: String,
    val score: Float = 0f,
)

data class FollowKeyframe(
    val playheadMicros: Long,
    val box: DetectedBox,
    val zoomFactor: Float,
)

data class ValueKeyframe(
    val playheadMicros: Long,
    val value: Float,
)

data class StabilizationKeyframe(
    val playheadMicros: Long,
    val focusPoint: NormalizedPoint,
    val zoomFactor: Float,
    val intensity: Float,
)

private data class OptimizationResult(
    val preset: FilterPreset,
    val intensity: Float,
)

private data class FrameStats(
    val brightness: Float,
    val contrast: Float,
    val saturation: Float,
    val warmth: Float,
)

private data class FrameMotion(
    val dx: Float,
    val dy: Float,
) {
    val magnitude: Float
        get() = kotlin.math.sqrt((dx * dx) + (dy * dy))
}

sealed interface ContextAction {
    data object FollowObject : ContextAction
    data object RemoveAudio : ContextAction
    data class ApplyFilter(val preset: FilterPreset) : ContextAction
    data object AddText : ContextAction
    data object AddSticker : ContextAction
    data object ExportFrame : ContextAction
    data object ExportOriginalFrame : ContextAction
    data object ToggleOptimize : ContextAction
    data object ToggleStabilize : ContextAction
}

sealed interface EditorEvent {
    data class ExportFinished(val file: File, val publishedUri: Uri?) : EditorEvent
    data class FrameExportFinished(val file: File, val publishedUri: Uri?) : EditorEvent
    data class ShowToast(val message: String) : EditorEvent
}

@OptIn(UnstableApi::class)
class EditorViewModel(application: Application) : AndroidViewModel(application) {

    private val engine = EditorEngine(application)
    private val storage = ProjectStorage(application)
    private val detector = ObjectDetectorWrapper(application)
    private val prefs = application.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    val players = engine.playback.players
    val player: Player get() = engine.playback.player

    private val _state = MutableStateFlow(EditorUiState())
    val state: StateFlow<EditorUiState> = _state

    private val _events = MutableSharedFlow<EditorEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<EditorEvent> = _events

    private var lastAppliedEffects: List<Effect> = emptyList()
    private var trackingJob: Job? = null
    private var followCalculationJob: Job? = null
    private var followPreviewJob: Job? = null
    private var speedPreviewJob: Job? = null
    private var processingJob: Job? = null
    private var optimizeJob: Job? = null
    private var stabilizeJob: Job? = null
    private var exportJob: Job? = null
    private var autosaveJob: Job? = null
    private var saveJob: Job? = null
    private var validationJob: Job? = null
    private var pendingLoadJob: Job? = null
    private var activeExportFile: File? = null
    private var continuousEditInProgress = false
    private val processingMutex = Mutex()
    private var trackedBox: DetectedBox? = null
    private var trackedLabel: String = ""
    private val undoStack = ArrayDeque<EditSnapshot>()
    private val redoStack = ArrayDeque<EditSnapshot>()

    init {
        engine.playback.addListener(
            object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    Log.w(TAG, "Player failed to load media", error)
                    clearCurrentVideo("Video konnte nicht geladen werden")
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_READY) {
                        updateSourceDurationFromPlayer()
                    }
                }
            },
        )
        Log.d(TAG, "init — detector available: ${detector.isAvailable}")
        restoreLastSession()
    }

    private fun restoreLastSession() {
        pendingLoadJob = viewModelScope.launch {
            refreshSavedProjects()
            val projectId = prefs.getString(KEY_LAST_PROJECT_ID, null)
            val project = withContext(Dispatchers.IO) {
                projectId?.let(storage::loadById)
            }
            if (project != null && runCatching { loadProject(project) }.isSuccess) {
                Log.d(TAG, "Restored project ${project.id}")
                return@launch
            }

            projectId?.let {
                prefs.edit().remove(KEY_LAST_PROJECT_ID).apply()
            }
            prefs.getString(KEY_LAST_URI, null)?.let { lastUriStr ->
                Log.d(TAG, "Restoring last URI: $lastUriStr")
                runCatching { loadUri(Uri.parse(lastUriStr), persist = false) }
                    .onFailure {
                        Log.w(TAG, "Failed to restore URI: $it")
                        prefs.edit().remove(KEY_LAST_URI).apply()
                    }
            }
        }
    }

    fun refreshSavedProjects() {
        viewModelScope.launch {
            try {
                val projects = withContext(Dispatchers.IO) { storage.summaries() }
                val trash = withContext(Dispatchers.IO) { storage.trashSummaries() }
                _state.update { it.copy(savedProjects = projects, trashedProjects = trash) }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _events.tryEmit(EditorEvent.ShowToast("Projektliste konnte nicht geladen werden"))
            }
        }
    }

    fun renameProject(projectId: String, name: String) = manageProject {
        if (_state.value.project?.id == projectId) {
            val clean = name.trim().take(100)
            require(clean.isNotEmpty()) { "Bitte einen Namen eingeben" }
            _state.update { it.copy(project = it.project?.copy(name = clean)) }
            onSaveProject()
        } else withContext(Dispatchers.IO) { storage.rename(projectId, name) }
    }

    fun duplicateProject(projectId: String) = manageProject {
        val current = _state.value.project?.takeIf { it.id == projectId }
        withContext(Dispatchers.IO) {
            current?.let(storage::save)
            storage.duplicate(projectId)
        }
    }

    private var trashedProjectId: String? = null

    fun deleteProject(projectId: String) = manageProject {
        if (_state.value.project?.id == projectId) {
            val current = _state.value.project!!
            autosaveJob?.cancelAndJoin()
            saveJob?.cancelAndJoin()
            withContext(Dispatchers.IO) { storage.save(current) }
            clearCurrentVideo("Projekt in den Papierkorb verschoben; Quellvideo bleibt erhalten")
        }
        withContext(Dispatchers.IO) { storage.moveToTrash(projectId) }
        trashedProjectId = projectId
        _state.update { it.copy(canRestoreProject = true) }
    }

    fun restoreDeletedProject() = manageProject {
        val id = trashedProjectId ?: return@manageProject
        withContext(Dispatchers.IO) { storage.restoreFromTrash(id) }
        trashedProjectId = null
        _state.update { it.copy(canRestoreProject = false) }
    }

    fun restoreProject(projectId: String) = manageProject {
        withContext(Dispatchers.IO) { storage.restoreFromTrash(projectId) }
        if (trashedProjectId == projectId) {
            trashedProjectId = null
            _state.update { it.copy(canRestoreProject = false) }
        }
    }

    private fun manageProject(action: suspend () -> Unit) {
        viewModelScope.launch {
            try { action(); refreshSavedProjects() }
            catch (error: Exception) {
                if (error is CancellationException) throw error
                _events.tryEmit(EditorEvent.ShowToast(error.message ?: "Projektaktion fehlgeschlagen"))
            }
        }
    }

    fun loadSavedProject(projectId: String) {
        pendingLoadJob?.cancel()
        pendingLoadJob = viewModelScope.launch {
            val project = withContext(Dispatchers.IO) { storage.loadById(projectId) }
            if (project == null) {
                refreshSavedProjects()
                _events.tryEmit(EditorEvent.ShowToast("Projekt konnte nicht geladen werden"))
                return@launch
            }
            runCatching { loadProject(project) }
                .onSuccess {
                    _events.tryEmit(EditorEvent.ShowToast("Projekt geladen: ${project.name}"))
                }
                .onFailure {
                    Log.e(TAG, "Project load failed", it)
                    _events.tryEmit(EditorEvent.ShowToast("Projekt konnte nicht geladen werden"))
                }
        }
    }

    fun onVideoSelected(uri: Uri) {
        // A slow session restore or earlier project selection must not replace
        // the video the user has just selected.
        pendingLoadJob?.cancel()
        pendingLoadJob = null
        Log.d(TAG, "onVideoSelected: $uri")
        runCatching {
            getApplication<Application>().contentResolver
                .takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            Log.d(TAG, "Persistable permission taken")
        }.onFailure { Log.d(TAG, "Could not persist permission (ok for picker URIs): $it") }
        prefs.edit().remove(KEY_LAST_PROJECT_ID).apply()
        loadUri(uri, persist = true)
    }

    fun undo() {
        val snapshot = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(_state.value.toSnapshot())
        restoreSnapshot(snapshot)
        _events.tryEmit(EditorEvent.ShowToast("Rueckgaengig"))
    }

    fun redo() {
        val snapshot = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(_state.value.toSnapshot())
        restoreSnapshot(snapshot)
        _events.tryEmit(EditorEvent.ShowToast("Wiederholt"))
    }

    fun toggleOriginalPreview() {
        val enabled = !_state.value.previewOriginal
        _state.update { it.copy(previewOriginal = enabled) }
        applyEffectsToPreview()
        _events.tryEmit(EditorEvent.ShowToast(if (enabled) "Original-Vorschau" else "Bearbeitete Vorschau"))
    }

    fun applyPreset(preset: EditorPreset) {
        if (_state.value.project == null) return
        rememberUndo()
        when (preset) {
            EditorPreset.REELS -> {
                _state.update {
                    it.copy(
                        aspectCrop = AspectRatio.RATIO_9_16,
                        activeFilter = FilterPreset.VIVID,
                        filterIntensity = 0.75f,
                        colorAdjustments = ColorAdjustments(),
                    )
                }
            }
            EditorPreset.YOUTUBE -> {
                _state.update {
                    it.copy(
                        aspectCrop = AspectRatio.RATIO_16_9,
                        activeFilter = FilterPreset.NONE,
                        filterIntensity = 1f,
                        colorAdjustments = ColorAdjustments(),
                    )
                }
            }
            EditorPreset.CINEMATIC -> {
                _state.update {
                    it.copy(
                        aspectCrop = AspectRatio.RATIO_21_9,
                        activeFilter = FilterPreset.VINTAGE,
                        filterIntensity = 0.7f,
                        colorAdjustments = ColorAdjustments(),
                        playbackSpeed = 0.9f,
                    )
                }
                engine.playback.player.setPlaybackSpeed(0.9f)
            }
            EditorPreset.SMOOTH_FOLLOW -> {
                _state.update {
                    it.copy(
                        stabilizationEnabled = true,
                        activeFilter = FilterPreset.VIVID,
                        filterIntensity = 0.55f,
                        colorAdjustments = ColorAdjustments(),
                    )
                }
                if (_state.value.stabilizationKeyframes.isEmpty()) {
                    calculateStabilization()
                }
            }
            EditorPreset.FAST_CUT -> {
                val now = currentPlayheadMicros()
                _state.update {
                    it.copy(
                        playbackSpeed = 1.35f,
                        speedKeyframes = listOf(
                            ValueKeyframe((now - 600_000L).coerceAtLeast(0L), 1f),
                            ValueKeyframe(now, 1.35f),
                            ValueKeyframe(now + 900_000L, 1f),
                        ),
                    )
                }
                engine.playback.player.setPlaybackSpeed(1.35f)
            }
        }
        applyEffectsToPreview()
        _events.tryEmit(EditorEvent.ShowToast("${preset.displayName} angewendet"))
    }

    fun loadTestVideo() {
        pendingLoadJob?.cancel()
        pendingLoadJob = null
        val app = getApplication<Application>()
        val target = File(app.cacheDir, TEST_VIDEO_ASSET)
        runCatching {
            if (!target.exists() || target.length() == 0L) {
                app.assets.open(TEST_VIDEO_ASSET).use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                }
            }
            loadUri(Uri.fromFile(target), persist = false)
            _events.tryEmit(EditorEvent.ShowToast("Testvideo geladen"))
        }.onFailure {
            Log.e(TAG, "Failed to load bundled test video", it)
            _events.tryEmit(EditorEvent.ShowToast("Testvideo konnte nicht geladen werden"))
        }
    }

    private fun loadUri(uri: Uri, persist: Boolean) {
        cancelProjectScopedWork()
        undoStack.clear()
        redoStack.clear()
        continuousEditInProgress = false
        val project = Project(
            name = "Video ${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date())}",
            tracks = listOf(
                Track(
                    kind = TrackKind.VIDEO,
                    clips = listOf(
                        Clip(
                            sourceUri = uri.toString(),
                            sourceInMicros = 0L,
                            sourceOutMicros = 0L,
                            timelineStartMicros = 0L,
                        )
                    ),
                )
            ),
        )

        val exo = engine.playback.player
        exo.setMediaItem(MediaItem.fromUri(uri))
        exo.prepare()
        exo.playWhenReady = true
        exo.volume = 1f
        exo.setPlaybackSpeed(1f)
        lastAppliedEffects = emptyList()
        engine.playback.applyEffects(emptyList())

        if (persist) {
            prefs.edit().putString(KEY_LAST_URI, uri.toString()).apply()
        }

        _state.update {
            it.copy(
                project = project,
                selection = null,
                audioMuted = false,
                previewOriginal = false,
                canUndo = false,
                canRedo = false,
                zoomFactor = 1f,
                zoomKeyframes = emptyList(),
                zoomStartMicros = 0L,
                activeFilter = FilterPreset.NONE,
                filterIntensity = 1f,
                colorAdjustments = ColorAdjustments(),
                playbackSpeed = 1f,
                speedKeyframes = emptyList(),
                aspectCrop = AspectRatio.ORIGINAL,
                autoOptimizeEnabled = false,
                stabilizationEnabled = false,
                trimInMicros = 0L,
                trimOutMicros = 0L,
                textOverlay = null,
                stickerOverlay = null,
                detectedBoxes = emptyList(),
                followingBoxIndex = null,
                calculatedFollowKeyframes = emptyList(),
                followZoomMultiplier = 1f,
                stabilizationKeyframes = emptyList(),
                trackingQuality = null,
                processingProgressPercent = null,
                processingLabel = null,
            )
        }
        applyEffectsToPreview()
        validateLoadedVideo(uri)
        scheduleAutosave()
    }

    private fun loadProject(project: Project) {
        val videoTrack = project.tracks.firstOrNull { it.kind == TrackKind.VIDEO }
            ?: error("Project has no video track")
        val clip = videoTrack.clips
            .firstOrNull()
            ?: error("Project has no video clip")
        val uri = Uri.parse(clip.sourceUri)
        val effects = clip.effects
        val zoomEffects = effects.filterIsInstance<Zoom>()
        val stabilization = zoomEffects.firstOrNull { it.id == "editor-stabilization" }
            ?: zoomEffects.firstOrNull().takeIf { zoomEffects.size > 1 }
        val zoom = zoomEffects.lastOrNull { it !== stabilization }
        val stabilizedFrames = stabilization?.focusKeyframes.orEmpty().map { focus ->
            val factor = stabilization!!.factorKeyframes.floatValueAt(focus.timeMicros, 1.1f)
            StabilizationKeyframe(focus.timeMicros, focus.point, factor, ((factor - 1f) / 0.34f).coerceIn(0f, 1f))
        }
        val speed = effects.filterIsInstance<SpeedRamp>().lastOrNull()
        val filter = effects.filterIsInstance<ColorFilter>().lastOrNull()
        val aspect = effects.filterIsInstance<AspectCrop>().lastOrNull()
        val text = effects.filterIsInstance<TextEffect>().lastOrNull()
        val sticker = effects.filterIsInstance<StickerEffect>().lastOrNull()
        val muted = clip.volume <= 0f ||
            videoTrack.muted ||
            effects.any { it is AudioMute }
        val followFrames = zoom
            ?.takeIf { it.focusKeyframes.isNotEmpty() }
            ?.focusKeyframes
            ?.sortedBy { it.timeMicros }
            ?.map { focus ->
                val factor = zoom.factorKeyframes.floatValueAt(focus.timeMicros, 1f)
                FollowKeyframe(
                    playheadMicros = focus.timeMicros,
                    box = focus.point.toSavedDetectionBox(factor),
                    zoomFactor = factor,
                )
            }
            .orEmpty()
        val regularZoomFrames = if (followFrames.isEmpty()) {
            zoom?.factorKeyframes
                ?.sortedBy { it.timeMicros }
                ?.map { ValueKeyframe(it.timeMicros, it.value) }
                .orEmpty()
        } else {
            emptyList()
        }

        cancelProjectScopedWork()
        undoStack.clear()
        redoStack.clear()
        continuousEditInProgress = false

        val mediaItem = MediaItem.Builder()
            .setUri(uri)
            .setClipStartPositionMs((clip.sourceInMicros / 1_000L).coerceAtLeast(0L))
            .apply {
                if (clip.sourceOutMicros > clip.sourceInMicros) {
                    setClipEndPositionMs(clip.sourceOutMicros / 1_000L)
                }
            }
            .build()
        engine.playback.player.apply {
            setMediaItem(mediaItem)
            prepare()
            playWhenReady = false
            volume = if (muted) 0f else 1f
            setPlaybackSpeed(clip.speed.coerceIn(0.25f, 4f))
        }

        _state.value = EditorUiState(
            project = project,
            selection = zoom?.let { Selection(it.focusPoint) },
            audioMuted = muted,
            zoomFactor = zoom?.factorKeyframes?.lastOrNull()?.value?.coerceIn(1f, 5f) ?: 1f,
            zoomKeyframes = regularZoomFrames,
            zoomStartMicros = zoom?.factorKeyframes?.firstOrNull()?.timeMicros ?: 0L,
            activeFilter = filter?.preset ?: FilterPreset.NONE,
            filterIntensity = filter?.intensity ?: 1f,
            colorAdjustments = filter?.adjustments?.clamped() ?: ColorAdjustments(),
            playbackSpeed = clip.speed.coerceIn(0.25f, 4f),
            speedKeyframes = speed?.factorKeyframes
                ?.sortedBy { it.timeMicros }
                ?.map { ValueKeyframe(it.timeMicros, it.value) }
                .orEmpty(),
            aspectCrop = aspect?.target ?: AspectRatio.ORIGINAL,
            stabilizationEnabled = stabilization != null,
            stabilizationKeyframes = stabilizedFrames,
            trimInMicros = clip.sourceInMicros.coerceAtLeast(0L),
            trimOutMicros = clip.sourceOutMicros.coerceAtLeast(0L),
            textOverlay = text?.let {
                TextOverlayState(
                    text = it.text,
                    sizeSp = it.sizeSp,
                    position = it.position,
                    font = it.font,
                    startMicros = it.startMicros,
                    endMicros = it.endMicros,
                )
            },
            stickerOverlay = sticker?.let {
                StickerOverlayState(
                    sticker = it.sticker,
                    sizeSp = it.sizeSp,
                    position = it.position,
                    startMicros = it.startMicros,
                    endMicros = it.endMicros,
                )
            },
            calculatedFollowKeyframes = followFrames,
            savedProjects = _state.value.savedProjects,
            trashedProjects = _state.value.trashedProjects,
            canRestoreProject = _state.value.canRestoreProject,
            saveStatus = "Gespeichert",
        )
        lastAppliedEffects = effects
        engine.playback.applyEffects(lastAppliedEffects)
        prefs.edit()
            .putString(KEY_LAST_PROJECT_ID, project.id)
            .putString(KEY_LAST_URI, clip.sourceUri)
            .apply()
        validateLoadedVideo(uri)
    }

    private fun updateSourceDurationFromPlayer() {
        val visibleDurationMicros = engine.playback.player.duration
            .takeIf { it > 0L }
            ?.times(1_000L)
            ?: return
        val project = _state.value.project ?: return
        val clip = project.tracks.firstOrNull { it.kind == TrackKind.VIDEO }
            ?.clips
            ?.firstOrNull()
            ?: return
        if (clip.sourceOutMicros > clip.sourceInMicros) return
        val sourceOutMicros = clip.sourceInMicros + visibleDurationMicros
        val updated = project.updateFirstClip { current ->
            current.copy(sourceOutMicros = sourceOutMicros)
        }
        _state.update {
            it.copy(
                project = updated,
                trimOutMicros = sourceOutMicros,
            )
        }
        scheduleAutosave()
    }

    private fun validateLoadedVideo(uri: Uri) {
        validationJob?.cancel()
        val job = viewModelScope.launch {
            try {
                delay(2_500L)
                val currentUri = _state.value.project?.tracks
                    ?.firstOrNull()
                    ?.clips
                    ?.firstOrNull()
                    ?.sourceUri
                val exo = engine.playback.player
                if (
                    currentUri == uri.toString() &&
                    exo.duration <= 0L &&
                    exo.playbackState == Player.STATE_IDLE
                ) {
                    Log.w(TAG, "Loaded media has no usable duration: $uri")
                    clearCurrentVideo("Video ist nicht verfuegbar")
                }
            } finally {
                if (validationJob === coroutineContext[Job]) {
                    validationJob = null
                }
            }
        }
        validationJob = job
    }

    private fun clearCurrentVideo(message: String) {
        pendingLoadJob?.cancel()
        pendingLoadJob = null
        cancelProjectScopedWork()
        runCatching {
            engine.playback.player.stop()
            engine.playback.player.clearMediaItems()
        }
        prefs.edit().remove(KEY_LAST_URI).apply()
        prefs.edit().remove(KEY_LAST_PROJECT_ID).apply()
        undoStack.clear()
        redoStack.clear()
        continuousEditInProgress = false
        lastAppliedEffects = emptyList()
        _state.value = EditorUiState(savedProjects = _state.value.savedProjects)
        _events.tryEmit(EditorEvent.ShowToast(message))
    }

    private fun cancelProjectScopedWork() {
        autosaveJob?.cancel()
        autosaveJob = null
        saveJob?.cancel()
        saveJob = null
        validationJob?.cancel()
        validationJob = null
        exportJob?.cancel()
        stopObjectTracking()
        speedPreviewJob?.cancel()
        speedPreviewJob = null
        processingJob?.cancel()
        processingJob = null
        optimizeJob?.cancel()
        optimizeJob = null
        stabilizeJob?.cancel()
        stabilizeJob = null
    }

    private fun scheduleAutosave() {
        val project = _state.value.project ?: return
        _state.update { it.copy(saveStatus = "Ungespeichert") }
        autosaveJob?.cancel()
        autosaveJob = viewModelScope.launch {
            delay(AUTOSAVE_DELAY_MS)
            runCatching {
                withContext(Dispatchers.IO) { storage.save(project) }
            }.onSuccess {
                if (_state.value.project == project) {
                    prefs.edit().putString(KEY_LAST_PROJECT_ID, project.id).apply()
                    _state.update { it.copy(saveStatus = "Gespeichert") }
                }
            }.onFailure {
                if (it is CancellationException) throw it
                Log.w(TAG, "Autosave failed", it)
                if (_state.value.project == project) {
                    _state.update { it.copy(saveStatus = "Speichern fehlgeschlagen – bitte erneut speichern") }
                }
            }
        }
    }

    private fun rememberUndo() {
        val snapshot = _state.value.toSnapshot()
        if (undoStack.lastOrNull() == snapshot) return
        undoStack.addLast(snapshot)
        while (undoStack.size > 40) {
            undoStack.removeFirst()
        }
        redoStack.clear()
        updateHistoryFlags()
    }

    private fun rememberContinuousUndo() {
        if (continuousEditInProgress) return
        rememberUndo()
        continuousEditInProgress = true
    }

    fun finishContinuousEdit() {
        continuousEditInProgress = false
        scheduleAutosave()
    }

    private fun updateHistoryFlags() {
        _state.update { it.copy(canUndo = undoStack.isNotEmpty(), canRedo = redoStack.isNotEmpty()) }
    }

    private fun restoreSnapshot(snapshot: EditSnapshot) {
        stopObjectTracking()
        speedPreviewJob?.cancel()
        _state.update {
            it.copy(
                selection = snapshot.selection,
                audioMuted = snapshot.audioMuted,
                previewOriginal = false,
                zoomFactor = snapshot.zoomFactor,
                zoomKeyframes = snapshot.zoomKeyframes,
                zoomStartMicros = snapshot.zoomStartMicros,
                activeFilter = snapshot.activeFilter,
                filterIntensity = snapshot.filterIntensity,
                colorAdjustments = snapshot.colorAdjustments,
                playbackSpeed = snapshot.playbackSpeed,
                speedKeyframes = snapshot.speedKeyframes,
                aspectCrop = snapshot.aspectCrop,
                autoOptimizeEnabled = snapshot.autoOptimizeEnabled,
                stabilizationEnabled = snapshot.stabilizationEnabled,
                stabilizationKeyframes = snapshot.stabilizationKeyframes,
                trimInMicros = snapshot.trimInMicros,
                trimOutMicros = snapshot.trimOutMicros,
                textOverlay = snapshot.textOverlay,
                stickerOverlay = snapshot.stickerOverlay,
                detectedBoxes = snapshot.detectedBoxes,
                followingBoxIndex = snapshot.followingBoxIndex,
                calculatedFollowKeyframes = snapshot.calculatedFollowKeyframes,
                followZoomMultiplier = snapshot.followZoomMultiplier,
                trackingQuality = snapshot.trackingQuality,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
            )
        }
        engine.playback.player.volume = if (snapshot.audioMuted) 0f else 1f
        engine.playback.player.setPlaybackSpeed(snapshot.playbackSpeed)
        applyTrimToPlayer(snapshot.trimInMicros, snapshot.trimOutMicros)
        applyEffectsToPreview()
        updateHistoryFlags()
    }

    fun onPreviewTap(point: NormalizedPoint) {
        if (_state.value.project == null) return
        stopObjectTracking()
        _state.update {
            it.copy(
                selection = Selection(point),
                followingBoxIndex = null,
                calculatedFollowKeyframes = emptyList(),
                followZoomMultiplier = 1f,
                zoomStartMicros = currentPlayheadMicros(),
            )
        }
        if (_state.value.zoomFactor > 1.001f) {
            applyEffectsToPreview()
        }
    }

    fun onContextAction(action: ContextAction) {
        when (action) {
            ContextAction.RemoveAudio -> {
                rememberUndo()
                val newMuted = !_state.value.audioMuted
                engine.playback.player.volume = if (newMuted) 0f else 1f
                _state.update { it.copy(audioMuted = newMuted, selection = null) }
                applyEffectsToPreview()
            }
            is ContextAction.ApplyFilter -> {
                rememberUndo()
                _state.update { it.copy(activeFilter = action.preset, selection = null) }
                applyEffectsToPreview()
            }
            ContextAction.AddText -> {
                rememberUndo()
                _state.update {
                    it.copy(
                        textOverlay = if (it.textOverlay == null) {
                            val range = defaultOverlayRange()
                            TextOverlayState(startMicros = range.first, endMicros = range.second)
                        } else {
                            null
                        },
                        selection = null,
                    )
                }
                applyEffectsToPreview()
            }
            ContextAction.AddSticker -> {
                rememberUndo()
                _state.update {
                    it.copy(
                        stickerOverlay = if (it.stickerOverlay == null) {
                            val range = defaultOverlayRange()
                            StickerOverlayState(startMicros = range.first, endMicros = range.second)
                        } else {
                            null
                        },
                        selection = null,
                    )
                }
                applyEffectsToPreview()
            }
            ContextAction.FollowObject -> onFollowObject()
            ContextAction.ExportFrame -> onExportFrame()
            ContextAction.ExportOriginalFrame -> onExportFrame(original = true)
            ContextAction.ToggleOptimize -> toggleOptimize()
            ContextAction.ToggleStabilize -> toggleStabilize()
        }
    }

    fun setZoomFactor(value: Float) {
        rememberContinuousUndo()
        val v = value.coerceIn(1f, 5f)
        val currentState = _state.value
        val currentFollowFrame = currentState.calculatedFollowKeyframes.followFrameAt(currentPlayheadMicros())
        if (currentFollowFrame != null) {
            val baseZoom = currentFollowFrame.zoomFactor.coerceIn(1f, 5f)
            _state.update {
                it.copy(
                    zoomFactor = v,
                    followZoomMultiplier = (v / baseZoom).coerceIn(0.35f, 2.4f),
                    zoomStartMicros = currentPlayheadMicros(),
                )
            }
            applyEffectsToPreview()
            return
        }
        _state.update {
            it.copy(
                zoomFactor = v,
                zoomStartMicros = currentPlayheadMicros(),
                calculatedFollowKeyframes = emptyList(),
                followZoomMultiplier = 1f,
            )
        }
        applyEffectsToPreview()
    }

    fun addZoomKeyframe() {
        rememberUndo()
        val value = _state.value.zoomFactor.coerceIn(1f, 5f)
        val time = currentPlayheadMicros()
        _state.update {
            it.copy(
                zoomKeyframes = it.zoomKeyframes
                    .upsertValueKeyframe(ValueKeyframe(time, value), minDistanceMicros = 160_000L),
                zoomStartMicros = 0L,
                calculatedFollowKeyframes = emptyList(),
                followZoomMultiplier = 1f,
            )
        }
        applyEffectsToPreview()
        _events.tryEmit(EditorEvent.ShowToast("Zoom-Punkt gesetzt"))
    }

    fun smoothZoomKeyframes() {
        rememberUndo()
        _state.update { it.copy(zoomKeyframes = it.zoomKeyframes.smoothedValueKeyframes(1f, 5f)) }
        applyEffectsToPreview()
        _events.tryEmit(EditorEvent.ShowToast("Zoom-Kurve geglaettet"))
    }

    fun setAspectCrop(target: AspectRatio) {
        rememberUndo()
        _state.update { it.copy(aspectCrop = target) }
        applyEffectsToPreview()
    }

    fun setFilterIntensity(value: Float) {
        rememberContinuousUndo()
        val v = value.coerceIn(0f, 2f)
        _state.update { it.copy(filterIntensity = v) }
        applyEffectsToPreview()
    }

    fun setColorAdjustments(value: ColorAdjustments) {
        rememberContinuousUndo()
        _state.update { it.copy(colorAdjustments = value.clamped()) }
        applyEffectsToPreview()
    }

    fun setSpeed(value: Float) {
        rememberContinuousUndo()
        speedPreviewJob?.cancel()
        speedPreviewJob = null
        val v = value.coerceIn(0.25f, 4f)
        engine.playback.player.setPlaybackSpeed(v)
        _state.update { state ->
            state.copy(
                playbackSpeed = v,
                project = state.project?.updateFirstClip { clip -> clip.copy(speed = v) },
            )
        }
        scheduleAutosave()
    }

    fun addSpeedKeyframe() {
        rememberUndo()
        val value = _state.value.playbackSpeed.coerceIn(0.25f, 4f)
        val time = currentPlayheadMicros()
        _state.update {
            it.copy(
                speedKeyframes = it.speedKeyframes
                    .upsertValueKeyframe(ValueKeyframe(time, value), minDistanceMicros = 160_000L),
            )
        }
        applyEffectsToPreview()
        startSpeedKeyframePlayback()
        _events.tryEmit(EditorEvent.ShowToast("Tempo-Punkt gesetzt"))
    }

    fun smoothSpeedKeyframes() {
        rememberUndo()
        _state.update { it.copy(speedKeyframes = it.speedKeyframes.smoothedValueKeyframes(0.25f, 4f)) }
        applyEffectsToPreview()
        startSpeedKeyframePlayback()
        _events.tryEmit(EditorEvent.ShowToast("Tempo-Kurve geglaettet"))
    }

    fun resetZoom() {
        rememberUndo()
        stopObjectTracking()
        _state.update {
            it.copy(
                zoomFactor = 1f,
                zoomKeyframes = emptyList(),
                zoomStartMicros = 0L,
                selection = null,
                detectedBoxes = emptyList(),
                followingBoxIndex = null,
                calculatedFollowKeyframes = emptyList(),
                followZoomMultiplier = 1f,
                stabilizationKeyframes = emptyList(),
            )
        }
        applyEffectsToPreview()
        _events.tryEmit(EditorEvent.ShowToast("Zoom zurueckgesetzt"))
    }

    fun resetSpeed() {
        rememberUndo()
        speedPreviewJob?.cancel()
        engine.playback.player.setPlaybackSpeed(1f)
        _state.update { it.copy(playbackSpeed = 1f, speedKeyframes = emptyList()) }
        applyEffectsToPreview()
        _events.tryEmit(EditorEvent.ShowToast("Tempo zurueckgesetzt"))
    }

    fun resetFilter() {
        rememberUndo()
        optimizeJob?.cancel()
        _state.update {
            it.copy(
                activeFilter = FilterPreset.NONE,
                filterIntensity = 1f,
                colorAdjustments = ColorAdjustments(),
                autoOptimizeEnabled = false,
                processingProgressPercent = if (it.processingLabel == PROCESS_OPTIMIZE) null else it.processingProgressPercent,
                processingLabel = if (it.processingLabel == PROCESS_OPTIMIZE) null else it.processingLabel,
            )
        }
        applyEffectsToPreview()
        _events.tryEmit(EditorEvent.ShowToast("Filter zurueckgesetzt"))
    }

    fun resetFormat() {
        rememberUndo()
        _state.update { it.copy(aspectCrop = AspectRatio.ORIGINAL) }
        applyEffectsToPreview()
        _events.tryEmit(EditorEvent.ShowToast("Format zurueckgesetzt"))
    }

    private fun toggleOptimize() {
        if (_state.value.autoOptimizeEnabled) {
            optimizeJob?.cancel()
            _state.update {
                it.copy(
                    autoOptimizeEnabled = false,
                    activeFilter = FilterPreset.NONE,
                    filterIntensity = 1f,
                    colorAdjustments = ColorAdjustments(),
                    processingProgressPercent = if (it.processingLabel == PROCESS_OPTIMIZE) null else it.processingProgressPercent,
                    processingLabel = if (it.processingLabel == PROCESS_OPTIMIZE) null else it.processingLabel,
                )
            }
            applyEffectsToPreview()
            _events.tryEmit(EditorEvent.ShowToast("Optimieren aus"))
            return
        }
        rememberUndo()
        calculateOptimization()
    }

    private fun toggleStabilize() {
        if (_state.value.stabilizationEnabled) {
            rememberUndo()
            stabilizeJob?.cancel()
            _state.update {
                it.copy(
                    stabilizationEnabled = false,
                    stabilizationKeyframes = emptyList(),
                    processingProgressPercent = if (it.processingLabel == PROCESS_STABILIZE) null else it.processingProgressPercent,
                    processingLabel = if (it.processingLabel == PROCESS_STABILIZE) null else it.processingLabel,
                )
            }
            applyEffectsToPreview()
            _events.tryEmit(EditorEvent.ShowToast("Stabilisieren aus"))
            return
        }
        rememberUndo()
        calculateStabilization()
    }

    private fun calculateOptimization() {
        val uri = sourceUri() ?: return
        optimizeJob?.cancel()
        val app = getApplication<Application>()
        val job = viewModelScope.launch {
            processingMutex.withLock {
            try {
                val sampleTimes = analysisSampleTimes(
                    startMicros = _state.value.trimInMicros,
                    endMicros = _state.value.trimOutMicros.takeIf { it > _state.value.trimInMicros }
                        ?: currentDurationMicros(),
                    maxSamples = OPTIMIZE_MAX_SAMPLES,
                )
                _state.update {
                    it.copy(
                        autoOptimizeEnabled = true,
                        processingProgressPercent = 0,
                        processingLabel = PROCESS_OPTIMIZE,
                    )
                }
                _events.tryEmit(EditorEvent.ShowToast("Optimiere Video..."))
                val result = withContext(Dispatchers.IO) {
                    analyzeOptimization(app, uri, sampleTimes) { percent ->
                        _state.update { current ->
                            current.copy(processingProgressPercent = percent.coerceIn(0, 100))
                        }
                    }
                }
                if (!isActive) return@launch
                _state.update {
                    it.copy(
                        autoOptimizeEnabled = true,
                        activeFilter = result.preset,
                        filterIntensity = result.intensity,
                        colorAdjustments = ColorAdjustments(),
                        processingProgressPercent = null,
                        processingLabel = null,
                    )
                }
                applyEffectsToPreview()
                _events.tryEmit(EditorEvent.ShowToast("Optimieren fertig"))
            } catch (t: Throwable) {
                if (!isActive) return@launch
                Log.e(TAG, "Optimization failed", t)
                _state.update {
                    it.copy(
                        autoOptimizeEnabled = false,
                        processingProgressPercent = null,
                        processingLabel = null,
                    )
                }
                _events.tryEmit(EditorEvent.ShowToast("Optimieren fehlgeschlagen"))
            } finally {
                if (optimizeJob === coroutineContext[Job]) {
                    optimizeJob = null
                }
            }
            }
        }
        optimizeJob = job
        processingJob = job
    }

    private fun calculateStabilization() {
        val uri = sourceUri() ?: return
        stabilizeJob?.cancel()
        val app = getApplication<Application>()
        val job = viewModelScope.launch {
            processingMutex.withLock {
            try {
                val sampleTimes = stabilizationSampleTimes(
                    startMicros = _state.value.trimInMicros,
                    endMicros = _state.value.trimOutMicros.takeIf { it > _state.value.trimInMicros }
                        ?: currentDurationMicros(),
                )
                _state.update {
                    it.copy(
                        stabilizationEnabled = true,
                        stabilizationKeyframes = emptyList(),
                        processingProgressPercent = 0,
                        processingLabel = PROCESS_STABILIZE,
                    )
                }
                _events.tryEmit(EditorEvent.ShowToast("Stabilisiere Video..."))
                val keyframes = withContext(Dispatchers.IO) {
                    buildStabilizationKeyframes(app, uri, sampleTimes, _state.value.trimInMicros) { percent ->
                        _state.update { current ->
                            current.copy(processingProgressPercent = percent.coerceIn(0, 100))
                        }
                    }
                }
                if (!isActive) return@launch
                _state.update {
                    it.copy(
                        stabilizationEnabled = true,
                        stabilizationKeyframes = keyframes,
                        processingProgressPercent = null,
                        processingLabel = null,
                    )
                }
                applyEffectsToPreview()
                _events.tryEmit(
                    EditorEvent.ShowToast(
                        if (keyframes.size > 1) "Stabilisieren fertig (${keyframes.size} Punkte)" else "Stabilisieren aktiv",
                    ),
                )
            } catch (t: Throwable) {
                if (!isActive) return@launch
                Log.e(TAG, "Stabilization failed", t)
                _state.update {
                    it.copy(
                        stabilizationEnabled = false,
                        stabilizationKeyframes = emptyList(),
                        processingProgressPercent = null,
                        processingLabel = null,
                    )
                }
                _events.tryEmit(EditorEvent.ShowToast("Stabilisieren fehlgeschlagen"))
            } finally {
                if (stabilizeJob === coroutineContext[Job]) {
                    stabilizeJob = null
                }
            }
            }
        }
        stabilizeJob = job
        processingJob = job
    }

    fun markTrimIn() {
        val durationMicros = currentDurationMicros()
        val positionMicros = currentSourceMicros().coerceIn(0L, durationMicros)
        val currentOut = _state.value.trimOutMicros.takeIf { it > 0L } ?: durationMicros
        val trimIn = positionMicros.coerceAtMost((currentOut - 500_000L).coerceAtLeast(0L))
        updateTrim(trimIn, currentOut.takeIf { it < durationMicros } ?: 0L)
        _events.tryEmit(EditorEvent.ShowToast("Start gesetzt: ${formatMicros(trimIn)}"))
    }

    fun markTrimOut() {
        val durationMicros = currentDurationMicros()
        val positionMicros = currentSourceMicros().coerceIn(0L, durationMicros)
        val trimIn = _state.value.trimInMicros
        val trimOut = positionMicros.coerceAtLeast(trimIn + 500_000L).coerceAtMost(durationMicros)
        updateTrim(trimIn, trimOut)
        _events.tryEmit(EditorEvent.ShowToast("Ende gesetzt: ${formatMicros(trimOut)}"))
    }

    fun clearTrim() {
        updateTrim(0L, 0L)
        _events.tryEmit(EditorEvent.ShowToast("Schnitt zurueckgesetzt"))
    }

    fun clearTextOverlay() {
        rememberUndo()
        _state.update { it.copy(textOverlay = null) }
        applyEffectsToPreview()
    }

    fun setTextOverlayText(value: String) {
        rememberUndo()
        val clean = value.take(60)
        _state.update {
            it.copy(textOverlay = (it.textOverlay ?: TextOverlayState()).copy(text = clean))
        }
        applyEffectsToPreview()
    }

    fun setTextOverlaySize(value: Float) {
        rememberContinuousUndo()
        val size = value.toInt().coerceIn(18, 96)
        _state.update {
            it.copy(textOverlay = (it.textOverlay ?: TextOverlayState()).copy(sizeSp = size))
        }
        applyEffectsToPreview()
    }

    fun setTextOverlayPosition(position: OverlayPosition) {
        rememberUndo()
        _state.update {
            it.copy(textOverlay = (it.textOverlay ?: TextOverlayState()).copy(position = position))
        }
        applyEffectsToPreview()
    }

    fun setTextOverlayFont(font: TextFont) {
        rememberUndo()
        _state.update {
            it.copy(textOverlay = (it.textOverlay ?: TextOverlayState()).copy(font = font))
        }
        applyEffectsToPreview()
    }

    fun setTextOverlayStartToPlayhead() {
        rememberUndo()
        val start = currentPlayheadMicros()
        _state.update {
            val current = it.textOverlay ?: TextOverlayState()
            it.copy(
                textOverlay = current.copy(
                    startMicros = start,
                    endMicros = current.endMicros.coerceAtLeast(start + 250_000L),
                ),
            )
        }
        applyEffectsToPreview()
        _events.tryEmit(EditorEvent.ShowToast("Text-Start gesetzt"))
    }

    fun setTextOverlayEndToPlayhead() {
        rememberUndo()
        val end = currentPlayheadMicros()
        _state.update {
            val current = it.textOverlay ?: TextOverlayState()
            it.copy(
                textOverlay = current.copy(
                    startMicros = current.startMicros.coerceAtMost((end - 250_000L).coerceAtLeast(0L)),
                    endMicros = end.coerceAtLeast(current.startMicros + 250_000L),
                ),
            )
        }
        applyEffectsToPreview()
        _events.tryEmit(EditorEvent.ShowToast("Text-Ende gesetzt"))
    }

    fun setSticker(value: String) {
        rememberUndo()
        _state.update {
            it.copy(stickerOverlay = (it.stickerOverlay ?: StickerOverlayState()).copy(sticker = value))
        }
        applyEffectsToPreview()
    }

    fun setStickerSize(value: Float) {
        rememberContinuousUndo()
        val size = value.toInt().coerceIn(32, 120)
        _state.update {
            it.copy(stickerOverlay = (it.stickerOverlay ?: StickerOverlayState()).copy(sizeSp = size))
        }
        applyEffectsToPreview()
    }

    fun setStickerPosition(position: OverlayPosition) {
        rememberUndo()
        _state.update {
            it.copy(stickerOverlay = (it.stickerOverlay ?: StickerOverlayState()).copy(position = position))
        }
        applyEffectsToPreview()
    }

    fun setStickerStartToPlayhead() {
        rememberUndo()
        val start = currentPlayheadMicros()
        _state.update {
            val current = it.stickerOverlay ?: StickerOverlayState()
            it.copy(
                stickerOverlay = current.copy(
                    startMicros = start,
                    endMicros = current.endMicros.coerceAtLeast(start + 250_000L),
                ),
            )
        }
        applyEffectsToPreview()
        _events.tryEmit(EditorEvent.ShowToast("Sticker-Start gesetzt"))
    }

    fun setStickerEndToPlayhead() {
        rememberUndo()
        val end = currentPlayheadMicros()
        _state.update {
            val current = it.stickerOverlay ?: StickerOverlayState()
            it.copy(
                stickerOverlay = current.copy(
                    startMicros = current.startMicros.coerceAtMost((end - 250_000L).coerceAtLeast(0L)),
                    endMicros = end.coerceAtLeast(current.startMicros + 250_000L),
                ),
            )
        }
        applyEffectsToPreview()
        _events.tryEmit(EditorEvent.ShowToast("Sticker-Ende gesetzt"))
    }

    private fun onFollowObject() {
        val sourceUri = sourceUri() ?: return

        if (_state.value.detectedBoxes.isNotEmpty()) {
            Log.d(TAG, "Follow OFF — clearing detections")
            stopObjectTracking()
            _state.update {
                it.copy(
                    followingBoxIndex = null,
                    detectedBoxes = emptyList(),
                    selection = null,
                    calculatedFollowKeyframes = emptyList(),
                    followZoomMultiplier = 1f,
                )
            }
            applyEffectsToPreview()
            return
        }

        if (!detector.isAvailable) {
            Log.w(TAG, "Detector not available")
            _events.tryEmit(EditorEvent.ShowToast("Detector-Modell nicht geladen"))
            _state.update { it.copy(selection = null) }
            return
        }

        viewModelScope.launch {
            _state.update {
                it.copy(
                    detecting = true,
                    processingProgressPercent = 0,
                    processingLabel = "Folgen",
                    selection = null,
                )
            }
            _events.tryEmit(EditorEvent.ShowToast("Erkenne Objekte im aktuellen Frame…"))
            val currentMicros = currentSourceMicros()
            val app = getApplication<Application>()
            val boxes = try {
                withContext(Dispatchers.IO) {
                    val bmp = FrameGrabber.grab(app, sourceUri, currentMicros)
                    if (bmp == null) {
                        Log.w(TAG, "Frame grab returned null")
                        return@withContext emptyList()
                    }
                    try {
                        Log.d(TAG, "Grabbed frame ${bmp.width}x${bmp.height} at ${currentMicros}us")
                        val detected = detector.detect(bmp)
                        Log.d(
                            TAG,
                            "Detected ${detected.size} objects: " +
                                detected.map { "${it.label}=${it.score}" },
                        )
                        detected.map { d ->
                            DetectedBox(d.left, d.top, d.right, d.bottom, d.label, d.score)
                        }
                    } finally {
                        bmp.recycle()
                    }
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                Log.e(TAG, "Object detection failed", t)
                _events.tryEmit(EditorEvent.ShowToast("Objekterkennung fehlgeschlagen"))
                emptyList()
            }.rankForSelection(_state.value.selection?.focusPoint)
            _state.update {
                it.copy(
                    detecting = false,
                    processingProgressPercent = null,
                    processingLabel = null,
                    detectedBoxes = boxes,
                    followingBoxIndex = null,
                )
            }
            if (boxes.isEmpty()) {
                _events.tryEmit(EditorEvent.ShowToast("Kein Objekt erkannt — versuche eine andere Position"))
            } else {
                val labels = boxes.take(3).joinToString(", ") { it.label.ifBlank { "Objekt" } }
                _events.tryEmit(EditorEvent.ShowToast("${boxes.size} erkannt ($labels) — tippe das gewünschte an"))
            }
        }
    }

    fun onDetectionTap(index: Int) {
        val boxes = _state.value.detectedBoxes
        if (index < 0 || index >= boxes.size) return
        val box = boxes[index]
        Log.d(TAG, "Detection tap: index=$index label=${box.label}")
        rememberUndo()
        _state.update {
            it.copy(
                followingBoxIndex = index,
                selection = Selection(box.centerPoint()),
                zoomFactor = box.recommendedFollowZoomFactor(),
                zoomStartMicros = 0L,
                calculatedFollowKeyframes = emptyList(),
                followZoomMultiplier = 1f,
            )
        }
        _events.tryEmit(EditorEvent.ShowToast("Berechne Folgen: ${box.label.ifBlank { "Objekt" }}"))
        applyEffectsToPreview()
        calculateObjectFollowPath(box)
    }

    fun togglePlayPause() {
        val p = engine.playback.player
        if (p.isPlaying) {
            p.pause()
            speedPreviewJob?.cancel()
            speedPreviewJob = null
        } else {
            p.play()
            startSpeedKeyframePlayback()
        }
    }

    fun onExport(fileName: String? = null) {
        if (exportJob?.isActive == true) return
        applyEffectsToPreview()
        val project = _state.value.project ?: return
        val safeName = fileName.toSafeExportFileName()
        val app = getApplication<Application>()
        val output = File(File(app.cacheDir, "exports").apply { mkdirs() },
            "${System.currentTimeMillis()}_$safeName")
        activeExportFile = output
        exportJob = viewModelScope.launch {
            _state.update { it.copy(exporting = true, exportError = null, exportProgressPercent = null, completedExport = null) }
            try {
                check(app.cacheDir.usableSpace >= 100L * 1024L * 1024L) {
                    "Zu wenig freier Speicher. Bitte mindestens 100 MB freigeben."
                }
                if (output.exists()) {
                    output.delete()
                }
                engine.exporter.export(
                    project = project,
                    outputPath = output.absolutePath,
                    removeAudio = _state.value.audioMuted,
                    onProgress = { progress -> _state.update { it.copy(exportProgressPercent = progress) } },
                )
                val publishedUri = publishMedia(
                    source = output,
                    displayName = safeName,
                    mimeType = "video/mp4",
                    collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    relativePath = "Movies/openVideo",
                )
                _events.tryEmit(EditorEvent.ExportFinished(output, publishedUri))
                _state.update { it.copy(completedExport = CompletedExport(output, publishedUri, "video/mp4")) }
                if (publishedUri != null) output.delete()
                _events.tryEmit(
                    EditorEvent.ShowToast(
                        if (publishedUri != null) {
                            "Export unter Movies/openVideo gespeichert"
                        } else {
                            "Export fertig – jetzt teilen oder speichern"
                        },
                    ),
                )
            } catch (_: CancellationException) {
                output.delete()
                _events.tryEmit(EditorEvent.ShowToast("Export abgebrochen"))
            } catch (t: Throwable) {
                Log.e(TAG, "Export failed", t)
                output.delete()
                _state.update { it.copy(exportError = t.message) }
                _events.tryEmit(EditorEvent.ShowToast("Export fehlgeschlagen: ${t.message}"))
            } finally {
                if (activeExportFile == output) {
                    activeExportFile = null
                    exportJob = null
                    _state.update { it.copy(exporting = false, exportProgressPercent = null) }
                }
            }
        }
    }

    fun cancelExport() {
        exportJob?.cancel()
    }

    fun dismissCompletedExport() { _state.update { it.copy(completedExport = null) } }

    private fun onExportFrame(original: Boolean = false) {
        if (exportJob?.isActive == true) return
        applyEffectsToPreview()
        val project = _state.value.project ?: return
        val sourceUri = sourceUri() ?: return
        val app = getApplication<Application>()
        val frameMicros = currentSourceMicros()
        val playheadMicros = currentPlayheadMicros()
        val frameName = "frame_${System.currentTimeMillis()}.png"
        val output = File(
            File(app.cacheDir, "frames").apply { mkdirs() },
            frameName,
        )
        activeExportFile = output
        exportJob = viewModelScope.launch {
            _state.update { it.copy(exporting = true, exportError = null, completedExport = null) }
            try {
                val success = if (!original) {
                    engine.exporter.exportFrame(project, playheadMicros, output)
                    true
                } else withContext(Dispatchers.IO) {
                    val bitmap = FrameGrabber.grab(app, sourceUri, frameMicros) ?: return@withContext false
                    try {
                        output.outputStream().use { stream ->
                            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
                        }
                    } finally {
                        bitmap.recycle()
                    }
                }
                if (success) {
                    val publishedUri = publishMedia(
                        source = output,
                        displayName = frameName,
                        mimeType = "image/png",
                        collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        relativePath = "Pictures/openVideo",
                    )
                    _events.tryEmit(EditorEvent.FrameExportFinished(output, publishedUri))
                    _state.update { it.copy(completedExport = CompletedExport(output, publishedUri, "image/png")) }
                    if (publishedUri != null) output.delete()
                    _events.tryEmit(
                        EditorEvent.ShowToast(
                            if (publishedUri != null) {
                                "Frame unter Pictures/openVideo gespeichert"
                            } else {
                                "Frame exportiert"
                            },
                        ),
                    )
                } else {
                    _events.tryEmit(EditorEvent.ShowToast("Frame konnte nicht gelesen werden"))
                }
            } catch (t: Throwable) {
                output.delete()
                if (t is CancellationException) {
                    _events.tryEmit(EditorEvent.ShowToast("Frame-Export abgebrochen"))
                    throw t
                }
                Log.e(TAG, "Frame export failed", t)
                _events.tryEmit(EditorEvent.ShowToast("Frame-Export fehlgeschlagen: ${t.message}"))
            } finally {
                if (activeExportFile == output) {
                    activeExportFile = null
                    exportJob = null
                    _state.update { it.copy(exporting = false, exportProgressPercent = null) }
                }
            }
        }
    }

    fun onSaveProject() {
        applyEffectsToPreview()
        val project = _state.value.project ?: return
        autosaveJob?.cancel()
        saveJob?.cancel()
        val job = viewModelScope.launch {
            _state.update { it.copy(saveStatus = "Speichern …") }
            try {
                val saved = withContext(Dispatchers.IO) { storage.save(project) }
                prefs.edit().putString(KEY_LAST_PROJECT_ID, project.id).apply()
                if (_state.value.project == project) _state.update { it.copy(saveStatus = "Gespeichert") }
                refreshSavedProjects()
                _events.tryEmit(EditorEvent.ShowToast("Projekt gespeichert: ${saved.name}"))
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                Log.e(TAG, "Project save failed", t)
                _state.update { it.copy(saveStatus = "Speichern fehlgeschlagen – bitte erneut speichern") }
                _events.tryEmit(EditorEvent.ShowToast("Projekt konnte nicht gespeichert werden"))
            } finally {
                if (saveJob === coroutineContext[Job]) {
                    saveJob = null
                }
            }
        }
        saveJob = job
    }

    private suspend fun publishMedia(
        source: File,
        displayName: String,
        mimeType: String,
        collection: Uri,
        relativePath: String,
    ): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return withContext(Dispatchers.IO) {
            val resolver = getApplication<Application>().contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(collection, values) ?: return@withContext null
            try {
                val copied = resolver.openOutputStream(uri)?.use { output ->
                    source.inputStream().use { input -> input.copyTo(output) }
                    true
                } ?: false
                if (!copied) {
                    resolver.delete(uri, null, null)
                    return@withContext null
                }
                resolver.update(
                    uri,
                    ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) },
                    null,
                    null,
                )
                uri
            } catch (t: Throwable) {
                resolver.delete(uri, null, null)
                if (t is CancellationException) throw t
                Log.w(TAG, "Could not publish $displayName", t)
                null
            }
        }
    }

    private fun applyEffectsToPreview() {
        val s = _state.value
        val focus = s.selection?.focusPoint ?: NormalizedPoint(0.5f, 0.5f)
        val effects = buildList<Effect> {
            if (s.audioMuted) {
                add(AudioMute(id = "editor-mute", startMicros = 0L, endMicros = Long.MAX_VALUE))
            }
            if (s.aspectCrop != AspectRatio.ORIGINAL) {
                add(makeAspect(s.aspectCrop))
            }
            if (s.stabilizationEnabled && s.stabilizationKeyframes.isNotEmpty()) {
                add(makeStabilizationZoom(s.stabilizationKeyframes))
            }
            val followBox = s.followingBoxIndex?.let { s.detectedBoxes.getOrNull(it) }
            if (s.calculatedFollowKeyframes.isNotEmpty()) {
                add(makeCalculatedFollowZoom(s.calculatedFollowKeyframes, s.followZoomMultiplier))
            } else if (followBox != null) {
                add(makeFollowZoom(followBox, s.zoomFactor))
            } else if (s.zoomKeyframes.isNotEmpty()) {
                add(makeZoomCurve(focus, s.zoomKeyframes))
            } else if (s.zoomFactor > 1.001f) {
                add(makeZoom(focus, s.zoomFactor, s.zoomStartMicros))
            }
            if (s.speedKeyframes.isNotEmpty()) {
                add(makeSpeedRamp(s.speedKeyframes))
            }
            if (s.activeFilter != FilterPreset.NONE || !s.colorAdjustments.isNeutral) {
                add(makeFilter(s.activeFilter, s.filterIntensity, s.colorAdjustments))
            }
            if (s.textOverlay != null) {
                add(makeText(s.textOverlay))
            }
            if (s.stickerOverlay != null) {
                add(makeSticker(s.stickerOverlay))
            }
        }
        // Persist edits independently of how (or whether) the preview is rendered.
        persistEditState(effects, s)
        val previewEffects = if (s.previewOriginal) emptyList() else effects
        if (previewEffects == lastAppliedEffects) return
        lastAppliedEffects = previewEffects
        Log.d(TAG, "applyEffects: ${effects.size} effects -> ${effects.map { it::class.simpleName }}")
        engine.playback.applyEffects(previewEffects)
    }

    private fun persistEditState(effects: List<Effect>, state: EditorUiState) {
        val project = state.project ?: return
        val updated = state.synchronizedProject(effects) ?: return
        if (updated != project) {
            _state.update { it.copy(project = updated) }
            scheduleAutosave()
        }
    }

    private fun updateTrim(trimInMicros: Long, trimOutMicros: Long) {
        rememberUndo()
        speedPreviewJob?.cancel()
        val project = _state.value.project ?: return
        val durationMicros = currentDurationMicros()
        val (safeIn, safeOut) = safeTrimRange(trimInMicros, trimOutMicros, durationMicros)
        val updated = project.updateFirstClip { clip ->
            clip.copy(sourceInMicros = safeIn, sourceOutMicros = safeOut)
        }
        _state.update {
            it.copy(
                project = updated,
                trimInMicros = safeIn,
                trimOutMicros = safeOut,
            )
        }
        scheduleAutosave()
        applyTrimToPlayer(safeIn, safeOut)
        applyEffectsToPreview()
        if (_state.value.calculatedFollowKeyframes.isNotEmpty()) {
            startFollowPreviewPlayback()
        }
    }

    private fun applyTrimToPlayer(trimInMicros: Long, trimOutMicros: Long) {
        val uri = sourceUri() ?: return
        val wasPlaying = engine.playback.player.isPlaying
        val mediaItem = MediaItem.Builder()
            .setUri(uri)
            .setClipStartPositionMs(trimInMicros / 1_000L)
            .apply {
                if (trimOutMicros > trimInMicros) {
                    setClipEndPositionMs(trimOutMicros / 1_000L)
                }
            }
            .build()
        engine.playback.player.setMediaItem(mediaItem, 0L)
        engine.playback.player.prepare()
        engine.playback.player.playWhenReady = wasPlaying
    }

    private fun makeAspect(target: AspectRatio): Effect = AspectCrop(
        id = "editor-aspect",
        startMicros = 0L,
        endMicros = Long.MAX_VALUE,
        target = target,
    )

    private fun makeZoom(
        point: NormalizedPoint,
        factor: Float,
        startMicros: Long,
    ): Effect = Zoom(
        id = "editor-zoom",
        startMicros = 0L,
        endMicros = Long.MAX_VALUE,
        focusPoint = point,
        factorKeyframes = zoomKeyframes(factor, startMicros),
    )

    private fun makeFollowZoom(
        box: DetectedBox,
        factor: Float,
    ): Effect = Zoom(
        id = "editor-zoom",
        startMicros = 0L,
        endMicros = Long.MAX_VALUE,
        focusPoint = box.centerPoint(),
        factorKeyframes = immediateZoomKeyframes(factor),
    )

    private fun makeZoomCurve(
        point: NormalizedPoint,
        keyframes: List<ValueKeyframe>,
    ): Effect = Zoom(
        id = "editor-zoom",
        startMicros = 0L,
        endMicros = Long.MAX_VALUE,
        focusPoint = point,
        factorKeyframes = keyframes
            .sortedBy { it.playheadMicros }
            .map {
                FloatKeyframe(
                    timeMicros = it.playheadMicros,
                    value = it.value.coerceIn(1f, 5f),
                    easing = Easing.EASE_IN_OUT,
                )
            },
    )

    private fun makeSpeedRamp(keyframes: List<ValueKeyframe>): Effect = SpeedRamp(
        id = "editor-speed",
        startMicros = 0L,
        endMicros = Long.MAX_VALUE,
        factorKeyframes = keyframes
            .sortedBy { it.playheadMicros }
            .map {
                FloatKeyframe(
                    timeMicros = it.playheadMicros,
                    value = it.value.coerceIn(0.25f, 4f),
                    easing = Easing.EASE_IN_OUT,
                )
            },
    )

    private fun makeCalculatedFollowZoom(
        keyframes: List<FollowKeyframe>,
        zoomMultiplier: Float,
    ): Effect {
        val clean = keyframes
            .sortedBy { it.playheadMicros }
            .distinctBy { it.playheadMicros }
        val first = clean.firstOrNull()
        val safeMultiplier = zoomMultiplier.coerceIn(0.35f, 2.4f)
        val fallbackZoom = ((first?.zoomFactor ?: 1f) * safeMultiplier).coerceIn(1f, 5f)
        return Zoom(
            id = "editor-zoom",
            startMicros = 0L,
            endMicros = Long.MAX_VALUE,
            focusPoint = first?.box?.centerPoint() ?: NormalizedPoint(0.5f, 0.5f),
            factorKeyframes = clean.map { keyframe ->
                FloatKeyframe(
                    timeMicros = keyframe.playheadMicros,
                    value = (keyframe.zoomFactor * safeMultiplier).coerceIn(1f, 5f),
                    easing = Easing.EASE_IN_OUT,
                )
            }.ifEmpty { immediateZoomKeyframes(fallbackZoom) },
            focusKeyframes = clean.map { keyframe ->
                PointKeyframe(
                    timeMicros = keyframe.playheadMicros,
                    point = keyframe.box.centerPoint(),
                    easing = Easing.EASE_IN_OUT,
                )
            },
        )
    }

    private fun makeStabilizationZoom(keyframes: List<StabilizationKeyframe>): Effect {
        val clean = keyframes
            .sortedBy { it.playheadMicros }
            .distinctBy { it.playheadMicros }
        val first = clean.firstOrNull()
        return Zoom(
            id = "editor-stabilization",
            startMicros = 0L,
            endMicros = Long.MAX_VALUE,
            focusPoint = first?.focusPoint ?: NormalizedPoint(0.5f, 0.5f),
            factorKeyframes = clean.map { keyframe ->
                FloatKeyframe(
                    timeMicros = keyframe.playheadMicros,
                    value = keyframe.zoomFactor.coerceIn(1f, 1.45f),
                    easing = Easing.EASE_IN_OUT,
                )
            }.ifEmpty { immediateZoomKeyframes(1.12f) },
            focusKeyframes = clean.map { keyframe ->
                PointKeyframe(
                    timeMicros = keyframe.playheadMicros,
                    point = keyframe.focusPoint,
                    easing = Easing.EASE_IN_OUT,
                )
            },
        )
    }

    private fun makeFilter(
        preset: FilterPreset,
        intensity: Float,
        adjustments: ColorAdjustments,
    ): Effect = ColorFilter(
        id = "editor-color",
        startMicros = 0L,
        endMicros = Long.MAX_VALUE,
        preset = preset,
        intensity = intensity,
        adjustments = adjustments.clamped(),
    )

    private fun makeText(text: TextOverlayState): Effect = TextEffect(
        id = "editor-text",
        startMicros = text.startMicros,
        endMicros = text.endMicros,
        text = text.text.ifBlank { "Text" },
        sizeSp = text.sizeSp,
        position = text.position,
        font = text.font,
    )

    private fun makeSticker(sticker: StickerOverlayState): Effect = StickerEffect(
        id = "editor-sticker",
        startMicros = sticker.startMicros,
        endMicros = sticker.endMicros,
        sticker = sticker.sticker,
        sizeSp = sticker.sizeSp,
        position = sticker.position,
    )

    private fun sourceUri(): Uri? =
        _state.value.project
            ?.tracks
            ?.firstOrNull()
            ?.clips
            ?.firstOrNull()
            ?.sourceUri
            ?.let(Uri::parse)

    private fun stopObjectTracking() {
        trackingJob?.cancel()
        followCalculationJob?.cancel()
        followPreviewJob?.cancel()
        trackingJob = null
        followCalculationJob = null
        followPreviewJob = null
        trackedBox = null
        trackedLabel = ""
    }

    private fun calculateObjectFollowPath(initialBox: DetectedBox) {
        val uri = sourceUri() ?: return
        followCalculationJob?.cancel()
        trackingJob?.cancel()
        trackingJob = null
        trackedBox = initialBox
        trackedLabel = initialBox.label

        val app = getApplication<Application>()
        val job = viewModelScope.launch {
            try {
                val startMicros = currentSourceMicros()
                val stateAtStart = _state.value
                val trimIn = stateAtStart.trimInMicros
                val durationMicros = currentDurationMicros()
                val endMicros = stateAtStart.trimOutMicros
                    .takeIf { it > startMicros }
                    ?: durationMicros
                val sampleTimes = followSampleTimes(startMicros, endMicros)

                _state.update {
                    it.copy(
                        detecting = true,
                        processingProgressPercent = 0,
                        processingLabel = PROCESS_FOLLOW,
                        followingBoxIndex = 0,
                        detectedBoxes = listOf(initialBox),
                        selection = Selection(initialBox.centerPoint()),
                    )
                }

                val result = processingMutex.withLock {
                    withContext(Dispatchers.IO) {
                        buildFollowKeyframes(
                            app = app,
                            uri = uri,
                            sampleTimes = sampleTimes,
                            trimInMicros = trimIn,
                            initialBox = initialBox,
                            onProgress = { percent ->
                                _state.update { current ->
                                    if (current.processingLabel == PROCESS_FOLLOW) {
                                        current.copy(processingProgressPercent = percent.coerceIn(0, 100))
                                    } else {
                                        current
                                    }
                                }
                            },
                        )
                    }
                }

                if (!isActive) return@launch
                val previewFrame = result.followFrameAt(currentPlayheadMicros())
                val previewBox = previewFrame?.box ?: initialBox
                val zoom = previewFrame?.zoomFactor ?: initialBox.recommendedFollowZoomFactor()
                val quality = result.trackingQuality()
                trackedBox = previewBox
                _state.update {
                    it.copy(
                        detecting = false,
                        processingProgressPercent = null,
                        processingLabel = null,
                        detectedBoxes = listOf(previewBox),
                        followingBoxIndex = 0,
                        selection = Selection(previewBox.centerPoint()),
                        zoomFactor = zoom,
                        followZoomMultiplier = 1f,
                        zoomStartMicros = 0L,
                        calculatedFollowKeyframes = result,
                        trackingQuality = quality,
                    )
                }
                applyEffectsToPreview()
                _events.tryEmit(
                    EditorEvent.ShowToast(
                        if (result.size > 1) "Folgen berechnet: ${quality.displayName}" else "Folgen gestartet",
                    ),
                )
                startFollowPreviewPlayback()
            } catch (t: Throwable) {
                if (!isActive) return@launch
                Log.e(TAG, "Follow calculation failed", t)
                _state.update { it.copy(detecting = false, processingProgressPercent = null, processingLabel = null) }
                _events.tryEmit(EditorEvent.ShowToast("Folgen konnte nicht berechnet werden"))
            } finally {
                if (followCalculationJob === coroutineContext[Job]) {
                    followCalculationJob = null
                }
            }
        }
        followCalculationJob = job
    }

    private fun startFollowPreviewPlayback() {
        followPreviewJob?.cancel()
        val job = viewModelScope.launch {
            while (isActive) {
                val state = _state.value
                val frame = state.calculatedFollowKeyframes.followFrameAt(currentPlayheadMicros())
                if (frame == null || state.followingBoxIndex == null) {
                    break
                }
                val currentBox = state.detectedBoxes.firstOrNull()
                val boxChanged = currentBox == null || currentBox.centerPoint().distanceTo(frame.box.centerPoint()) > 0.01f
                val adjustedZoom = (frame.zoomFactor * state.followZoomMultiplier).coerceIn(1f, 5f)
                val zoomChanged = kotlin.math.abs(state.zoomFactor - adjustedZoom) > 0.015f
                if (boxChanged || zoomChanged) {
                    _state.update {
                        it.copy(
                            detectedBoxes = listOf(frame.box),
                            followingBoxIndex = 0,
                            selection = Selection(frame.box.centerPoint()),
                            zoomFactor = adjustedZoom,
                            zoomStartMicros = 0L,
                        )
                    }
                }
                delay(FOLLOW_PREVIEW_INTERVAL_MS)
            }
            if (followPreviewJob === coroutineContext[Job]) {
                followPreviewJob = null
            }
        }
        followPreviewJob = job
    }

    private fun startSpeedKeyframePlayback() {
        speedPreviewJob?.cancel()
        if (_state.value.speedKeyframes.isEmpty()) return
        val job = viewModelScope.launch {
            while (isActive) {
                val keyframes = _state.value.speedKeyframes
                if (keyframes.isEmpty()) break
                if (!engine.playback.player.isPlaying) {
                    delay(120L)
                    continue
                }
                val speed = keyframes.valueAt(currentPlayheadMicros(), default = _state.value.playbackSpeed)
                    .coerceIn(0.25f, 4f)
                if (kotlin.math.abs(engine.playback.player.playbackParameters.speed - speed) > 0.015f) {
                    engine.playback.player.setPlaybackSpeed(speed)
                    _state.update { it.copy(playbackSpeed = speed) }
                }
                delay(80L)
            }
            if (speedPreviewJob === coroutineContext[Job]) {
                speedPreviewJob = null
            }
        }
        speedPreviewJob = job
    }

    private fun followSampleTimes(startMicros: Long, endMicros: Long): List<Long> {
        return fullRangeSampleTimes(startMicros, endMicros, FOLLOW_SAMPLE_STEP_MICROS, FOLLOW_MAX_SAMPLES)
    }

    private suspend fun buildFollowKeyframes(
        app: Application,
        uri: Uri,
        sampleTimes: List<Long>,
        trimInMicros: Long,
        initialBox: DetectedBox,
        onProgress: (Int) -> Unit,
    ): List<FollowKeyframe> {
        val frames = FrameGrabber.Session(app, uri, maxEdge = 1280)
        var previousFrame: Bitmap? = sampleTimes.firstOrNull()?.let(frames::grab)
        val trackedBoxes = mutableListOf(
            (sampleTimes.firstOrNull() ?: trimInMicros) to initialBox,
        )
        var previous = initialBox
        try {
            val workSamples = sampleTimes.drop(1)
            val totalWork = workSamples.size.coerceAtLeast(1)
            workSamples.forEachIndexed { index, sampleMicros ->
                currentCoroutineContext().ensureActive()
                val frame = frames.grab(sampleMicros)
                val candidates = frame?.let(::detectBoxes).orEmpty()
                val detected = candidates.bestFollowMatch(previous, trackedLabel)
                val template = frame?.let { current ->
                    previousFrame?.let { last -> trackBoxByTemplate(last, current, previous) }
                }
                val rawNext = chooseFollowBox(previous, detected, template)
                val next = previous.smoothTowards(rawNext, alpha = 0.82f)
                if (frame != null) {
                    previousFrame?.recycle()
                    previousFrame = frame
                }
                previous = next
                trackedBoxes += sampleMicros to next
                Log.d(
                    TAG,
                    "follow sample=${formatMicros(sampleMicros - trimInMicros)} " +
                        "center=${next.centerPoint()} rawZoom=${next.recommendedFollowZoomFactor()} " +
                        "detected=${detected != null} template=${template != null}",
                )
                currentCoroutineContext().ensureActive()
                onProgress((((index + 1).toFloat() / totalWork) * 92f).toInt())
            }
        } finally {
            previousFrame?.recycle()
            frames.close()
        }

        onProgress(96)
        val keyframes = trackedBoxes
            .map { (sampleMicros, box) ->
                FollowKeyframe(
                    playheadMicros = (sampleMicros - trimInMicros).coerceAtLeast(0L),
                    box = box,
                    zoomFactor = box.recommendedFollowZoomFactor(),
                )
            }
            .distinctBy { it.playheadMicros }
            .smoothedForMotion()
        onProgress(100)
        return keyframes
    }

    private fun grabDetections(app: Application, uri: Uri, frameMicros: Long): List<DetectedBox> {
        val bmp = FrameGrabber.grab(app, uri, frameMicros) ?: return emptyList()
        return try {
            detectBoxes(bmp)
        } finally {
            bmp.recycle()
        }
    }

    private fun detectBoxes(bitmap: Bitmap): List<DetectedBox> =
        detector.detect(bitmap).map { d ->
            DetectedBox(d.left, d.top, d.right, d.bottom, d.label, d.score)
        }

    private fun startObjectTracking(initialBox: DetectedBox) {
        val uri = sourceUri() ?: return
        stopObjectTracking()
        trackedBox = initialBox
        trackedLabel = initialBox.label

        val app = getApplication<Application>()
        val job = viewModelScope.launch {
            var lastAnalyzedMicros = Long.MIN_VALUE
            try {
                while (isActive) {
                    delay(TRACKING_INTERVAL_MS)
                    val state = _state.value
                    if (state.project == null || state.followingBoxIndex == null) break

                    val previous = trackedBox ?: continue
                    val currentMicros = currentSourceMicros()
                    val isSameFrame = kotlin.math.abs(currentMicros - lastAnalyzedMicros) <
                        TRACKING_MIN_PLAYHEAD_STEP_MICROS
                    if (!engine.playback.player.isPlaying && isSameFrame) continue
                    lastAnalyzedMicros = currentMicros

                    val candidates = withContext(Dispatchers.IO) {
                        val bmp = FrameGrabber.grab(app, uri, currentMicros) ?: return@withContext emptyList()
                        try {
                            detector.detect(bmp).map { d ->
                                DetectedBox(d.left, d.top, d.right, d.bottom, d.label, d.score)
                            }
                        } finally {
                            bmp.recycle()
                        }
                    }

                    val best = candidates.bestTrackingMatch(previous, trackedLabel) ?: continue
                    val smoothed = previous.smoothTowards(best)
                    val followZoom = state.zoomFactor.smoothZoomTowards(smoothed.recommendedFollowZoomFactor())
                    trackedBox = smoothed

                    _state.update {
                        it.copy(
                            detectedBoxes = buildList {
                                add(smoothed)
                                addAll(candidates.filterNot { candidate -> candidate.overlapsSameDetection(best) })
                            },
                            followingBoxIndex = 0,
                            selection = Selection(smoothed.centerPoint()),
                            zoomFactor = followZoom,
                            zoomStartMicros = 0L,
                        )
                    }
                    applyEffectsToPreview()
                }
            } finally {
                if (trackingJob === coroutineContext[Job]) {
                    trackingJob = null
                    trackedBox = null
                    trackedLabel = ""
                }
            }
        }
        trackingJob = job
    }

    override fun onCleared() {
        Log.d(TAG, "onCleared")
        pendingLoadJob?.cancel()
        cancelProjectScopedWork()
        activeExportFile?.delete()
        detector.close()
        engine.release()
        super.onCleared()
    }

    private fun currentPlayheadMicros(): Long =
        engine.playback.player.currentPosition.coerceAtLeast(0L) * 1_000L

    private fun currentSourceMicros(): Long =
        _state.value.trimInMicros + currentPlayheadMicros()

    private fun currentDurationMicros(): Long =
        (engine.playback.player.duration.takeIf { it > 0L } ?: 0L) * 1_000L +
            _state.value.trimInMicros

    private fun defaultOverlayRange(): Pair<Long, Long> {
        val start = currentPlayheadMicros().coerceAtLeast(0L)
        val visibleDuration = (engine.playback.player.duration.takeIf { it > 0L } ?: 0L) * 1_000L
        val fallbackEnd = start + 5_000_000L
        val end = if (visibleDuration > 0L) {
            fallbackEnd.coerceAtMost(visibleDuration).coerceAtLeast(start + 500_000L)
        } else {
            fallbackEnd
        }
        return start to end
    }
}

private fun Project.updateFirstClip(update: (Clip) -> Clip): Project =
    copy(
        tracks = tracks.mapIndexed { trackIndex, track ->
            if (trackIndex != 0) {
                track
            } else {
                track.copy(
                    clips = track.clips.mapIndexed { clipIndex, clip ->
                        if (clipIndex == 0) update(clip) else clip
                    },
                )
            }
        },
    )

private fun List<FloatKeyframe>.floatValueAt(timeMicros: Long, fallback: Float): Float {
    if (isEmpty()) return fallback
    return minByOrNull { kotlin.math.abs(it.timeMicros - timeMicros) }
        ?.value
        ?: fallback
}

private fun NormalizedPoint.toSavedDetectionBox(zoomFactor: Float): DetectedBox {
    val side = (0.62f / zoomFactor.coerceIn(1f, 5f)).coerceIn(0.12f, 0.7f)
    val half = side / 2f
    return DetectedBox(
        left = (x - half).coerceIn(0f, 1f),
        top = (y - half).coerceIn(0f, 1f),
        right = (x + half).coerceIn(0f, 1f),
        bottom = (y + half).coerceIn(0f, 1f),
        label = "Gespeicherter Fokus",
        score = 1f,
    )
}

private fun EditorUiState.toSnapshot(): EditSnapshot =
    EditSnapshot(
        selection = selection,
        audioMuted = audioMuted,
        zoomFactor = zoomFactor,
        zoomKeyframes = zoomKeyframes,
        zoomStartMicros = zoomStartMicros,
        activeFilter = activeFilter,
        filterIntensity = filterIntensity,
        colorAdjustments = colorAdjustments,
        playbackSpeed = playbackSpeed,
        speedKeyframes = speedKeyframes,
        aspectCrop = aspectCrop,
        autoOptimizeEnabled = autoOptimizeEnabled,
        stabilizationEnabled = stabilizationEnabled,
        stabilizationKeyframes = stabilizationKeyframes,
        trimInMicros = trimInMicros,
        trimOutMicros = trimOutMicros,
        textOverlay = textOverlay,
        stickerOverlay = stickerOverlay,
        detectedBoxes = detectedBoxes,
        followingBoxIndex = followingBoxIndex,
        calculatedFollowKeyframes = calculatedFollowKeyframes,
        followZoomMultiplier = followZoomMultiplier,
        trackingQuality = trackingQuality,
    )

fun formatMicros(micros: Long): String {
    val totalSec = micros.coerceAtLeast(0L) / 1_000_000L
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

private fun String?.toSafeExportFileName(): String {
    val base = this
        ?.trim()
        ?.removeSuffix(".mp4")
        ?.replace(Regex("[^A-Za-z0-9._ -]"), "_")
        ?.replace(Regex("\\s+"), "_")
        ?.trim('.', '_', '-', ' ')
        ?.take(80)
        .orEmpty()
        .ifBlank { "export_${System.currentTimeMillis()}" }
    return "$base.mp4"
}

private fun zoomKeyframes(
    factor: Float,
    startMicros: Long,
): List<FloatKeyframe> {
    val durationMicros = 700_000L
    val safeStart = startMicros.coerceAtLeast(0L)
    return listOf(
        FloatKeyframe(safeStart, 1f, Easing.EASE_OUT),
        FloatKeyframe(safeStart + durationMicros, factor.coerceIn(1f, 5f), Easing.EASE_OUT),
    )
}

private fun immediateZoomKeyframes(factor: Float): List<FloatKeyframe> =
    listOf(FloatKeyframe(0L, factor.coerceIn(1f, 5f), Easing.LINEAR))

private fun DetectedBox.centerPoint(): NormalizedPoint =
    NormalizedPoint(
        x = ((left + right) / 2f).coerceIn(0f, 1f),
        y = ((top + bottom) / 2f).coerceIn(0f, 1f),
    )

private fun DetectedBox.recommendedFollowZoomFactor(): Float {
    val boxWidth = (right - left).coerceIn(0.05f, 1f)
    val boxHeight = (bottom - top).coerceIn(0.05f, 1f)
    val longestSide = maxOf(boxWidth, boxHeight)
    val center = centerPoint()
    val distanceFromCenterX = kotlin.math.abs((center.x * 2f) - 1f).coerceIn(0f, 0.92f)
    val distanceFromCenterY = kotlin.math.abs((center.y * 2f) - 1f).coerceIn(0f, 0.92f)
    val zoomNeededToCenterX = 1f / (1f - distanceFromCenterX)
    val zoomNeededToCenterY = 1f / (1f - distanceFromCenterY)
    val zoomNeededForSize = (0.46f / longestSide).coerceAtLeast(1f)
    val maxZoomWhenClose = when {
        longestSide >= 0.72f -> 1.08f
        longestSide >= 0.58f -> 1.18f
        longestSide >= 0.46f -> 1.35f
        longestSide >= 0.36f -> 1.75f
        else -> 5f
    }
    return maxOf(zoomNeededForSize, zoomNeededToCenterX, zoomNeededToCenterY)
        .coerceIn(1f, maxZoomWhenClose)
}

private fun analysisSampleTimes(
    startMicros: Long,
    endMicros: Long,
    maxSamples: Int,
): List<Long> {
    val safeStart = startMicros.coerceAtLeast(0L)
    val safeEnd = endMicros.coerceAtLeast(safeStart)
    val count = maxSamples.coerceAtLeast(2)
    if (safeEnd == safeStart) return listOf(safeStart)
    return (0 until count)
        .map { index ->
            safeStart + (((safeEnd - safeStart).toDouble() * index) / (count - 1)).toLong()
        }
        .distinct()
}

private fun stabilizationSampleTimes(
    startMicros: Long,
    endMicros: Long,
): List<Long> {
    return fullRangeSampleTimes(startMicros, endMicros, STABILIZE_SAMPLE_STEP_MICROS, STABILIZE_MAX_SAMPLES)
}

private suspend fun analyzeOptimization(
    app: Application,
    uri: Uri,
    sampleTimes: List<Long>,
    onProgress: (Int) -> Unit,
): OptimizationResult {
    val stats = mutableListOf<FrameStats>()
    val total = sampleTimes.size.coerceAtLeast(1)
    FrameGrabber.Session(app, uri, maxEdge = 640).use { frames ->
    sampleTimes.forEachIndexed { index, timeMicros ->
        currentCoroutineContext().ensureActive()
        val bitmap = frames.grab(timeMicros)
        if (bitmap != null) {
            try {
                stats += bitmap.frameStats()
            } finally {
                bitmap.recycle()
            }
        }
        currentCoroutineContext().ensureActive()
        onProgress((((index + 1).toFloat() / total) * 100f).toInt())
    }
    }

    val avg = stats.averageStats()
    val preset = when {
        avg.warmth < -0.08f -> FilterPreset.WARM
        avg.warmth > 0.11f -> FilterPreset.COOL
        avg.brightness > 0.74f -> FilterPreset.FADE
        else -> FilterPreset.VIVID
    }
    val intensity = when (preset) {
        FilterPreset.WARM, FilterPreset.COOL -> (0.45f + kotlin.math.abs(avg.warmth) * 3.8f).coerceIn(0.45f, 1.25f)
        FilterPreset.FADE -> ((avg.brightness - 0.58f) * 2.2f).coerceIn(0.25f, 0.9f)
        else -> {
            val liftForDarkness = ((0.56f - avg.brightness) * 1.7f).coerceAtLeast(0f)
            val liftForContrast = ((0.28f - avg.contrast) * 2.1f).coerceAtLeast(0f)
            val liftForColor = ((0.34f - avg.saturation) * 1.4f).coerceAtLeast(0f)
            (0.45f + liftForDarkness + liftForContrast + liftForColor).coerceIn(0.45f, 1.45f)
        }
    }
    return OptimizationResult(preset = preset, intensity = intensity)
}

private fun List<FrameStats>.averageStats(): FrameStats {
    if (isEmpty()) {
        return FrameStats(brightness = 0.5f, contrast = 0.24f, saturation = 0.28f, warmth = 0f)
    }
    return FrameStats(
        brightness = map { it.brightness }.average().toFloat(),
        contrast = map { it.contrast }.average().toFloat(),
        saturation = map { it.saturation }.average().toFloat(),
        warmth = map { it.warmth }.average().toFloat(),
    )
}

private fun Bitmap.frameStats(): FrameStats {
    val stepX = maxOf(width / 56, 1)
    val stepY = maxOf(height / 56, 1)
    var count = 0
    var sumR = 0f
    var sumG = 0f
    var sumB = 0f
    var sumLuma = 0f
    var sumLumaSq = 0f
    var sumSaturation = 0f
    var y = 0
    while (y < height) {
        var x = 0
        while (x < width) {
            val color = getPixel(x, y)
            val r = Color.red(color).toFloat()
            val g = Color.green(color).toFloat()
            val b = Color.blue(color).toFloat()
            val luma = (r * 0.299f) + (g * 0.587f) + (b * 0.114f)
            val maxChannel = maxOf(r, g, b)
            val minChannel = minOf(r, g, b)
            sumR += r
            sumG += g
            sumB += b
            sumLuma += luma
            sumLumaSq += luma * luma
            sumSaturation += if (maxChannel <= 0f) 0f else (maxChannel - minChannel) / maxChannel
            count += 1
            x += stepX
        }
        y += stepY
    }
    val safeCount = count.coerceAtLeast(1).toFloat()
    val meanLuma = sumLuma / safeCount
    val variance = (sumLumaSq / safeCount) - (meanLuma * meanLuma)
    return FrameStats(
        brightness = (meanLuma / 255f).coerceIn(0f, 1f),
        contrast = (kotlin.math.sqrt(variance.coerceAtLeast(0f)) / 255f).coerceIn(0f, 1f),
        saturation = (sumSaturation / safeCount).coerceIn(0f, 1f),
        warmth = (((sumR / safeCount) - (sumB / safeCount)) / 255f).coerceIn(-1f, 1f),
    )
}

private suspend fun buildStabilizationKeyframes(
    app: Application,
    uri: Uri,
    sampleTimes: List<Long>,
    trimInMicros: Long,
    onProgress: (Int) -> Unit,
): List<StabilizationKeyframe> {
    val firstTime = sampleTimes.firstOrNull() ?: trimInMicros
    val frames = FrameGrabber.Session(app, uri, maxEdge = 640)
    var previousFrame = frames.grab(firstTime)
    val keyframes = mutableListOf(
        StabilizationKeyframe(
            playheadMicros = (firstTime - trimInMicros).coerceAtLeast(0L),
            focusPoint = NormalizedPoint(0.5f, 0.5f),
            zoomFactor = 1.1f,
            intensity = 0f,
        ),
    )
    var cumulativeX = 0f
    var cumulativeY = 0f
    var smoothedX = 0f
    var smoothedY = 0f
    val workSamples = sampleTimes.drop(1)
    val total = workSamples.size.coerceAtLeast(1)
    try {
        workSamples.forEachIndexed { index, timeMicros ->
            currentCoroutineContext().ensureActive()
            val currentFrame = frames.grab(timeMicros)
            val motion = previousFrame?.let { previous ->
                currentFrame?.let { current -> estimateFrameShift(previous, current) }
            } ?: FrameMotion(0f, 0f)

            cumulativeX = (cumulativeX + motion.dx).coerceIn(-0.25f, 0.25f)
            cumulativeY = (cumulativeY + motion.dy).coerceIn(-0.25f, 0.25f)
            smoothedX = lerp(smoothedX, cumulativeX, 0.18f)
            smoothedY = lerp(smoothedY, cumulativeY, 0.18f)

            val shakeX = (cumulativeX - smoothedX).coerceIn(-0.11f, 0.11f)
            val shakeY = (cumulativeY - smoothedY).coerceIn(-0.11f, 0.11f)
            val intensity = kotlin.math.sqrt((shakeX * shakeX) + (shakeY * shakeY)).coerceIn(0f, 0.16f)
            val focus = NormalizedPoint(
                x = (0.5f + shakeX * 1.65f).coerceIn(0.34f, 0.66f),
                y = (0.5f + shakeY * 1.65f).coerceIn(0.34f, 0.66f),
            )
            val zoom = (1.08f + intensity * 2.4f + motion.magnitude.coerceIn(0f, 0.08f) * 1.25f)
                .coerceIn(1.08f, 1.34f)
            keyframes += StabilizationKeyframe(
                playheadMicros = (timeMicros - trimInMicros).coerceAtLeast(0L),
                focusPoint = focus,
                zoomFactor = zoom,
                intensity = (zoom - 1f) / 0.34f,
            )

            if (currentFrame != null) {
                previousFrame?.recycle()
                previousFrame = currentFrame
            }
            currentCoroutineContext().ensureActive()
            onProgress((((index + 1).toFloat() / total) * 100f).toInt())
        }
    } finally {
        previousFrame?.recycle()
        frames.close()
    }
    return keyframes.smoothedStabilizationMotion()
}

private fun estimateFrameShift(previous: Bitmap, current: Bitmap): FrameMotion {
    val shifts = listOf(-0.048f, -0.032f, -0.016f, 0f, 0.016f, 0.032f, 0.048f)
    var bestDx = 0f
    var bestDy = 0f
    var bestDiff = Float.MAX_VALUE
    for (dy in shifts) {
        for (dx in shifts) {
            var total = 0f
            var samples = 0
            for (gy in 0 until 9) {
                val y = 0.22f + gy * 0.07f
                for (gx in 0 until 9) {
                    val x = 0.22f + gx * 0.07f
                    total += kotlin.math.abs(previous.grayAt(x, y) - current.grayAt(x + dx, y + dy))
                    samples += 1
                }
            }
            val diff = total / samples.coerceAtLeast(1)
            if (diff < bestDiff) {
                bestDiff = diff
                bestDx = dx
                bestDy = dy
            }
        }
    }
    return FrameMotion(dx = bestDx, dy = bestDy)
}

private fun List<DetectedBox>.rankForSelection(selection: NormalizedPoint?): List<DetectedBox> =
    if (selection == null) {
        sortedWith(compareByDescending<DetectedBox> { it.score }.thenByDescending { it.area() })
    } else {
        sortedByDescending { box ->
            val distanceBonus = (1f - box.centerPoint().distanceTo(selection)).coerceIn(0f, 1f)
            (box.score * 1.25f) + (distanceBonus * 0.75f) + box.area().coerceIn(0f, 0.35f)
        }
    }

private fun List<DetectedBox>.bestTrackingMatch(previous: DetectedBox, label: String): DetectedBox? =
    map { candidate -> candidate to candidate.trackingScore(previous, label) }
        .filter { (_, score) -> score >= TRACKING_MIN_MATCH_SCORE }
        .maxByOrNull { (_, score) -> score }
        ?.first

private fun List<DetectedBox>.bestFollowMatch(previous: DetectedBox, label: String): DetectedBox? {
    if (isEmpty()) return null
    val scored = map { candidate -> candidate to candidate.trackingScore(previous, label) }
        .sortedByDescending { (_, score) -> score }
    scored.firstOrNull { (_, score) -> score >= TRACKING_MIN_MATCH_SCORE }?.let { return it.first }

    val sameLabel = filter { candidate ->
        label.isBlank() || candidate.label.isBlank() || candidate.label == label
    }
    sameLabel
        .minByOrNull { it.centerPoint().distanceTo(previous.centerPoint()) }
        ?.takeIf { it.centerPoint().distanceTo(previous.centerPoint()) <= 0.46f }
        ?.let { return it }

    return takeIf { size == 1 }
        ?.first()
        ?.takeIf { it.centerPoint().distanceTo(previous.centerPoint()) <= 0.55f }
}

private fun chooseFollowBox(
    previous: DetectedBox,
    detected: DetectedBox?,
    template: DetectedBox?,
): DetectedBox =
    when {
        detected != null && template != null &&
            detected.centerPoint().distanceTo(template.centerPoint()) <= 0.24f -> {
            detected.smoothTowards(template, alpha = 0.35f)
        }
        detected != null && detected.centerPoint().distanceTo(previous.centerPoint()) <= 0.52f -> detected
        template != null -> template
        detected != null -> detected
        else -> previous
    }

private fun trackBoxByTemplate(
    previousBitmap: Bitmap,
    currentBitmap: Bitmap,
    previousBox: DetectedBox,
): DetectedBox? {
    val base = previousBox.normalized()
    val width = (base.right - base.left).coerceIn(0.05f, 0.85f)
    val height = (base.bottom - base.top).coerceIn(0.05f, 0.85f)
    val center = base.centerPoint()
    val radiusX = maxOf(width * 1.2f, 0.16f).coerceAtMost(0.42f)
    val radiusY = maxOf(height * 1.2f, 0.16f).coerceAtMost(0.42f)
    val stepX = maxOf(width / 5f, 0.012f)
    val stepY = maxOf(height / 5f, 0.012f)
    var bestBox: DetectedBox? = null
    var bestDiff = Float.MAX_VALUE

    var y = center.y - radiusY
    while (y <= center.y + radiusY) {
        var x = center.x - radiusX
        while (x <= center.x + radiusX) {
            val candidate = DetectedBox(
                left = x - width / 2f,
                top = y - height / 2f,
                right = x + width / 2f,
                bottom = y + height / 2f,
                label = previousBox.label,
                score = previousBox.score * 0.72f,
            ).normalized()
            val diff = averageTemplateDiff(previousBitmap, currentBitmap, base, candidate)
            if (diff < bestDiff) {
                bestDiff = diff
                bestBox = candidate
            }
            x += stepX
        }
        y += stepY
    }

    return bestBox
        ?.takeIf { bestDiff <= TEMPLATE_MAX_AVERAGE_DIFF }
        ?.copy(score = (1f - bestDiff / TEMPLATE_MAX_AVERAGE_DIFF).coerceIn(0.05f, 0.85f))
}

private fun averageTemplateDiff(
    previousBitmap: Bitmap,
    currentBitmap: Bitmap,
    previousBox: DetectedBox,
    candidateBox: DetectedBox,
): Float {
    var total = 0f
    var samples = 0
    for (gy in 0 until TEMPLATE_GRID_SIZE) {
        val py = (gy + 0.5f) / TEMPLATE_GRID_SIZE
        for (gx in 0 until TEMPLATE_GRID_SIZE) {
            val px = (gx + 0.5f) / TEMPLATE_GRID_SIZE
            val previousGray = previousBitmap.grayAt(
                x = lerp(previousBox.left, previousBox.right, px),
                y = lerp(previousBox.top, previousBox.bottom, py),
            )
            val currentGray = currentBitmap.grayAt(
                x = lerp(candidateBox.left, candidateBox.right, px),
                y = lerp(candidateBox.top, candidateBox.bottom, py),
            )
            total += kotlin.math.abs(previousGray - currentGray)
            samples += 1
        }
    }
    return total / samples.coerceAtLeast(1)
}

private fun Bitmap.grayAt(x: Float, y: Float): Float {
    val px = (x.coerceIn(0f, 1f) * (width - 1)).toInt().coerceIn(0, width - 1)
    val py = (y.coerceIn(0f, 1f) * (height - 1)).toInt().coerceIn(0, height - 1)
    val color = getPixel(px, py)
    return (Color.red(color) * 0.299f) + (Color.green(color) * 0.587f) + (Color.blue(color) * 0.114f)
}

private fun DetectedBox.trackingScore(previous: DetectedBox, label: String): Float {
    val iouScore = iouWith(previous)
    val distanceScore = (1f - centerPoint().distanceTo(previous.centerPoint())).coerceIn(0f, 1f)
    val labelScore = if (label.isBlank() || this.label.isBlank() || this.label == label) 0.25f else -0.2f
    return (iouScore * 1.35f) + (distanceScore * 0.65f) + (score * 0.35f) + labelScore
}

private fun DetectedBox.smoothTowards(next: DetectedBox, alpha: Float = 0.68f): DetectedBox =
    DetectedBox(
        left = lerp(left, next.left, alpha).coerceIn(0f, 1f),
        top = lerp(top, next.top, alpha).coerceIn(0f, 1f),
        right = lerp(right, next.right, alpha).coerceIn(0f, 1f),
        bottom = lerp(bottom, next.bottom, alpha).coerceIn(0f, 1f),
        label = next.label.ifBlank { label },
        score = next.score,
    ).normalized()

private fun DetectedBox.overlapsSameDetection(other: DetectedBox): Boolean =
    iouWith(other) > 0.78f

private fun DetectedBox.normalized(): DetectedBox {
    val safeLeft = minOf(left, right).coerceIn(0f, 1f)
    val safeRight = maxOf(left, right).coerceIn(0f, 1f)
    val safeTop = minOf(top, bottom).coerceIn(0f, 1f)
    val safeBottom = maxOf(top, bottom).coerceIn(0f, 1f)
    return copy(left = safeLeft, top = safeTop, right = safeRight, bottom = safeBottom)
}

private fun DetectedBox.iouWith(other: DetectedBox): Float {
    val overlapLeft = maxOf(left, other.left)
    val overlapTop = maxOf(top, other.top)
    val overlapRight = minOf(right, other.right)
    val overlapBottom = minOf(bottom, other.bottom)
    val overlapArea = ((overlapRight - overlapLeft).coerceAtLeast(0f) *
        (overlapBottom - overlapTop).coerceAtLeast(0f))
    val unionArea = (area() + other.area() - overlapArea).coerceAtLeast(0.0001f)
    return (overlapArea / unionArea).coerceIn(0f, 1f)
}

private fun DetectedBox.area(): Float =
    ((right - left).coerceAtLeast(0f) * (bottom - top).coerceAtLeast(0f)).coerceIn(0f, 1f)

private fun Float.smoothZoomTowards(target: Float): Float {
    val safeTarget = target.coerceIn(1f, 5f)
    val zoomingOut = safeTarget < this
    val maxStep = if (zoomingOut) 0.62f else 0.24f
    val alpha = if (zoomingOut) 0.88f else 0.62f
    val limited = this + (safeTarget - this).coerceIn(-maxStep, maxStep)
    return lerp(this, limited, alpha).coerceIn(1f, 5f)
}

private fun List<ValueKeyframe>.upsertValueKeyframe(
    keyframe: ValueKeyframe,
    minDistanceMicros: Long,
): List<ValueKeyframe> =
    filter { kotlin.math.abs(it.playheadMicros - keyframe.playheadMicros) > minDistanceMicros }
        .plus(keyframe)
        .sortedBy { it.playheadMicros }

private fun List<ValueKeyframe>.valueAt(playheadMicros: Long, default: Float): Float {
    val clean = sortedBy { it.playheadMicros }
    if (clean.isEmpty()) return default
    if (clean.size == 1 || playheadMicros <= clean.first().playheadMicros) return clean.first().value
    for (i in 1 until clean.size) {
        val from = clean[i - 1]
        val to = clean[i]
        if (playheadMicros <= to.playheadMicros) {
            val span = (to.playheadMicros - from.playheadMicros).coerceAtLeast(1L).toFloat()
            val progress = ((playheadMicros - from.playheadMicros) / span).coerceIn(0f, 1f)
            return lerp(from.value, to.value, smoothStep(progress))
        }
    }
    return clean.last().value
}

private fun List<ValueKeyframe>.smoothedValueKeyframes(
    minValue: Float,
    maxValue: Float,
): List<ValueKeyframe> {
    val sorted = sortedBy { it.playheadMicros }
    if (sorted.size < 3) {
        return sorted.map { it.copy(value = it.value.coerceIn(minValue, maxValue)) }
    }
    val values = sorted.map { it.value.coerceIn(minValue, maxValue) }
    val smoothed = values.mapIndexed { index, value ->
        val from = (index - 2).coerceAtLeast(0)
        val to = (index + 2).coerceAtMost(values.lastIndex)
        var weighted = 0f
        var weights = 0f
        for (neighbor in from..to) {
            val distance = kotlin.math.abs(neighbor - index)
            val weight = when (distance) {
                0 -> 4f
                1 -> 2f
                else -> 1f
            }
            weighted += values[neighbor] * weight
            weights += weight
        }
        lerp(value, weighted / weights.coerceAtLeast(1f), 0.72f).coerceIn(minValue, maxValue)
    }.smoothedValues(maxStep = (maxValue - minValue) * 0.18f)
    return sorted.mapIndexed { index, keyframe -> keyframe.copy(value = smoothed[index]) }
}

private fun List<FollowKeyframe>.trackingQuality(): TrackingQuality {
    val clean = sortedBy { it.playheadMicros }
    if (clean.size < 4) return TrackingQuality.UNCERTAIN
    val jumps = clean.zipWithNext().map { (from, to) ->
        from.box.centerPoint().distanceTo(to.box.centerPoint())
    }
    val averageJump = jumps.average().toFloat()
    val largeJumps = jumps.count { it > 0.18f }
    val averageScore = clean.map { it.box.score }.average().toFloat()
    return when {
        largeJumps >= clean.size / 4 || averageJump > 0.14f || averageScore < 0.18f -> TrackingQuality.UNCERTAIN
        largeJumps > 0 || averageJump > 0.08f || averageScore < 0.32f -> TrackingQuality.MEDIUM
        else -> TrackingQuality.GOOD
    }
}

private fun List<FollowKeyframe>.smoothedForMotion(): List<FollowKeyframe> {
    val sorted = sortedBy { it.playheadMicros }
    if (sorted.size < 3) return sorted
    val zooms = sorted.map { it.zoomFactor.coerceIn(1f, 5f) }.smoothedZoomValues()
    return sorted.mapIndexed { index, keyframe ->
        val window = sorted.weightedWindow(index)
        val weightSum = window.sumOf { (_, weight) -> weight.toDouble() }.toFloat().coerceAtLeast(1f)
        fun average(selector: (DetectedBox) -> Float): Float =
            window.sumOf { (frame, weight) -> (selector(frame.box) * weight).toDouble() }.toFloat() / weightSum
        keyframe.copy(
            box = keyframe.box.copy(
                left = average { it.left }.coerceIn(0f, 1f),
                top = average { it.top }.coerceIn(0f, 1f),
                right = average { it.right }.coerceIn(0f, 1f),
                bottom = average { it.bottom }.coerceIn(0f, 1f),
            ).normalized(),
            zoomFactor = zooms[index],
        )
    }
}

private fun List<StabilizationKeyframe>.smoothedStabilizationMotion(): List<StabilizationKeyframe> {
    val sorted = sortedBy { it.playheadMicros }
    if (sorted.size < 3) return sorted
    val zooms = sorted.map { it.zoomFactor.coerceIn(1f, 1.45f) }.smoothedValues(maxStep = 0.045f)
    val intensities = sorted.map { it.intensity.coerceIn(0f, 1f) }.smoothedValues(maxStep = 0.12f)
    return sorted.mapIndexed { index, keyframe ->
        val window = sorted.weightedWindow(index)
        val weightSum = window.sumOf { (_, weight) -> weight.toDouble() }.toFloat().coerceAtLeast(1f)
        val avgX = window.sumOf { (frame, weight) -> (frame.focusPoint.x * weight).toDouble() }.toFloat() / weightSum
        val avgY = window.sumOf { (frame, weight) -> (frame.focusPoint.y * weight).toDouble() }.toFloat() / weightSum
        keyframe.copy(
            focusPoint = NormalizedPoint(avgX.coerceIn(0.34f, 0.66f), avgY.coerceIn(0.34f, 0.66f)),
            zoomFactor = zooms[index],
            intensity = intensities[index],
        )
    }
}

private fun <T> List<T>.weightedWindow(index: Int): List<Pair<T, Float>> =
    ((index - 2)..(index + 2))
        .filter { it in indices }
        .map { neighbor ->
            val distance = kotlin.math.abs(neighbor - index)
            this[neighbor] to when (distance) {
                0 -> 4f
                1 -> 2f
                else -> 1f
            }
        }

private fun List<Float>.smoothedValues(maxStep: Float): List<Float> {
    if (size < 2) return this
    val forward = mutableListOf(first())
    for (i in 1 until size) {
        val target = this[i]
        val previous = forward.last()
        val limited = previous + (target - previous).coerceIn(-maxStep, maxStep)
        forward += lerp(previous, limited, 0.62f)
    }
    val backward = forward.toMutableList()
    for (i in backward.size - 2 downTo 0) {
        val target = backward[i]
        val next = backward[i + 1]
        val limited = next + (target - next).coerceIn(-maxStep, maxStep)
        backward[i] = lerp(target, limited, 0.42f)
    }
    return backward
}

private fun List<Float>.smoothedZoomValues(): List<Float> {
    if (size < 2) return this
    val forward = mutableListOf(first())
    for (i in 1 until size) {
        val target = this[i].coerceIn(1f, 5f)
        val previous = forward.last()
        val zoomingOut = target < previous
        val maxStep = if (zoomingOut) 0.58f else 0.2f
        val alpha = if (zoomingOut) 0.92f else 0.58f
        val limited = previous + (target - previous).coerceIn(-maxStep, maxStep)
        forward += lerp(previous, limited, alpha).coerceIn(1f, 5f)
    }
    val backward = forward.toMutableList()
    for (i in backward.size - 2 downTo 0) {
        val target = backward[i]
        val next = backward[i + 1]
        val zoomingOutSoon = next < target
        val maxStep = if (zoomingOutSoon) 0.58f else 0.24f
        val alpha = if (zoomingOutSoon) 0.36f else 0.46f
        val limited = next + (target - next).coerceIn(-maxStep, maxStep)
        backward[i] = lerp(target, limited, alpha).coerceIn(1f, 5f)
    }
    return backward
}

private fun List<FollowKeyframe>.followFrameAt(playheadMicros: Long): FollowKeyframe? {
    if (isEmpty()) return null
    val clean = sortedBy { it.playheadMicros }
    if (clean.size == 1 || playheadMicros <= clean.first().playheadMicros) return clean.first()
    for (i in 1 until clean.size) {
        val from = clean[i - 1]
        val to = clean[i]
        if (playheadMicros <= to.playheadMicros) {
            val span = (to.playheadMicros - from.playheadMicros).coerceAtLeast(1L).toFloat()
            val progress = ((playheadMicros - from.playheadMicros) / span).coerceIn(0f, 1f)
            val eased = smoothStep(progress)
            val zoomProgress = if (to.zoomFactor < from.zoomFactor) easeOutCubic(progress) else eased
            return FollowKeyframe(
                playheadMicros = playheadMicros,
                box = from.box.interpolateTo(to.box, eased),
                zoomFactor = lerp(from.zoomFactor, to.zoomFactor, zoomProgress).coerceIn(1f, 5f),
            )
        }
    }
    return clean.last()
}

private fun smoothStep(value: Float): Float {
    val x = value.coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

private fun easeOutCubic(value: Float): Float {
    val x = value.coerceIn(0f, 1f)
    return 1f - ((1f - x) * (1f - x) * (1f - x))
}

private fun DetectedBox.interpolateTo(next: DetectedBox, progress: Float): DetectedBox =
    DetectedBox(
        left = lerp(left, next.left, progress).coerceIn(0f, 1f),
        top = lerp(top, next.top, progress).coerceIn(0f, 1f),
        right = lerp(right, next.right, progress).coerceIn(0f, 1f),
        bottom = lerp(bottom, next.bottom, progress).coerceIn(0f, 1f),
        label = next.label.ifBlank { label },
        score = lerp(score, next.score, progress).coerceIn(0f, 1f),
    ).normalized()

private fun NormalizedPoint.distanceTo(other: NormalizedPoint): Float {
    val dx = x - other.x
    val dy = y - other.y
    return kotlin.math.sqrt((dx * dx) + (dy * dy)).coerceIn(0f, 1.42f) / 1.42f
}

private fun lerp(start: Float, end: Float, alpha: Float): Float =
    start + ((end - start) * alpha.coerceIn(0f, 1f))
