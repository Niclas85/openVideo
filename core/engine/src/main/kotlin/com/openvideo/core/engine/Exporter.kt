package com.openvideo.core.engine

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.ProgressHolder
import com.openvideo.core.engine.tracking.FrameGrabber
import com.openvideo.core.engine.effects.EffectMapper
import com.openvideo.core.model.AudioMute
import com.openvideo.core.model.AspectCrop
import com.openvideo.core.model.Clip
import com.openvideo.core.model.Easing
import com.openvideo.core.model.FloatKeyframe
import com.openvideo.core.model.Project
import com.openvideo.core.model.SpeedRamp
import com.openvideo.core.model.TrackKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@OptIn(UnstableApi::class)
class Exporter(private val context: Context) {

    suspend fun export(
        project: Project,
        outputPath: String,
        removeAudio: Boolean = false,
        onProgress: (Int?) -> Unit = {},
    ): ExportResult = withContext(Dispatchers.Main) {
        val output = File(outputPath)
        val clips = project.tracks
            .filter { it.kind == TrackKind.VIDEO }
            .flatMap { track -> track.clips.map { clip -> track to clip } }
            .sortedBy { (_, clip) -> clip.timelineStartMicros }
        val items = withContext(Dispatchers.IO) {
            clips.map { (track, clip) ->
                val effects = clip.effectsForExport()
                val shouldRemoveAudio = removeAudio || track.muted || clip.volume <= 0f ||
                    effects.any { it is AudioMute } ||
                    (effects.any { it is SpeedRamp } && !sourceHasAudio(Uri.parse(clip.sourceUri)))
                Triple(clip, effects, shouldRemoveAudio)
            }
        }
        suspend fun renderExport(videoMimeType: String? = null): ExportResult {
            var exportEndMicros: Long? = null
            val editedItems = items.map { (clip, effects, shouldRemoveAudio) ->
                val outputDimensions = clip.effects.filterIsInstance<AspectCrop>().lastOrNull()
                    ?.target?.let(project.canvas::exportDimensionsFor)
                val startMs = (clip.sourceInMicros / 1_000L).coerceAtLeast(0L)
                val endMs = (clip.sourceOutMicros / 1_000L).takeIf { it > startMs }
                val mappedEffects = EffectMapper.mapForExport(
                    effects,
                    outputDimensions = outputDimensions,
                    includeAudio = !shouldRemoveAudio,
                    clipDurationMicros = endMs?.let { (it - startMs) * 1_000L },
                )
                if (items.size == 1) exportEndMicros = mappedEffects.exportEndMicros
                val clipping = MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(startMs)
                    .apply { endMs?.let(::setEndPositionMs) }
                    .build()
                val mediaItem = MediaItem.Builder()
                    .setUri(clip.sourceUri)
                    .setClippingConfiguration(clipping)
                    .build()
                EditedMediaItem.Builder(mediaItem)
                    .setRemoveAudio(shouldRemoveAudio)
                    .setEffects(Effects(mappedEffects.audioProcessors, mappedEffects.videoEffects))
                    .build()
            }
            return render(editedItems, outputPath, onProgress, videoMimeType, exportEndMicros)
        }

        try {
            val result = try {
                renderExport()
            } catch (error: ExportException) {
                if (error.errorCode != ExportException.ERROR_CODE_MUXING_TIMEOUT) throw error
                coroutineContext.ensureActive()
                Log.w("OpenVideoExport", "Export stalled; retrying once with H.264 requested", error)
                withContext(Dispatchers.IO) {
                    check(!output.exists() || output.delete()) {
                        "Die unvollständige Exportdatei konnte nicht ersetzt werden."
                    }
                }
                onProgress(null)
                try {
                    // Media3 audio processors and effects are stateful; create a fresh graph.
                    renderExport(videoMimeType = MimeTypes.VIDEO_H264)
                } catch (retryError: ExportException) {
                    retryError.addSuppressed(error)
                    if (retryError.errorCode == ExportException.ERROR_CODE_MUXING_TIMEOUT) {
                        throw IllegalStateException(
                            "Der Videoexport ist stehen geblieben. Deine Bearbeitung ist weiterhin geöffnet.",
                            retryError,
                        )
                    }
                    throw retryError
                }
            }
            check(result.videoFrameCount > 0 && output.length() > 0) {
                "Der Export hat kein abspielbares Video erzeugt."
            }
            result
        } catch (error: Throwable) {
            output.delete()
            throw error
        }
    }

