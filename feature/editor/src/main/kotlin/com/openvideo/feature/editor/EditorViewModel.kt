package com.openvideo.feature.editor

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.openvideo.core.engine.EditorEngine
import com.openvideo.core.engine.storage.ProjectStorage
import com.openvideo.core.engine.tracking.FrameGrabber
import com.openvideo.core.engine.tracking.ObjectDetectorWrapper
import com.openvideo.core.model.AspectCrop
import com.openvideo.core.model.AspectRatio
import com.openvideo.core.model.AudioMute
import com.openvideo.core.model.Clip
import com.openvideo.core.model.ColorFilter
import com.openvideo.core.model.Easing
import com.openvideo.core.model.Effect
import com.openvideo.core.model.FilterPreset
import com.openvideo.core.model.FloatKeyframe
import com.openvideo.core.model.NormalizedPoint
import com.openvideo.core.model.Project
import com.openvideo.core.model.TextEffect
import com.openvideo.core.model.Track
import com.openvideo.core.model.TrackKind
import com.openvideo.core.model.Zoom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val TAG = "EditorVM"
private const val PREFS = "openvideo"
private const val KEY_LAST_URI = "last_uri"

data class EditorUiState(
    val project: Project? = null,
    val timeline: TimelineState = TimelineState(),
    val selection: Selection? = null,
    val audioMuted: Boolean = false,
    val zoomFactor: Float = 1f,
    val activeFilter: FilterPreset = FilterPreset.NONE,
    val filterIntensity: Float = 1f,
    val playbackSpeed: Float = 1f,
    val aspectCrop: AspectRatio = AspectRatio.ORIGINAL,
    val exporting: Boolean = false,
    val exportError: String? = null,
    val textOverlay: String? = null,
    val detectedBoxes: List<DetectedBox> = emptyList(),
    val followingBoxIndex: Int? = null,
    val detecting: Boolean = false,
)

data class TimelineState(
    val playheadMicros: Long = 0L,
    val zoomLevel: Float = 1f,
)

data class Selection(
    val focusPoint: NormalizedPoint,
)

data class DetectedBox(
    val left: Float, val top: Float, val right: Float, val bottom: Float,
    val label: String,
    val score: Float = 0f,
)

sealed interface ContextAction {
    data object FollowObject : ContextAction
    data object RemoveAudio : ContextAction
    data class ApplyFilter(val preset: FilterPreset) : ContextAction
    data object AddText : ContextAction
}

sealed interface EditorEvent {
    data class ExportFinished(val file: File) : EditorEvent
    data class ShowToast(val message: String) : EditorEvent
}

@OptIn(UnstableApi::class)
class EditorViewModel(application: Application) : AndroidViewModel(application) {

    private val engine = EditorEngine(application)
    private val storage = ProjectStorage(application)
    private val detector = ObjectDetectorWrapper(application)
    private val prefs = application.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    val player: Player get() = engine.playback.player

    private val _state = MutableStateFlow(EditorUiState())
    val state: StateFlow<EditorUiState> = _state

    private val _events = MutableSharedFlow<EditorEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<EditorEvent> = _events

    private var lastAppliedEffects: List<Effect> = emptyList()

    init {
        Log.d(TAG, "init — detector available: ${detector.isAvailable}")
        prefs.getString(KEY_LAST_URI, null)?.let { lastUriStr ->
            Log.d(TAG, "Restoring last URI: $lastUriStr")
            runCatching { loadUri(Uri.parse(lastUriStr), persist = false) }
                .onFailure {
                    Log.w(TAG, "Failed to restore URI: $it")
                    prefs.edit().remove(KEY_LAST_URI).apply()
                }
        }
    }

    fun onVideoSelected(uri: Uri) {
        Log.d(TAG, "onVideoSelected: $uri")
        runCatching {
            getApplication<Application>().contentResolver
                .takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            Log.d(TAG, "Persistable permission taken")
        }.onFailure { Log.d(TAG, "Could not persist permission (ok for picker URIs): $it") }
        loadUri(uri, persist = true)
    }

