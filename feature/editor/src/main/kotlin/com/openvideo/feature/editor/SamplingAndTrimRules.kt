package com.openvideo.feature.editor

/** Inclusive bounds, including videos shorter than the usual half-second minimum. */
internal fun safeTrimRange(start: Long, end: Long, duration: Long): Pair<Long, Long> {
    val length = duration.coerceAtLeast(0L)
    if (length == 0L) return 0L to 0L
    val minimum = minOf(500_000L, length)
    val safeStart = start.coerceIn(0L, length - minimum)
    val safeEnd = if (end <= 0L) 0L else end.coerceIn(safeStart + minimum, length)
    return safeStart to safeEnd
}

/** Cover the entire range with bounded work and without floating-point time rounding. */
internal fun fullRangeSampleTimes(start: Long, end: Long, step: Long, maxSamples: Int): List<Long> {
    require(step > 0 && maxSamples >= 2)
    val first = start.coerceAtLeast(0L)
    val last = end.coerceAtLeast(first)
    if (last == first) return listOf(first)
    val span = last - first
    val intervals = ((span - 1L) / step + 1L).coerceAtMost((maxSamples - 1).toLong()).toInt()
    return (0..intervals).map { index ->
        first + (span / intervals) * index + (span % intervals) * index / intervals
    }.distinct()
}
