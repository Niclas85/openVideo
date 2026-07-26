package com.openvideo.core.engine

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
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
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@OptIn(UnstableApi::class)
class Exporter(private val context: Context) {

    suspend fun export(
        project: Project,
        outputPath: String,
        removeAudio: Boolean = false,
    ): ExportResult = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { cont ->
            val editedItems = project.tracks
                .filter { it.kind == TrackKind.VIDEO }
                .flatMap { track -> track.clips.map { clip -> track to clip } }
                .sortedBy { (_, clip) -> clip.timelineStartMicros }
                .map { (track, clip) ->
                    val outputDimensions = clip.effects
                        .filterIsInstance<AspectCrop>()
                        .lastOrNull()
                        ?.target
                        ?.let(project.canvas::exportDimensionsFor)
                    val mappedEffects = EffectMapper.mapForExport(
                        clip.effectsForExport(),
                        outputDimensions = outputDimensions,
                    )
                    val shouldRemoveAudio = removeAudio ||
                        track.muted ||
                        clip.volume <= 0f ||
                        clip.effects.any { it is AudioMute }
                    val mediaItem = MediaItem.Builder()
                        .setUri(clip.sourceUri)
                        .setClipStartPositionMs((clip.sourceInMicros / 1_000L).coerceAtLeast(0L))
                        .apply {
                            if (clip.sourceOutMicros > clip.sourceInMicros) {
                                setClipEndPositionMs(clip.sourceOutMicros / 1_000L)
                            }
                        }
                        .build()
                    EditedMediaItem.Builder(mediaItem)
                        .setRemoveAudio(shouldRemoveAudio)
                        .setEffects(
                            Effects(
                                mappedEffects.audioProcessors,
                                mappedEffects.videoEffects,
                            ),
                        )
                        .build()
                }

            require(editedItems.isNotEmpty()) { "No clips to export" }

            val sequence = EditedMediaItemSequence.Builder(editedItems).build()
            val composition = Composition.Builder(sequence).build()

            val transformer = Transformer.Builder(context)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        cont.resume(exportResult)
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException,
                    ) {
                        cont.resumeWithException(exportException)
                    }
                })
                .build()

            transformer.start(composition, outputPath)
            cont.invokeOnCancellation { transformer.cancel() }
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