    private fun loadUri(uri: Uri, persist: Boolean) {
        val project = Project(
            name = "Untitled",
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

        if (persist) {
            prefs.edit().putString(KEY_LAST_URI, uri.toString()).apply()
        }

        _state.update {
            it.copy(
                project = project,
                selection = null,
                audioMuted = false,
                zoomFactor = 1f,
                activeFilter = FilterPreset.NONE,
                filterIntensity = 1f,
                playbackSpeed = 1f,
                aspectCrop = AspectRatio.ORIGINAL,
                textOverlay = null,
                detectedBoxes = emptyList(),
                followingBoxIndex = null,
            )
        }
        applyEffectsToPreview()
    }

    fun onPreviewTap(point: NormalizedPoint) {
        if (_state.value.project == null) return
        _state.update {
            it.copy(
                selection = Selection(point),
                followingBoxIndex = null,
            )
        }
        if (_state.value.zoomFactor > 1.001f) {
            applyEffectsToPreview()
        }
    }

    fun onContextAction(action: ContextAction) {
        when (action) {
            ContextAction.RemoveAudio -> {
                val newMuted = !_state.value.audioMuted
                engine.playback.player.volume = if (newMuted) 0f else 1f
                _state.update { it.copy(audioMuted = newMuted, selection = null) }
                applyEffectsToPreview()
            }
            is ContextAction.ApplyFilter -> {
                _state.update { it.copy(activeFilter = action.preset, selection = null) }
                applyEffectsToPreview()
            }
            ContextAction.AddText -> {
                _state.update {
                    it.copy(
                        textOverlay = if (it.textOverlay == null) "openVideo" else null,
                        selection = null,
                    )
                }
                applyEffectsToPreview()
            }
            ContextAction.FollowObject -> onFollowObject()
        }
    }

    fun setZoomFactor(value: Float) {
        val v = value.coerceIn(1f, 5f)
        _state.update { it.copy(zoomFactor = v) }
        applyEffectsToPreview()
    }

    fun setAspectCrop(target: AspectRatio) {
        _state.update { it.copy(aspectCrop = target) }
        applyEffectsToPreview()
    }

    fun setFilterIntensity(value: Float) {
        val v = value.coerceIn(0f, 2f)
        _state.update { it.copy(filterIntensity = v) }
        applyEffectsToPreview()
    }

    fun setSpeed(value: Float) {
        val v = value.coerceIn(0.25f, 4f)
        engine.playback.player.setPlaybackSpeed(v)
        _state.update { it.copy(playbackSpeed = v) }
        persistEditState(lastAppliedEffects, _state.value)
    }

    fun clearTextOverlay() {
        _state.update { it.copy(textOverlay = null) }
        applyEffectsToPreview()
    }

    private fun onFollowObject() {
        val project = _state.value.project ?: return
        val sourceUri = project.tracks.firstOrNull()
            ?.clips?.firstOrNull()?.sourceUri ?: return

        if (_state.value.detectedBoxes.isNotEmpty()) {
            Log.d(TAG, "Follow OFF — clearing detections")
            _state.update {
                it.copy(
                    followingBoxIndex = null,
                    detectedBoxes = emptyList(),
                    selection = null,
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
            _state.update { it.copy(detecting = true, selection = null) }
            _events.tryEmit(EditorEvent.ShowToast("Erkenne Objekte im aktuellen Frame…"))
            val currentMicros = engine.playback.player.currentPosition * 1_000L
            val app = getApplication<Application>()
            val boxes = withContext(Dispatchers.IO) {
                val bmp = FrameGrabber.grab(app, Uri.parse(sourceUri), currentMicros)
                if (bmp == null) {
                    Log.w(TAG, "Frame grab returned null")
                    return@withContext emptyList()
                }
                Log.d(TAG, "Grabbed frame ${bmp.width}x${bmp.height} at ${currentMicros}us")
                val detected = detector.detect(bmp)
                Log.d(TAG, "Detected ${detected.size} objects: ${detected.map { "${it.label}=${it.score}" }}")
                detected.map { d ->
                    DetectedBox(d.left, d.top, d.right, d.bottom, d.label, d.score)
                }
            }
            _state.update {
                it.copy(
                    detecting = false,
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
        _state.update {
            it.copy(
                followingBoxIndex = index,
                selection = Selection(box.centerPoint()),
                zoomFactor = it.zoomFactor.coerceAtLeast(box.recommendedZoomFactor()),
            )
        }
        _events.tryEmit(EditorEvent.ShowToast("Zentriert: ${box.label.ifBlank { "Objekt" }}"))
        applyEffectsToPreview()
    }

    fun togglePlayPause() {
        val p = engine.playback.player
        if (p.isPlaying) p.pause() else p.play()
    }

    fun onExport() {
        val project = _state.value.project ?: return
        val output = File(
            getApplication<Application>().cacheDir,
            "export_${System.currentTimeMillis()}.mp4",
        )
        viewModelScope.launch {
            _state.update { it.copy(exporting = true, exportError = null) }
            try {
                engine.exporter.export(
                    project = project,
                    outputPath = output.absolutePath,
                    removeAudio = _state.value.audioMuted,
                )
                _state.update { it.copy(exporting = false) }
                _events.tryEmit(EditorEvent.ExportFinished(output))
            } catch (t: Throwable) {
                Log.e(TAG, "Export failed", t)
                _state.update { it.copy(exporting = false, exportError = t.message) }
                _events.tryEmit(EditorEvent.ShowToast("Export fehlgeschlagen: ${t.message}"))
            }
        }
    }

    fun onSaveProject() {
        val project = _state.value.project ?: return
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) { storage.save(project) }
            _events.tryEmit(EditorEvent.ShowToast("Projekt gespeichert: ${saved.name}"))
        }
    }

    private fun applyEffectsToPreview() {
        val s = _state.value
        val focus = s.selection?.focusPoint ?: NormalizedPoint(0.5f, 0.5f)
        val effects = buildList<Effect> {
            if (s.audioMuted) {
                add(AudioMute(startMicros = 0L, endMicros = Long.MAX_VALUE))
            }
            if (s.aspectCrop != AspectRatio.ORIGINAL) {
                add(makeAspect(s.aspectCrop))
            }
            val followBox = s.followingBoxIndex?.let { s.detectedBoxes.getOrNull(it) }
            if (followBox != null) {
                add(makeFollowZoom(followBox, s.zoomFactor))
            } else if (s.zoomFactor > 1.001f) {
                add(makeZoom(focus, s.zoomFactor))
            }
            if (s.activeFilter != FilterPreset.NONE) {
                add(makeFilter(s.activeFilter, s.filterIntensity))
            }
            if (s.textOverlay != null) {
                add(makeText(s.textOverlay))
            }
        }
        if (effects == lastAppliedEffects) return
        lastAppliedEffects = effects
        Log.d(TAG, "applyEffects: ${effects.size} effects -> ${effects.map { it::class.simpleName }}")
        persistEditState(effects, s)
        engine.playback.applyEffects(effects)
    }

    private fun persistEditState(effects: List<Effect>, state: EditorUiState) {
        val project = state.project ?: return
        val tracks = project.tracks.mapIndexed { trackIndex, track ->
            if (trackIndex != 0) return@mapIndexed track
            track.copy(
                clips = track.clips.mapIndexed { clipIndex, clip ->
                    if (clipIndex != 0) clip else clip.copy(
                        effects = effects,
                        speed = state.playbackSpeed,
                        volume = if (state.audioMuted) 0f else 1f,
                    )
                },
                muted = state.audioMuted,
            )
        }
        _state.update { it.copy(project = project.copy(tracks = tracks)) }
    }

    private fun makeAspect(target: AspectRatio): Effect = AspectCrop(
        startMicros = 0L,
        endMicros = Long.MAX_VALUE,
        target = target,
    )

    private fun makeZoom(point: NormalizedPoint, factor: Float): Effect = Zoom(
        startMicros = 0L,
        endMicros = Long.MAX_VALUE,
        focusPoint = point,
        factorKeyframes = listOf(FloatKeyframe(0L, factor, Easing.LINEAR)),
    )

    private fun makeFollowZoom(box: DetectedBox, factor: Float): Effect = Zoom(
        startMicros = 0L,
        endMicros = Long.MAX_VALUE,
        focusPoint = box.centerPoint(),
        factorKeyframes = listOf(
            FloatKeyframe(0L, factor.coerceAtLeast(box.recommendedZoomFactor()), Easing.LINEAR),
        ),
    )

    private fun makeFilter(preset: FilterPreset, intensity: Float): Effect = ColorFilter(
        startMicros = 0L,
        endMicros = Long.MAX_VALUE,
        preset = preset,
        intensity = intensity,
    )

    private fun makeText(text: String): Effect = TextEffect(
        startMicros = 0L,
        endMicros = Long.MAX_VALUE,
        text = text,
    )

    override fun onCleared() {
        Log.d(TAG, "onCleared")
        detector.close()
        engine.release()
        super.onCleared()
    }
}

private fun DetectedBox.centerPoint(): NormalizedPoint =
    NormalizedPoint(
        x = ((left + right) / 2f).coerceIn(0f, 1f),
        y = ((top + bottom) / 2f).coerceIn(0f, 1f),
    )

private fun DetectedBox.recommendedZoomFactor(): Float {
    val boxWidth = (right - left).coerceIn(0.05f, 1f)
    val boxHeight = (bottom - top).coerceIn(0.05f, 1f)
    val longestSide = maxOf(boxWidth, boxHeight)
    return (0.62f / longestSide).coerceIn(1.4f, 3.5f)
}
