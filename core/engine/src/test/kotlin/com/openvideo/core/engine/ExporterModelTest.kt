package com.openvideo.core.engine

import com.openvideo.core.model.Clip
import com.openvideo.core.model.AspectRatio
import com.openvideo.core.model.Canvas
import com.openvideo.core.model.Easing
import com.openvideo.core.model.FloatKeyframe
import com.openvideo.core.model.SpeedRamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExporterModelTest {

    @Test
    fun exportDimensionsUseTheProjectCanvasWithoutOddCodecSizes() {
        val canvas = Canvas(widthPx = 1920, heightPx = 1080)

        assertEquals(ExportDimensions(1920, 1080), canvas.exportDimensionsFor(AspectRatio.RATIO_16_9))
        assertEquals(ExportDimensions(1080, 1920), canvas.exportDimensionsFor(AspectRatio.RATIO_9_16))
        assertEquals(ExportDimensions(1080, 1080), canvas.exportDimensionsFor(AspectRatio.RATIO_1_1))
        assertEquals(ExportDimensions(1440, 1080), canvas.exportDimensionsFor(AspectRatio.RATIO_4_3))
        assertEquals(ExportDimensions(1080, 1440), canvas.exportDimensionsFor(AspectRatio.RATIO_3_4))
        assertEquals(ExportDimensions(1920, 822), canvas.exportDimensionsFor(AspectRatio.RATIO_21_9))
        assertEquals(null, canvas.exportDimensionsFor(AspectRatio.ORIGINAL))
    }

    @Test
    fun constantClipSpeedBecomesAnExportSpeedRamp() {
        val clip = Clip(
            sourceUri = "content://openvideo/test",
            sourceInMicros = 2_000_000L,
            sourceOutMicros = 8_000_000L,
            timelineStartMicros = 0L,
            speed = 1.5f,
        )

        val speedRamp = clip.effectsForExport().filterIsInstance<SpeedRamp>().single()

        assertEquals(0L, speedRamp.startMicros)
        assertEquals(6_000_000L, speedRamp.endMicros)
        assertEquals(0L, speedRamp.factorKeyframes.single().timeMicros)
        assertEquals(1.5f, speedRamp.factorKeyframes.single().value)
    }

    @Test
    fun normalSpeedDoesNotAddAnExportEffect() {
        val clip = Clip(
            sourceUri = "content://openvideo/test",
            sourceInMicros = 0L,
            sourceOutMicros = 5_000_000L,
            timelineStartMicros = 0L,
        )

        assertTrue(clip.effectsForExport().isEmpty())
    }

    @Test
    fun existingEffectTimesRemainClipLocalAfterTrim() {
        val ramp = SpeedRamp(
            startMicros = 0L,
            endMicros = 6_000_000L,
            factorKeyframes = listOf(
                FloatKeyframe(
                    timeMicros = 2_000_000L,
                    value = 1.5f,
                    easing = Easing.LINEAR,
                ),
            ),
        )
        val clip = Clip(
            sourceUri = "content://openvideo/test",
            sourceInMicros = 5_000_000L,
            sourceOutMicros = 11_000_000L,
            timelineStartMicros = 0L,
            effects = listOf(ramp),
        )

        assertEquals(ramp, clip.effectsForExport().filterIsInstance<SpeedRamp>().single())
    }
}
