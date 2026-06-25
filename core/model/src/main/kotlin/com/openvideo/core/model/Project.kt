package com.openvideo.core.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class Project(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val canvas: Canvas = Canvas(),
    val tracks: List<Track> = emptyList(),
    val createdAtMillis: Long = System.currentTimeMillis(),
)

@Serializable
data class Canvas(
    val widthPx: Int = 1920,
    val heightPx: Int = 1080,
    val frameRate: Int = 30,
)
