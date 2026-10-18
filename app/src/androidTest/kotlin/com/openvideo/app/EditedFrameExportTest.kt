package com.openvideo.app

import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import com.openvideo.core.engine.Exporter
import com.openvideo.core.model.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class EditedFrameExportTest {
    @Test fun frameExportAppliesFormatAndMonochromeFilter() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val source = File(context.cacheDir, "frame-regression-source.mp4")
        instrumentation.context.assets.open("people_sample.mp4").use { input -> source.outputStream().use(input::copyTo) }
        val output = File(context.cacheDir, "frame-regression-output.png")
        val project = Project(name = "Frame regression", canvas = Canvas(480, 480), tracks = listOf(
            Track(kind = TrackKind.VIDEO, clips = listOf(Clip(sourceUri = Uri.fromFile(source).toString(),
                sourceInMicros = 0, sourceOutMicros = 2_000_000, timelineStartMicros = 0,
                effects = listOf(AspectCrop(startMicros = 0, endMicros = Long.MAX_VALUE, target = AspectRatio.RATIO_1_1),
                    ColorFilter(startMicros = 0, endMicros = Long.MAX_VALUE, preset = FilterPreset.MONO)))))))
        try {
            Exporter(context).exportFrame(project, 1_000_000, output)
            val bitmap = requireNotNull(BitmapFactory.decodeFile(output.absolutePath))
            try {
                assertEquals(480, bitmap.width)
                assertEquals(480, bitmap.height)
                var differences = 0L
                for (y in 0 until bitmap.height step 20) for (x in 0 until bitmap.width step 20) {
                    val pixel = bitmap.getPixel(x, y)
                    differences += kotlin.math.abs(Color.red(pixel) - Color.green(pixel)) + kotlin.math.abs(Color.green(pixel) - Color.blue(pixel))
                }
                assertTrue("Export must contain monochrome pixels", differences < 24 * 24 * 12)
            } finally { bitmap.recycle() }
        } finally { source.delete(); output.delete() }
    }
}
