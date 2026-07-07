package com.openvideo.core.model

import kotlinx.serialization.Serializable

@Serializable
data class FloatKeyframe(
    val timeMicros: Long,
    val value: Float,
    val easing: Easing = Easing.EASE_IN_OUT,
)

@Serializable
data class PointKeyframe(
    val timeMicros: Long,
    val point: NormalizedPoint,
    val easing: Easing = Easing.EASE_IN_OUT,
)

@Serializable
data class NormalizedPoint(val x: Float, val y: Float) {
    init {
        require(x in 0f..1f) { "x must be in [0,1], was $x" }
        require(y in 0f..1f) { "y must be in [0,1], was $y" }
    }
}
