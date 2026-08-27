package com.openvideo.core.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
sealed interface Effect {
    val id: String
    val startMicros: Long
    val endMicros: Long
}

@Serializable
data class Zoom(
    override val id: String = UUID.randomUUID().toString(),
    override val startMicros: Long,
    override val endMicros: Long,
    val focusPoint: NormalizedPoint,
    val factorKeyframes: List<FloatKeyframe>,
    val focusKeyframes: List<PointKeyframe> = emptyList(),
    val easing: Easing = Easing.EASE_IN_OUT,
) : Effect

@Serializable
data class TrackFollow(
    override val id: String = UUID.randomUUID().toString(),
    override val startMicros: Long,
    override val endMicros: Long,
    val initialTarget: NormalizedPoint,
    val zoomFactor: Float = 1.5f,
    val smoothing: Float = 0.4f,
) : Effect

@Serializable
data class ColorFilter(
    override val id: String = UUID.randomUUID().toString(),
    override val startMicros: Long,
    override val endMicros: Long,
    val preset: FilterPreset,
    val intensity: Float = 1f,
    val adjustments: ColorAdjustments = ColorAdjustments(),
) : Effect

@Serializable
data class ColorAdjustments(
    val exposure: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
    val temperature: Float = 0f,
    val tint: Float = 0f,
    val fade: Float = 0f,
) {
    val isNeutral: Boolean
        get() = exposure == 0f &&
            contrast == 0f &&
            saturation == 0f &&
            temperature == 0f &&
            tint == 0f &&
            fade == 0f

    fun clamped(): ColorAdjustments = copy(
        exposure = exposure.coerceIn(-1f, 1f),
        contrast = contrast.coerceIn(-1f, 1f),
        saturation = saturation.coerceIn(-1f, 1f),
        temperature = temperature.coerceIn(-1f, 1f),
        tint = tint.coerceIn(-1f, 1f),
        fade = fade.coerceIn(0f, 1f),
    )
}

@Serializable
data class SpeedRamp(
    override val id: String = UUID.randomUUID().toString(),
    override val startMicros: Long,
    override val endMicros: Long,
    val factorKeyframes: List<FloatKeyframe>,
    val preservePitch: Boolean = true,
) : Effect

@Serializable
data class AudioMute(
    override val id: String = UUID.randomUUID().toString(),
    override val startMicros: Long,
    override val endMicros: Long,
) : Effect

@Serializable
data class TextEffect(
    override val id: String = UUID.randomUUID().toString(),
    override val startMicros: Long,
    override val endMicros: Long,
    val text: String,
    val sizeSp: Int = 48,
    val position: OverlayPosition = OverlayPosition.BOTTOM,
    val font: TextFont = TextFont.BOLD,
) : Effect

@Serializable
data class StickerEffect(
    override val id: String = UUID.randomUUID().toString(),
    override val startMicros: Long,
    override val endMicros: Long,
    val sticker: String,
    val sizeSp: Int = 72,
    val position: OverlayPosition = OverlayPosition.TOP_RIGHT,
) : Effect

@Serializable
data class AspectCrop(
    override val id: String = UUID.randomUUID().toString(),
    override val startMicros: Long,
    override val endMicros: Long,
    val target: AspectRatio,
) : Effect

@Serializable
enum class FilterPreset {
    NONE,
    NATURAL,
    WARM,
    COOL,
    VIVID,
    PORTRAIT,
    LANDSCAPE,
    NIGHT,
    MONO,
    VINTAGE,
    RETRO,
    FADE,
    CINEMA,
    GOLD,
    TEAL,
    ROSE,
}

@Serializable
enum class Easing { LINEAR, EASE_IN, EASE_OUT, EASE_IN_OUT }

@Serializable
enum class OverlayPosition(val displayName: String) {
    TOP("Oben"),
    CENTER("Mitte"),
    BOTTOM("Unten"),
    TOP_LEFT("Oben links"),
    TOP_RIGHT("Oben rechts"),
}

@Serializable
enum class TextFont(val displayName: String) {
    BOLD("Bold"),
    SERIF("Serif"),
    MONO("Mono"),
}

@Serializable
enum class AspectRatio(val displayName: String, val ratio: Float?) {
    ORIGINAL("Original", null),
    RATIO_16_9("16:9", 16f / 9f),
    RATIO_9_16("9:16", 9f / 16f),
    RATIO_1_1("1:1", 1f),
    RATIO_4_3("4:3", 4f / 3f),
    RATIO_3_4("3:4", 3f / 4f),
    RATIO_21_9("21:9", 21f / 9f),
}

fun Effect.shiftedBy(deltaMicros: Long): Effect {
    fun t(value: Long): Long =
        if (value == Long.MAX_VALUE) Long.MAX_VALUE else (value + deltaMicros).coerceAtLeast(0L)
    fun FloatKeyframe.shifted(): FloatKeyframe = copy(timeMicros = t(timeMicros))
    fun PointKeyframe.shifted(): PointKeyframe = copy(timeMicros = t(timeMicros))
    return when (this) {
        is Zoom -> copy(
            startMicros = t(startMicros),
            endMicros = t(endMicros),
            factorKeyframes = factorKeyframes.map { it.shifted() },
            focusKeyframes = focusKeyframes.map { it.shifted() },
        )
        is TrackFollow -> copy(startMicros = t(startMicros), endMicros = t(endMicros))
        is ColorFilter -> copy(startMicros = t(startMicros), endMicros = t(endMicros))
        is SpeedRamp -> copy(
            startMicros = t(startMicros),
            endMicros = t(endMicros),
            factorKeyframes = factorKeyframes.map { it.shifted() },
        )
        is AudioMute -> copy(startMicros = t(startMicros), endMicros = t(endMicros))
        is TextEffect -> copy(startMicros = t(startMicros), endMicros = t(endMicros))
        is StickerEffect -> copy(startMicros = t(startMicros), endMicros = t(endMicros))
        is AspectCrop -> copy(startMicros = t(startMicros), endMicros = t(endMicros))
    }
}

fun List<Effect>.shiftedBy(deltaMicros: Long): List<Effect> =
    if (deltaMicros == 0L) this else map { it.shiftedBy(deltaMicros) }
