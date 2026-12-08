package com.openvideo.app

import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import com.openvideo.core.engine.Exporter
import com.openvideo.core.model.Canvas
import com.openvideo.core.model.Clip
import com.openvideo.core.model.ColorFilter
import com.openvideo.core.model.FilterPreset
import com.openvideo.core.model.Project
import com.openvideo.core.model.Track
import com.openvideo.core.model.TrackKind
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

class VideoExportTest {
    @Test fun hevcWithTrimFilterSpeedAndAudio() = exportAndCheck(
        asset = "hevc_audio_export.mp4",
        muted = false,
        expectAudio = true,
    )

    @Test fun hevcWithTrimFilterSpeedAndMutedAudio() = exportAndCheck(
        asset = "hevc_audio_export.mp4",
        muted = true,
        expectAudio = false,
    )

    @Test fun videoWithoutAudioCanChangeSpeed() = exportAndCheck(
        asset = "people_sample.mp4",
        muted = false,
        expectAudio = false,
    )

    @Test fun longHevcExportEndsAudioAndVideoTogether() = exportAndCheck(
        asset = "hevc_1080p_audio_export.mp4",
        muted = false,
        expectAudio = true,
        endMicros = 44_000_000,
        expectedDurationMicros = 29_000_000,
        maxTrackDifferenceMicros = 25_000,
        timeoutMillis = 120_000,
    )

    private fun exportAndCheck(
        asset: String,
        muted: Boolean,
        expectAudio: Boolean,
        endMicros: Long = 3_500_000,
        expectedDurationMicros: Long = 2_000_000,
        maxTrackDifferenceMicros: Long? = null,
        timeoutMillis: Long = 35_000,
    ): Unit = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val source = File.createTempFile("export-source-", ".mp4", context.cacheDir)
        val output = File.createTempFile("export-result-", ".mp4", context.cacheDir)
        try {
            instrumentation.context.assets.open(asset).use { input ->
                source.outputStream().use(input::copyTo)
            }
            val clip = Clip(
                sourceUri = Uri.fromFile(source).toString(),
                sourceInMicros = 500_000,
                sourceOutMicros = endMicros,
                timelineStartMicros = 0,
                speed = 1.5f,
                effects = listOf(ColorFilter(startMicros = 0, endMicros = Long.MAX_VALUE, preset = FilterPreset.MONO)),
            )
            val project = Project(
                name = "Video export regression",
                canvas = Canvas(640, 360),
                tracks = listOf(Track(kind = TrackKind.VIDEO, clips = listOf(clip))),
            )
            withTimeout(timeoutMillis) { Exporter(context).export(project, output.absolutePath, muted) }
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(output.absolutePath)
                val tracks = (0 until extractor.trackCount).map(extractor::getTrackFormat)
                val video = tracks.single { it.getString(MediaFormat.KEY_MIME)!!.startsWith("video/") }
                val audio = tracks.filter { it.getString(MediaFormat.KEY_MIME)!!.startsWith("audio/") }
                assertEquals(if (expectAudio) 1 else 0, audio.size)
                for (format in listOf(video) + audio) {
                    val duration = format.getLong(MediaFormat.KEY_DURATION)
                    assertTrue("Expected about $expectedDurationMicros µs after trim and speed change, got $duration µs",
                        abs(duration - expectedDurationMicros) <= 150_000)
                }
                maxTrackDifferenceMicros?.let { tolerance ->
                    val videoDuration = video.getLong(MediaFormat.KEY_DURATION)
                    val audioDuration = audio.single().getLong(MediaFormat.KEY_DURATION)
                    assertTrue("Audio and video lengths differ: $audioDuration vs $videoDuration µs",
                        abs(videoDuration - audioDuration) <= tolerance)
                }
            } finally {
                extractor.release()
            }
        } finally {
            source.delete()
            output.delete()
        }
    }
}
