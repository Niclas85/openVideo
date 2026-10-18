package com.openvideo.core.engine.tracking

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.io.Closeable

object FrameGrabber {
    fun grab(context: Context, sourceUri: Uri, atMicros: Long): Bitmap? {
        return Session(context, sourceUri).use { it.grab(atMicros) }
    }

    /** One retriever per analysis, with bounded bitmap sizes for high-resolution sources. */
    class Session(context: Context, sourceUri: Uri, private val maxEdge: Int? = null) : Closeable {
        private val retriever = MediaMetadataRetriever()
        private val rotation: Int
        private val width: Int
        private val height: Int

        init {
            try {
                retriever.setDataSource(context, sourceUri)
                rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            } catch (error: Exception) {
                retriever.release()
                throw error
            }
        }

        fun grab(atMicros: Long): Bitmap? = try {
            val scale = maxEdge?.takeIf { width > 0 && height > 0 }
                ?.let { minOf(1f, it.toFloat() / maxOf(width, height)) }
            val frame = if (scale != null) {
                retriever.getScaledFrameAtTime(atMicros, MediaMetadataRetriever.OPTION_CLOSEST,
                    (width * scale).toInt().coerceAtLeast(1), (height * scale).toInt().coerceAtLeast(1))
            } else retriever.getFrameAtTime(atMicros, MediaMetadataRetriever.OPTION_CLOSEST)
                ?: retriever.getFrameAtTime(atMicros, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            frame?.rotateForDisplay(rotation)
        } catch (_: Exception) {
            null
        }

        override fun close() {
            retriever.release()
        }
    }
}

private fun Bitmap.rotateForDisplay(rotationDegrees: Int): Bitmap {
    val normalized = ((rotationDegrees % 360) + 360) % 360
    if (normalized == 0) return this
    val matrix = Matrix().apply { postRotate(normalized.toFloat()) }
    return Bitmap.createBitmap(this, 0, 0, width, height, matrix, true).also { rotated ->
        if (rotated !== this) recycle()
    }
}
