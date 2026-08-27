package com.openvideo.app

import com.openvideo.core.engine.effects.EffectMapper
import com.openvideo.core.model.AspectCrop
import com.openvideo.core.model.AspectRatio
import com.openvideo.core.model.ColorAdjustments
import com.openvideo.core.model.ColorFilter
import com.openvideo.core.model.Easing
import com.openvideo.core.model.FilterPreset
import com.openvideo.core.model.FloatKeyframe
import com.openvideo.core.model.NormalizedPoint
import com.openvideo.core.model.TextEffect
import com.openvideo.core.model.Zoom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorEffectsInstrumentedTest {

    @Test
    fun mapsEveryEditorEffectToMedia3Effect() {
        val effects = EffectMapper.map(
            listOf(
                Zoom(
                    startMicros = 0L,
                    endMicros = Long.MAX_VALUE,
                    focusPoint = NormalizedPoint(0.25f, 0.35f),
                    factorKeyframes = listOf(FloatKeyframe(0L, 2.5f, Easing.LINEAR)),
                ),
                AspectCrop(
                    startMicros = 0L,
                    endMicros = Long.MAX_VALUE,
                    target = AspectRatio.RATIO_9_16,
                ),
                TextEffect(
                    startMicros = 0L,
                    endMicros = Long.MAX_VALUE,
                    text = "openVideo",
                ),
            ),
        )

        assertEquals(3, effects.size)
    }

    @Test
    fun mapsEveryFilterPresetExceptNoneToVisibleMedia3Effect() {
        FilterPreset.entries
            .filterNot { it == FilterPreset.NONE }
            .forEach { preset ->
                val effects = EffectMapper.map(
                    listOf(
                        ColorFilter(
                            startMicros = 0L,
                            endMicros = Long.MAX_VALUE,
                            preset = preset,
                            intensity = 1.4f,
                        ),
                    ),
                )

                assertTrue(
                    "Filter $preset should create at least one visible effect",
                    effects.isNotEmpty(),
                )
            }
    }

    @Test
    fun mapsManualColorAdjustmentsWithoutPreset() {
        val effects = EffectMapper.map(
            listOf(
                ColorFilter(
                    startMicros = 0L,
                    endMicros = Long.MAX_VALUE,
                    preset = FilterPreset.NONE,
                    adjustments = ColorAdjustments(
                        exposure = 0.2f,
                        contrast = 0.15f,
                        saturation = 0.3f,
                        temperature = 0.25f,
                    ),
                ),
            ),
        )
        val names = effects.map { it::class.java.simpleName }

        assertTrue(names.any { it.contains("Brightness") })
        assertTrue(names.any { it.contains("Contrast") })
        assertTrue(names.any { it.contains("Rgb") })
        assertTrue(names.any { it.contains("Hsl") })
    }
}
