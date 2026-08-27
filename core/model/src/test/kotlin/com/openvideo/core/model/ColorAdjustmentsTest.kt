package com.openvideo.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorAdjustmentsTest {

    @Test
    fun defaultsAreNeutral() {
        assertTrue(ColorAdjustments().isNeutral)
    }

    @Test
    fun clampsEveryAdjustmentToItsSupportedRange() {
        val result = ColorAdjustments(
            exposure = 2f,
            contrast = -2f,
            saturation = 3f,
            temperature = -3f,
            tint = 4f,
            fade = -1f,
        ).clamped()

        assertEquals(1f, result.exposure, 0f)
        assertEquals(-1f, result.contrast, 0f)
        assertEquals(1f, result.saturation, 0f)
        assertEquals(-1f, result.temperature, 0f)
        assertEquals(1f, result.tint, 0f)
        assertEquals(0f, result.fade, 0f)
        assertFalse(result.isNeutral)
    }
}
