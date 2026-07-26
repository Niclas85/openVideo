package com.openvideo.core.engine.effects

import android.graphics.Color
import android.graphics.Matrix
import android.text.SpannableString
import android.text.style.AbsoluteSizeSpan
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.graphics.Typeface
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.OverlaySettings
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbAdjustment
import androidx.media3.effect.RgbFilter
import androidx.media3.effect.TextOverlay
import androidx.media3.effect.TextureOverlay
import com.google.common.collect.ImmutableList
import com.openvideo.core.model.AspectCrop
import com.openvideo.core.model.AspectRatio
import com.openvideo.core.model.ColorFilter
import com.openvideo.core.model.Easing
import com.openvideo.core.model.Effect
import com.openvideo.core.model.FilterPreset
import com.openvideo.core.model.FloatKeyframe
import com.openvideo.core.model.NormalizedPoint
import com.openvideo.core.model.OverlayPosition
import com.openvideo.core.model.PointKeyframe
import com.openvideo.core.model.SpeedRamp
import com.openvideo.core.model.StickerEffect
import com.openvideo.core.model.TextEffect
import com.openvideo.core.model.TextFont
import com.openvideo.core.model.Zoom
import com.openvideo.core.engine.ExportDimensions
import androidx.media3.transformer.Effects as TransformerEffects
import androidx.media3.common.Effect as Media3Effect

@OptIn(UnstableApi::class)
object EffectMapper {

    fun map(effects: List<Effect>): List<Media3Effect> = effects.mapNotNull { e ->
        when (e) {
            is AspectCrop -> mapAspectCrop(e)
            is Zoom -> mapZoom(e)
            is ColorFilter -> mapColorFilter(e)
            is TextEffect -> mapText(e)
            is StickerEffect -> mapSticker(e)
            is SpeedRamp -> null
            else -> null
        }
    }

    fun mapForExport(
        effects: List<Effect>,
        outputDimensions: ExportDimensions? = null,
    ): MappedEffects {
        val audioProcessors = mutableListOf<AudioProcessor>()
        val videoEffects = mutableListOf<Media3Effect>()
        effects.forEach { effect ->
            when (effect) {
                is SpeedRamp -> {
                    val pair = TransformerEffects.createExperimentalSpeedChangingEffect(
                        KeyframeSpeedProvider(effect),
                    )
                    audioProcessors += pair.first
                    videoEffects += pair.second
                }
                is AspectCrop -> {
                    val presentation = outputDimensions?.let { size ->
                        Presentation.createForWidthAndHeight(
                            size.width,
                            size.height,
                            Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP,
                        )
                    } ?: mapAspectCrop(effect)
                    presentation?.let(videoEffects::add)
                }
                else -> map(listOf(effect)).firstOrNull()?.let(videoEffects::add)
            }
        }
        return MappedEffects(audioProcessors, videoEffects)
    }

    private fun mapAspectCrop(c: AspectCrop): Media3Effect? {
        val ratio = c.target.ratio ?: return null
        return Presentation.createForAspectRatio(ratio, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP)
    }

    private fun mapZoom(z: Zoom): Media3Effect {
        return AnimatedZoomTransformation(z)
    }

    private fun mapColorFilter(f: ColorFilter): Media3Effect {
        val k = f.intensity.coerceIn(0f, 2f)
        return when (f.preset) {
            FilterPreset.WARM -> RgbAdjustment.Builder()
                .setRedScale(1f + 0.50f * k)
                .setGreenScale(1f + 0.10f * k)
                .setBlueScale(1f - 0.30f * k)
                .build()
            FilterPreset.COOL -> RgbAdjustment.Builder()
                .setRedScale(1f - 0.30f * k)
                .setGreenScale(1f + 0.10f * k)
                .setBlueScale(1f + 0.50f * k)
                .build()
            FilterPreset.VIVID -> RgbAdjustment.Builder()
                .setRedScale(1f + 0.30f * k)
                .setGreenScale(1f + 0.25f * k)
                .setBlueScale(1f + 0.30f * k)
                .build()
            FilterPreset.MONO -> RgbFilter.createGrayscaleFilter()
            FilterPreset.FADE -> RgbAdjustment.Builder()
                .setRedScale(1f - 0.30f * k)
                .setGreenScale(1f - 0.30f * k)
                .setBlueScale(1f - 0.30f * k)
                .build()
            FilterPreset.VINTAGE -> RgbAdjustment.Builder()
                .setRedScale(1f + 0.35f * k)
                .setGreenScale(1f + 0.05f * k)
                .setBlueScale(1f - 0.35f * k)
                .build()
            FilterPreset.CINEMA -> RgbAdjustment.Builder()
                .setRedScale(1f + 0.10f * k)
                .setGreenScale(1f - 0.04f * k)
                .setBlueScale(1f + 0.22f * k)
                .build()
            FilterPreset.GOLD -> RgbAdjustment.Builder()
                .setRedScale(1f + 0.42f * k)
                .setGreenScale(1f + 0.20f * k)
                .setBlueScale(1f - 0.26f * k)
                .build()
            FilterPreset.TEAL -> RgbAdjustment.Builder()
                .setRedScale(1f - 0.22f * k)
                .setGreenScale(1f + 0.22f * k)
                .setBlueScale(1f + 0.34f * k)
                .build()
            FilterPreset.ROSE -> RgbAdjustment.Builder()
                .setRedScale(1f + 0.34f * k)
                .setGreenScale(1f - 0.08f * k)
                .setBlueScale(1f + 0.16f * k)
                .build()
            FilterPreset.NONE -> RgbAdjustment.Builder().build()
        }
    }

