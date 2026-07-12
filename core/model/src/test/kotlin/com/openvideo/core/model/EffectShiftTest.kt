package com.openvideo.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class EffectShiftTest {

    @Test
    fun shiftsZoomAndSpeedKeyframesForTrimmedClipStart() {
        val effects = listOf(
            Zoom(
                startMicros = 0L,
                endMicros = 10_000_000L,
                focusPoint = NormalizedPoint(0.5f, 0.5f),
                factorKeyframes = listOf(
                    FloatKeyframe(2_000_000L, 1f, Easing.LINEAR),
                    FloatKeyframe(4_000_000L, 2f, Easing.EASE_IN_OUT),
                ),
                focusKeyframes = listOf(
                    PointKeyframe(4_000_000L, NormalizedPoint(0.3f, 0.4f), Easing.EASE_IN_OUT),
                ),
            ),
            SpeedRamp(
                startMicros = 0L,
                endMicros = 10_000_000L,
                factorKeyframes = listOf(
                    FloatKeyframe(3_000_000L, 1.5f, Easing.EASE_OUT),
                ),
            ),
        )

        val shifted = effects.shiftedBy(-1_000_000L)

        val zoom = shifted[0] as Zoom
        val speed = shifted[1] as SpeedRamp
        assertEquals(1_000_000L, zoom.factorKeyframes[0].timeMicros)
        assertEquals(3_000_000L, zoom.factorKeyframes[1].timeMicros)
        assertEquals(3_000_000L, zoom.focusKeyframes[0].timeMicros)
        assertEquals(2_000_000L, speed.factorKeyframes[0].timeMicros)
    }

    @Test
    fun preservesOverlaySettingsWhenShifted() {
        val effects = listOf(
            TextEffect(
                startMicros = 2_000_000L,
                endMicros = 6_000_000L,
                text = "Hello",
                sizeSp = 52,
                position = OverlayPosition.TOP,
                font = TextFont.MONO,
            ),
            StickerEffect(
                startMicros = 1_000_000L,
                endMicros = 4_000_000L,
                sticker = "⭐",
                sizeSp = 80,
                position = OverlayPosition.TOP_RIGHT,
            ),
        )

        val shifted = effects.shiftedBy(-500_000L)

        val text = shifted[0] as TextEffect
        val sticker = shifted[1] as StickerEffect
        assertEquals(1_500_000L, text.startMicros)
        assertEquals(5_500_000L, text.endMicros)
        assertEquals("Hello", text.text)
        assertEquals(52, text.sizeSp)
        assertEquals(OverlayPosition.TOP, text.position)
        assertEquals(TextFont.MONO, text.font)
        assertEquals(500_000L, sticker.startMicros)
        assertEquals(3_500_000L, sticker.endMicros)
        assertEquals("⭐", sticker.sticker)
        assertEquals(80, sticker.sizeSp)
    }
}