    private fun sourceHasAudio(uri: Uri): Boolean {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
        } catch (_: RuntimeException) {
            // Let Transformer diagnose invalid or unreadable inputs.
            true
        } finally {
            retriever.release()
        }
    }

    /** Freeze the same effect pipeline used for video export at the selected clip-local time. */
    suspend fun exportFrame(project: Project, timeMicros: Long, output: File) {
        val clip = project.tracks.first { it.kind == TrackKind.VIDEO }.clips.first()
        val workspace = java.nio.file.Files.createTempDirectory(context.cacheDir.toPath(), "frame-render-").toFile()
        val input = File(workspace, "input.png")
        val rendered = File(workspace, "rendered.mp4")
        try {
            withContext(Dispatchers.IO) {
                // Allocate and release in the same context: cancellation during the return
                // from withContext must not orphan a full-resolution bitmap.
                val frame = FrameGrabber.grab(context, Uri.parse(clip.sourceUri), clip.sourceInMicros + timeMicros)
                    ?: error("Frame konnte nicht gelesen werden")
                try {
                    input.outputStream().use { check(frame.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                } finally { frame.recycle() }
            }
            val dimensions = clip.effects.filterIsInstance<AspectCrop>().lastOrNull()
                ?.target?.let(project.canvas::exportDimensionsFor)
            val mapped = EffectMapper.mapForExport(clip.effects.filterNot { it is SpeedRamp },
                outputDimensions = dimensions, frozenTimeMicros = timeMicros)
            val item = EditedMediaItem.Builder(MediaItem.Builder().setUri(Uri.fromFile(input))
                .setImageDurationMs(200).build())
                .setFrameRate(30).setRemoveAudio(true)
                .setEffects(Effects(emptyList(), mapped.videoEffects)).build()
            withContext(Dispatchers.Main) { render(listOf(item), rendered.absolutePath) }
            withContext(Dispatchers.IO) {
                val result = FrameGrabber.grab(context, Uri.fromFile(rendered), 0L)
                    ?: error("Bearbeitetes Frame konnte nicht gelesen werden")
                try {
                    output.outputStream().use { check(result.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                } finally { result.recycle() }
            }
        } finally {
            input.delete()
            rendered.delete()
            workspace.delete()
        }
    }

    private suspend fun render(
        items: List<EditedMediaItem>,
        outputPath: String,
        onProgress: (Int?) -> Unit = {},
        videoMimeType: String? = null,
        exportEndMicros: Long? = null,
    ): ExportResult = suspendCancellableCoroutine { cont ->
            require(items.isNotEmpty()) { "No clips to export" }
            val sequence = EditedMediaItemSequence.Builder(items).build()
            val composition = Composition.Builder(sequence).build()
            val handler = Handler(Looper.getMainLooper())
            var poll: Runnable? = null

            val transformer = Transformer.Builder(context)
                .apply {
                    videoMimeType?.let(::setVideoMimeType)
                    exportEndMicros?.let { setMuxerFactory(TrimmedMp4Muxer.Factory(it)) }
                }
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        poll?.let(handler::removeCallbacks)
                        if (cont.isActive) cont.resume(exportResult)
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException,
                    ) {
                        poll?.let(handler::removeCallbacks)
                        if (cont.isActive) cont.resumeWithException(exportException)
                    }
                })
                .build()

            transformer.start(composition, outputPath)
            poll = object : Runnable {
                override fun run() {
                    if (!cont.isActive) return
                    val progress = ProgressHolder()
                    val available = transformer.getProgress(progress) == Transformer.PROGRESS_STATE_AVAILABLE
                    onProgress(if (available) progress.progress else null)
                    handler.postDelayed(this, 300L)
                }
            }
            handler.post(poll!!)
            cont.invokeOnCancellation {
                poll?.let(handler::removeCallbacks)
                if (Looper.myLooper() == handler.looper) transformer.cancel()
                else handler.post { transformer.cancel() }
            }
    }
}

internal fun Clip.effectsForExport() =
    if (effects.any { it is SpeedRamp } || kotlin.math.abs(speed - 1f) < 0.001f) {
        effects
    } else {
        effects + SpeedRamp(
            startMicros = 0L,
            endMicros = sourceDurationMicros.takeIf { it > 0L } ?: Long.MAX_VALUE,
            factorKeyframes = listOf(
                FloatKeyframe(
                    timeMicros = 0L,
                    value = speed.coerceIn(0.25f, 4f),
                    easing = Easing.LINEAR,
                ),
            ),
        )
    }