    private fun mapText(t: TextEffect): Media3Effect {
        val spannable = SpannableString(t.text).apply {
            setSpan(ForegroundColorSpan(Color.WHITE), 0, length, 0)
            setSpan(BackgroundColorSpan(Color.argb(150, 0, 0, 0)), 0, length, 0)
            setSpan(AbsoluteSizeSpan(t.sizeSp, true), 0, length, 0)
            when (t.font) {
                TextFont.BOLD -> setSpan(StyleSpan(Typeface.BOLD), 0, length, 0)
                TextFont.SERIF -> setSpan(TypefaceSpan("serif"), 0, length, 0)
                TextFont.MONO -> setSpan(TypefaceSpan("monospace"), 0, length, 0)
            }
        }
        val settings = overlaySettingsFor(t.position)
        val overlay: TextureOverlay = object : TextOverlay() {
            override fun getText(presentationTimeUs: Long): SpannableString =
                if (presentationTimeUs in t.startMicros..t.endMicros) {
                    spannable
                } else {
                    SpannableString("")
                }

            override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings = settings
        }
        return OverlayEffect(ImmutableList.of(overlay))
    }

    private fun mapSticker(s: StickerEffect): Media3Effect {
        val spannable = SpannableString(s.sticker).apply {
            setSpan(AbsoluteSizeSpan(s.sizeSp, true), 0, length, 0)
        }
        val settings = overlaySettingsFor(s.position)
        val overlay: TextureOverlay = object : TextOverlay() {
            override fun getText(presentationTimeUs: Long): SpannableString =
                if (presentationTimeUs in s.startMicros..s.endMicros) {
                    spannable
                } else {
                    SpannableString("")
                }

            override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings = settings
        }
        return OverlayEffect(ImmutableList.of(overlay))
    }

    private fun overlaySettingsFor(position: OverlayPosition): OverlaySettings {
        val (backgroundX, backgroundY) = when (position) {
            OverlayPosition.TOP -> 0f to 0.82f
            OverlayPosition.CENTER -> 0f to 0f
            OverlayPosition.BOTTOM -> 0f to -0.82f
            OverlayPosition.TOP_LEFT -> -0.82f to 0.82f
            OverlayPosition.TOP_RIGHT -> 0.82f to 0.82f
        }
        val (overlayX, overlayY) = when (position) {
            OverlayPosition.TOP -> 0f to 1f
            OverlayPosition.CENTER -> 0f to 0f
            OverlayPosition.BOTTOM -> 0f to -1f
            OverlayPosition.TOP_LEFT -> -1f to 1f
            OverlayPosition.TOP_RIGHT -> 1f to 1f
        }
        return OverlaySettings.Builder()
            .setBackgroundFrameAnchor(backgroundX, backgroundY)
            .setOverlayFrameAnchor(overlayX, overlayY)
            .build()
    }
}

@OptIn(UnstableApi::class)
data class MappedEffects(
    val audioProcessors: List<AudioProcessor>,
    val videoEffects: List<Media3Effect>,
)

