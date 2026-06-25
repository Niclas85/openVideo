package com.openvideo.core.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class Clip(
    val id: String = UUID.randomUUID().toString(),
    val sourceUri: String,
    val sourceInMicros: Long,
    val sourceOutMicros: Long,
    val timelineStartMicros: Long,
    val speed: Float = 1f,
    val volume: Float = 1f,
    val effects: List<Effect> = emptyList(),
) {
    val sourceDurationMicros: Long get() = sourceOutMicros - sourceInMicros
    val timelineDurationMicros: Long get() = (sourceDurationMicros / speed).toLong()
    val timelineEndMicros: Long get() = timelineStartMicros + timelineDurationMicros
}
