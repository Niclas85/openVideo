package com.openvideo.core.engine

import android.media.MediaCodec
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.muxer.Muxer
import androidx.media3.transformer.DefaultMuxer
import java.nio.ByteBuffer

/** Ends AAC and video tracks at the edit boundary when the final sample is close enough. */
@OptIn(UnstableApi::class)
internal class TrimmedMp4Muxer private constructor(
    private val delegate: Muxer,
    private val endMicros: Long,
) : Muxer by delegate {
    private val trackEnds = mutableMapOf<Muxer.TrackToken, TrackEnd>()

    class Factory(
        private val endMicros: Long,
        private val delegate: Muxer.Factory = DefaultMuxer.Factory(),
    ) : Muxer.Factory by delegate {
        override fun create(path: String): Muxer = TrimmedMp4Muxer(delegate.create(path), endMicros)
    }

    override fun addTrack(format: Format): Muxer.TrackToken {
        val token = delegate.addTrack(format)
        if (MimeTypes.isVideo(format.sampleMimeType) || format.sampleMimeType == MimeTypes.AUDIO_AAC) {
            trackEnds[token] = TrackEnd(MimeTypes.isVideo(format.sampleMimeType))
        }
        return token
    }

    override fun writeSampleData(
        trackToken: Muxer.TrackToken,
        byteBuffer: ByteBuffer,
        bufferInfo: MediaCodec.BufferInfo,
    ) {
        val time = bufferInfo.presentationTimeUs
        val track = trackEnds[trackToken]
        if (track != null) {
            if (time >= endMicros && track.lastTimeMicros != null) {
                track.reachedEnd = true
                return
            }
            val lastTime = track.lastTimeMicros
            if (lastTime == null || time > lastTime) {
                track.previousTimeMicros = lastTime
                track.lastTimeMicros = time
            }
        }
        delegate.writeSampleData(trackToken, byteBuffer, bufferInfo)
    }

    override fun close() {
        try {
            for ((token, track) in trackEnds) {
                val lastTime = track.lastTimeMicros ?: continue
                val gap = endMicros - lastTime
                val sampleDuration = track.previousTimeMicros?.let { lastTime - it }
                // Only adjust the final sample near the cut. A source can end before the requested
                // position, and a large gap must never extend its final sample.
                val nearCut = sampleDuration != null && gap <= 2 * sampleDuration
                if (gap in 1..MAX_FINAL_SAMPLE_MICROS && (track.reachedEnd || track.isVideo || nearCut)) {
                    val end = MediaCodec.BufferInfo().apply {
                        set(0, 0, endMicros, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    }
                    delegate.writeSampleData(token, ByteBuffer.allocateDirect(0), end)
                }
            }
        } catch (error: Exception) {
            try {
                delegate.close()
            } catch (closeError: Exception) {
                error.addSuppressed(closeError)
            }
            throw error
        }
        delegate.close()
    }

    private class TrackEnd(val isVideo: Boolean) {
        var previousTimeMicros: Long? = null
        var lastTimeMicros: Long? = null
        var reachedEnd = false
    }

    private companion object {
        const val MAX_FINAL_SAMPLE_MICROS = 100_000L
    }
}
