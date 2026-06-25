package com.openvideo.core.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class Track(
    val id: String = UUID.randomUUID().toString(),
    val kind: TrackKind,
    val clips: List<Clip> = emptyList(),
    val muted: Boolean = false,
)

@Serializable
enum class TrackKind { VIDEO, AUDIO, OVERLAY }
