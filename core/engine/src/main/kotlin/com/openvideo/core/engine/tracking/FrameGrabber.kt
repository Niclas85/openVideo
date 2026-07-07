package com.openvideo.core.engine.tracking

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.net.Uri

object FrameGrabber {
    fun grab(context: Context, sourceUri: Uri, atMicros: Long): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, sourceUri)
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull()
                ?: 0
            val frame = retriever.getFrameAtTime(atMicros, MediaMetadataRetriever.OPTION_CLOSEST)
                ?: retriever.getFrameAtTime(atMicros, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            frame?.rotateForDisplay(rotation)
        } catch (_: Throwable) {
            null
        } finally {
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
