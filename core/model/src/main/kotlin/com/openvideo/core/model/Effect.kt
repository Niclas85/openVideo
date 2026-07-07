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
) : Effect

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
) : Effect

@Serializable
data class AspectCrop(
    override val id: String = UUID.randomUUID().toString(),
    override val startMicros: Long,
    override val endMicros: Long,
    val target: AspectRatio,
) : Effect

@Serializable
enum class FilterPreset { NONE, WARM, COOL, VINTAGE, MONO, VIVID, FADE }

@Serializable
enum class Easing { LINEAR, EASE_IN, EASE_OUT, EASE_IN_OUT }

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
