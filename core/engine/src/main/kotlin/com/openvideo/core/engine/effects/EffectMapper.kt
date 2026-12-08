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
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.OverlaySettings
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.Brightness
import androidx.media3.effect.Contrast
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.RgbAdjustment
import androidx.media3.effect.SpeedChangeEffect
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
import kotlin.math.abs
import kotlin.math.roundToLong

@OptIn(UnstableApi::class)
object EffectMapper {

    fun map(effects: List<Effect>): List<Media3Effect> = effects.flatMap { e ->
        when (e) {
            is AspectCrop -> listOfNotNull(mapAspectCrop(e))
            is Zoom -> listOf(mapZoom(e))
            is ColorFilter -> mapColorFilter(e)
            is TextEffect -> listOf(mapText(e))
            is StickerEffect -> listOf(mapSticker(e))
            is SpeedRamp -> emptyList()
            else -> emptyList()
        }
    }

    fun mapForExport(
        effects: List<Effect>,
        outputDimensions: ExportDimensions? = null,
        frozenTimeMicros: Long? = null,
        includeAudio: Boolean = true,
        clipDurationMicros: Long? = null,
    ): MappedEffects {
        val audioProcessors = mutableListOf<AudioProcessor>()
        val videoEffects = mutableListOf<Media3Effect>()
        var exportEndMicros: Long? = null
        effects.forEach { effect ->
            when (effect) {
                is SpeedRamp -> {
                    val speed = KeyframeSpeedProvider(effect)
                    val duration = clipDurationMicros ?: Long.MAX_VALUE
                    val constantSpeed = speed.constantSpeedFor(duration)
                    if (!includeAudio || constantSpeed != null) {
                        videoEffects += SpeedChangeEffect(speed)
                        if (includeAudio && constantSpeed != null && constantSpeed != 1f) {
                            // Constant speed needs no audio-driven video timestamp callbacks.
                            audioProcessors += SonicAudioProcessor().apply {
                                setSpeed(constantSpeed)
                                setPitch(constantSpeed)
                            }
                            clipDurationMicros?.takeIf { effects.count { it is SpeedRamp } == 1 }?.let {
                                exportEndMicros = (it / constantSpeed.toDouble()).roundToLong()
                            }
                        }
                    } else {
                        val pair = TransformerEffects.createExperimentalSpeedChangingEffect(speed)
                        audioProcessors += pair.first
                        videoEffects += pair.second
                    }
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
                is Zoom -> {
                    val zoom = AnimatedZoomTransformation(effect)
                    videoEffects += if (frozenTimeMicros == null) zoom else object : MatrixTransformation {
                        override fun configure(inputWidth: Int, inputHeight: Int): Size = zoom.configure(inputWidth, inputHeight)
                        override fun getMatrix(presentationTimeUs: Long): Matrix = zoom.getMatrix(frozenTimeMicros)
                    }
                }
                is TextEffect -> videoEffects += mapText(effect, frozenTimeMicros)
                is StickerEffect -> videoEffects += mapSticker(effect, frozenTimeMicros)
                else -> videoEffects += map(listOf(effect))
            }
        }
        return MappedEffects(audioProcessors, videoEffects, exportEndMicros)
    }

    private fun mapAspectCrop(c: AspectCrop): Media3Effect? {
        val ratio = c.target.ratio ?: return null
        return Presentation.createForAspectRatio(ratio, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP)
    }

    private fun mapZoom(z: Zoom): Media3Effect {
        return AnimatedZoomTransformation(z)
    }

    private fun mapColorFilter(f: ColorFilter): List<Media3Effect> {
        val k = f.intensity.coerceIn(0f, 2f)
        val preset = presetProfile(f.preset).scaled(k)
        val manual = f.adjustments.clamped()
        val fade = (preset.fade + manual.fade).coerceIn(0f, 1f)
        val exposure = (preset.exposure + manual.exposure + fade * 0.07f).coerceIn(-1f, 1f)
        val contrast = (preset.contrast + manual.contrast - fade * 0.42f).coerceIn(-1f, 1f)
        val saturation = (preset.saturation + manual.saturation - fade * 0.24f).coerceIn(-1f, 1f)
        val temperature = (preset.temperature + manual.temperature).coerceIn(-1f, 1f)
        val tint = (preset.tint + manual.tint).coerceIn(-1f, 1f)

        return buildList {
            if (abs(exposure) > EFFECT_EPSILON) {
                add(Brightness(exposure * 0.35f))
            }
            if (abs(contrast) > EFFECT_EPSILON) {
                add(Contrast(contrast))
            }
            if (abs(temperature) > EFFECT_EPSILON || abs(tint) > EFFECT_EPSILON) {
                val redScale = 1f + temperature * 0.18f + tint * 0.07f
                val greenScale = 1f - tint * 0.14f
                val blueScale = 1f - temperature * 0.18f + tint * 0.07f
                add(
                    RgbAdjustment.Builder()
                        .setRedScale(redScale.coerceAtLeast(0f))
                        .setGreenScale(greenScale.coerceAtLeast(0f))
                        .setBlueScale(blueScale.coerceAtLeast(0f))
                        .build(),
                )
            }
            if (abs(saturation) > EFFECT_EPSILON) {
                add(
                    HslAdjustment.Builder()
                        .adjustSaturation(saturation * 100f)
                        .build(),
                )
            }
        }
    }

    private fun presetProfile(preset: FilterPreset): FilterProfile = when (preset) {
        FilterPreset.NONE -> FilterProfile()
        FilterPreset.NATURAL -> FilterProfile(contrast = 0.06f, saturation = 0.08f)
        FilterPreset.WARM -> FilterProfile(contrast = 0.05f, saturation = 0.08f, temperature = 0.35f)
        FilterPreset.COOL -> FilterProfile(contrast = 0.05f, saturation = 0.04f, temperature = -0.32f)
        FilterPreset.VIVID -> FilterProfile(exposure = 0.02f, contrast = 0.18f, saturation = 0.35f)
        FilterPreset.PORTRAIT -> FilterProfile(exposure = 0.04f, contrast = 0.02f, saturation = 0.05f, temperature = 0.16f, tint = 0.12f, fade = 0.06f)
        FilterPreset.LANDSCAPE -> FilterProfile(contrast = 0.16f, saturation = 0.28f, temperature = -0.05f)
        FilterPreset.NIGHT -> FilterProfile(exposure = 0.12f, contrast = 0.18f, saturation = 0.08f, temperature = -0.12f)
        FilterPreset.MONO -> FilterProfile(contrast = 0.18f, saturation = -1f)
        FilterPreset.VINTAGE -> FilterProfile(contrast = -0.04f, saturation = -0.22f, temperature = 0.32f, fade = 0.35f)
        FilterPreset.RETRO -> FilterProfile(contrast = 0.08f, saturation = -0.18f, temperature = 0.25f, tint = 0.08f, fade = 0.45f)
        FilterPreset.FADE -> FilterProfile(exposure = 0.08f, contrast = -0.10f, saturation = -0.25f, fade = 0.65f)
        FilterPreset.CINEMA -> FilterProfile(contrast = 0.24f, saturation = -0.08f, temperature = -0.08f, tint = 0.06f, fade = 0.08f)
        FilterPreset.GOLD -> FilterProfile(contrast = 0.12f, saturation = 0.16f, temperature = 0.48f, tint = 0.04f)
        FilterPreset.TEAL -> FilterProfile(contrast = 0.16f, saturation = 0.18f, temperature = -0.40f, tint = -0.10f)
        FilterPreset.ROSE -> FilterProfile(contrast = 0.08f, saturation = 0.12f, temperature = 0.12f, tint = 0.38f)
    }

    private data class FilterProfile(
        val exposure: Float = 0f,
        val contrast: Float = 0f,
        val saturation: Float = 0f,
        val temperature: Float = 0f,
        val tint: Float = 0f,
        val fade: Float = 0f,
    ) {
        fun scaled(factor: Float): FilterProfile = copy(
            exposure = exposure * factor,
            contrast = contrast * factor,
            saturation = saturation * factor,
            temperature = temperature * factor,
            tint = tint * factor,
            fade = fade * factor,
        )
    }

    private const val EFFECT_EPSILON = 0.0001f

    private fun mapText(t: TextEffect, frozenTimeMicros: Long? = null): Media3Effect {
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
                if ((frozenTimeMicros ?: presentationTimeUs) in t.startMicros..t.endMicros) {
                    spannable
                } else {
                    SpannableString("")
                }

            override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings = settings
        }
        return OverlayEffect(ImmutableList.of(overlay))
    }

    private fun mapSticker(s: StickerEffect, frozenTimeMicros: Long? = null): Media3Effect {
        val spannable = SpannableString(s.sticker).apply {
            setSpan(AbsoluteSizeSpan(s.sizeSp, true), 0, length, 0)
        }
        val settings = overlaySettingsFor(s.position)
        val overlay: TextureOverlay = object : TextOverlay() {
            override fun getText(presentationTimeUs: Long): SpannableString =
                if ((frozenTimeMicros ?: presentationTimeUs) in s.startMicros..s.endMicros) {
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
    val exportEndMicros: Long? = null,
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

    fun constantSpeedFor(durationMicros: Long): Float? =
        getSpeed(0L).takeIf {
            startMicros == 0L && endMicros >= durationMicros && getNextSpeedChangeTimeUs(0L) == C.TIME_UNSET
        }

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
