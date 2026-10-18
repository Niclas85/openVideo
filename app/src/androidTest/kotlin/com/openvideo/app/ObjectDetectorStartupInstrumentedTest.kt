package com.openvideo.app

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.platform.app.InstrumentationRegistry
import com.openvideo.core.engine.tracking.ObjectDetectorWrapper
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Run on an Apple-Silicon-hosted ARM64 emulator when updating MediaPipe. */
class ObjectDetectorStartupInstrumentedTest {
    @Test
    fun initializesRunsInferenceAndReopensWithoutNativeCrash() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val bitmap = Bitmap.createBitmap(320, 320, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.BLACK)
        try {
            repeat(2) {
                ObjectDetectorWrapper(context).use { detector ->
                    assertTrue("MediaPipe must initialize, not silently disable detection", detector.isAvailable)
                    // Exercises native inference as well as construction. Object detection
                    // on real video is checked by TrackingQualityInstrumentedTest.
                    detector.detect(bitmap)
                    assertFalse("Detection must not recycle the caller's bitmap", bitmap.isRecycled)
                }
            }
        } finally {
            bitmap.recycle()
        }
    }
}
