package com.openvideo.core.engine.tracking

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri

object FrameGrabber {
    fun grab(context: Context, sourceUri: Uri, atMicros: Long): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, sourceUri)
            retriever.getFrameAtTime(atMicros, MediaMetadataRetriever.OPTION_CLOSEST)
                ?: retriever.getFrameAtTime(atMicros, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        } catch (_: Throwable) {
            null
        } finally {
            retriever.release()
        }
    }
}