@OptIn(UnstableApi::class)
private class AnimatedZoomTransformation(
    zoom: Zoom,
) : MatrixTransformation {
    private val startMicros = zoom.startMicros
    private val endMicros = zoom.endMicros
    private val fallbackFocus = zoom.focusPoint
    private val keyframes = zoom.factorKeyframes
        .ifEmpty { listOf(FloatKeyframe(0L, 2f, Easing.EASE_OUT)) }
        .sortedBy { it.timeMicros }
    private val focusKeyframes = zoom.focusKeyframes
        .ifEmpty { listOf(PointKeyframe(0L, fallbackFocus, Easing.EASE_OUT)) }
        .sortedBy { it.timeMicros }

    override fun configure(inputWidth: Int, inputHeight: Int): Size =
        Size(inputWidth, inputHeight)

    override fun getMatrix(presentationTimeUs: Long): Matrix {
        if (presentationTimeUs !in startMicros..endMicros) return Matrix()
        val progress = zoomProgressAt(presentationTimeUs)
        val factor = zoomFactorAt(presentationTimeUs).coerceIn(1f, 5f)
        if (factor <= 1.001f) return Matrix()

        val focus = focusAt(presentationTimeUs)
        val focusX = focus.x.coerceIn(0f, 1f) * 2f - 1f
        val focusY = 1f - 2f * focus.y.coerceIn(0f, 1f)
        val half = 1f / factor
        val centerX = (focusX * progress).coerceIn(-1f + half, 1f - half)
        val centerY = (focusY * progress).coerceIn(-1f + half, 1f - half)
        return Matrix().apply {
            postTranslate(-centerX, -centerY)
            postScale(factor, factor)
        }
    }

    private fun zoomFactorAt(timeMicros: Long): Float {
        if (keyframes.size == 1) return keyframes.first().value
        val first = keyframes.first()
        if (timeMicros <= first.timeMicros) return first.value
        for (i in 1 until keyframes.size) {
            val from = keyframes[i - 1]
            val to = keyframes[i]
            if (timeMicros <= to.timeMicros) {
                val span = (to.timeMicros - from.timeMicros).coerceAtLeast(1L).toFloat()
                val raw = ((timeMicros - from.timeMicros) / span).coerceIn(0f, 1f)
                val eased = applyEasing(raw, to.easing)
                return from.value + (to.value - from.value) * eased
            }
        }
        return keyframes.last().value
    }

    private fun focusAt(timeMicros: Long): NormalizedPoint {
        if (focusKeyframes.size == 1) return focusKeyframes.first().point
        val first = focusKeyframes.first()
        if (timeMicros <= first.timeMicros) return first.point
        for (i in 1 until focusKeyframes.size) {
            val from = focusKeyframes[i - 1]
            val to = focusKeyframes[i]
            if (timeMicros <= to.timeMicros) {
                val span = (to.timeMicros - from.timeMicros).coerceAtLeast(1L).toFloat()
                val raw = ((timeMicros - from.timeMicros) / span).coerceIn(0f, 1f)
                val eased = applyEasing(raw, to.easing)
                return NormalizedPoint(
                    x = (from.point.x + (to.point.x - from.point.x) * eased).coerceIn(0f, 1f),
                    y = (from.point.y + (to.point.y - from.point.y) * eased).coerceIn(0f, 1f),
                )
            }
        }
        return focusKeyframes.last().point
    }

    private fun zoomProgressAt(timeMicros: Long): Float {
        if (keyframes.size == 1) return 1f
        val first = keyframes.first()
        val last = keyframes.last()
        val span = (last.timeMicros - first.timeMicros).coerceAtLeast(1L).toFloat()
        val raw = ((timeMicros - first.timeMicros) / span).coerceIn(0f, 1f)
        return applyEasing(raw, last.easing)
    }

    private fun applyEasing(value: Float, easing: Easing): Float =
        when (easing) {
            Easing.LINEAR -> value
            Easing.EASE_IN -> value * value
            Easing.EASE_OUT -> 1f - (1f - value) * (1f - value)
            Easing.EASE_IN_OUT -> if (value < 0.5f) {
                2f * value * value
            } else {
                1f - ((-2f * value + 2f) * (-2f * value + 2f) / 2f)
            }
        }
}

@OptIn(UnstableApi::class)
private class KeyframeSpeedProvider(
    speedRamp: SpeedRamp,
) : SpeedProvider {
    private val startMicros = speedRamp.startMicros.coerceAtLeast(0L)
    private val endMicros = speedRamp.endMicros
    private val keyframes = speedRamp.factorKeyframes
        .ifEmpty { listOf(FloatKeyframe(startMicros, 1f, Easing.LINEAR)) }
        .sortedBy { it.timeMicros }

    override fun getSpeed(timeUs: Long): Float {
        if (timeUs < startMicros || timeUs > endMicros) return 1f
        return speedAt(timeUs).coerceIn(0.25f, 4f)
    }

    override fun getNextSpeedChangeTimeUs(timeUs: Long): Long {
        if (timeUs < startMicros) return startMicros
        if (timeUs >= endMicros || keyframes.size <= 1) return C.TIME_UNSET
        val next = keyframes.firstOrNull { it.timeMicros > timeUs }?.timeMicros ?: return C.TIME_UNSET
        return minOf(next, timeUs + SPEED_PROVIDER_STEP_MICROS, endMicros)
    }

    private fun speedAt(timeMicros: Long): Float {
        if (keyframes.size == 1) return keyframes.first().value
        val first = keyframes.first()
        if (timeMicros <= first.timeMicros) return first.value
        for (i in 1 until keyframes.size) {
            val from = keyframes[i - 1]
            val to = keyframes[i]
            if (timeMicros <= to.timeMicros) {
                val span = (to.timeMicros - from.timeMicros).coerceAtLeast(1L).toFloat()
                val raw = ((timeMicros - from.timeMicros) / span).coerceIn(0f, 1f)
                val eased = applySpeedEasing(raw, to.easing)
                return from.value + (to.value - from.value) * eased
            }
        }
        return keyframes.last().value
    }
}

private const val SPEED_PROVIDER_STEP_MICROS = 33_333L

private fun applySpeedEasing(value: Float, easing: Easing): Float =
    when (easing) {
        Easing.LINEAR -> value
        Easing.EASE_IN -> value * value
        Easing.EASE_OUT -> 1f - (1f - value) * (1f - value)
        Easing.EASE_IN_OUT -> if (value < 0.5f) {
            2f * value * value
        } else {
            1f - ((-2f * value + 2f) * (-2f * value + 2f) / 2f)
        }
    }
