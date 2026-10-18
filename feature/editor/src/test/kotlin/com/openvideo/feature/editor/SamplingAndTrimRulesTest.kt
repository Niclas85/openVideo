package com.openvideo.feature.editor

import org.junit.Assert.*
import org.junit.Test

class SamplingAndTrimRulesTest {
    @Test fun shortClipsAndUnknownDurationAreSafe() {
        assertEquals(0L to 250_000L, safeTrimRange(200_000L, 250_000L, 250_000L))
        assertEquals(0L to 0L, safeTrimRange(50L, 100L, 0L))
        assertEquals(0L to 1L, safeTrimRange(0L, 1L, 1L))
    }

    @Test fun trimPreservesMinimumAndOpenEnd() {
        assertEquals(1_500_000L to 2_000_000L, safeTrimRange(2_000_000L, 2_000_000L, 2_000_000L))
        assertEquals(0L to 0L, safeTrimRange(0L, 0L, 5_000_000L))
        assertEquals(1_000_000L to 1_500_000L, safeTrimRange(1_000_000L, 10L, 5_000_000L))
    }

    @Test fun longTrackingCoversTheEndWithoutUnboundedWork() {
        val times = fullRangeSampleTimes(2_000_000L, 602_000_000L, 300_000L, 160)
        assertEquals(160, times.size)
        assertEquals(2_000_000L, times.first())
        assertEquals(602_000_000L, times.last())
        assertTrue(times.zipWithNext().all { (a, b) -> a < b })
    }

    @Test fun shortTrackingKeepsFineSamplingAndHandlesEmptyRanges() {
        assertEquals(listOf(0L, 300_000L, 600_000L), fullRangeSampleTimes(0, 600_000, 300_000, 160))
        assertEquals(listOf(10L), fullRangeSampleTimes(10, 5, 300_000, 160))
    }

    @Test fun largeTimestampsDoNotOverflowOrMoveBackwards() {
        val times = fullRangeSampleTimes(42, Long.MAX_VALUE, 1, 160)
        assertEquals(42L, times.first())
        assertEquals(Long.MAX_VALUE, times.last())
        assertTrue(times.zipWithNext().all { (a, b) -> a < b })
    }

    @Test fun invalidSamplingOptionsAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { fullRangeSampleTimes(0, 100, 0, 10) }
        assertThrows(IllegalArgumentException::class.java) { fullRangeSampleTimes(0, 100, 10, 1) }
    }

    @Test fun trimBoundsHoldAcrossBoundaryValues() {
        val values = listOf(Long.MIN_VALUE, -1, 0, 1, 499_999, 500_000, 500_001, 5_000_000, Long.MAX_VALUE)
        for (duration in values) for (start in values) for (end in values) {
            val (actualStart, actualEnd) = safeTrimRange(start, end, duration)
            val length = duration.coerceAtLeast(0)
            assertTrue(actualStart in 0L..length)
            if (actualEnd != 0L) {
                assertTrue(actualEnd <= length)
                assertTrue(actualEnd - actualStart >= minOf(500_000L, length))
            }
        }
    }
}
