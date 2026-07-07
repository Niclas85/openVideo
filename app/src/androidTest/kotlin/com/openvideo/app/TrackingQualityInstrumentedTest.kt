package com.openvideo.app

import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.openvideo.core.engine.tracking.FrameGrabber
import com.openvideo.core.engine.tracking.ObjectDetectorWrapper
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TrackingQualityInstrumentedTest {

    @Test
    fun tracksSameObjectAcrossSampleVideo() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val video = File(context.cacheDir, "people_sample.mp4")
        if (!video.exists() || video.length() == 0L) {
            InstrumentationRegistry.getInstrumentation().context.assets
                .open("people_sample.mp4")
                .use { input ->
                    video.outputStream().use { output -> input.copyTo(output) }
                }
        }
        assertTrue(
            "Missing test video at ${video.absolutePath}",
            video.exists() && video.length() > 0L,
        )

        val detector = ObjectDetectorWrapper(context)
        assertTrue("Object detector model is not available", detector.isAvailable)

        try {
            val durationMicros = video.durationMicros().coerceAtLeast(1_500_000L)
            val sampleTimes = listOf(0.12f, 0.24f, 0.36f, 0.48f, 0.60f, 0.72f, 0.84f)
                .map { (durationMicros * it).toLong() }

            val detectionsByFrame = sampleTimes.map { timeMicros ->
                val bitmap = FrameGrabber.grab(context, Uri.fromFile(video), timeMicros)
                assertTrue("Could not grab frame at ${timeMicros}us", bitmap != null)
                try {
                    detector.detect(bitmap!!).map {
                        TestBox(it.left, it.top, it.right, it.bottom, it.label, it.score)
                    }
                } finally {
                    bitmap?.recycle()
                }
            }

            val firstFrame = detectionsByFrame.firstOrNull { it.isNotEmpty() }.orEmpty()
            assertTrue("No object detected in the sample video", firstFrame.isNotEmpty())

            val initial = firstFrame
                .filter { it.label.equals("person", ignoreCase = true) }
                .maxByOrNull { it.score }
                ?: firstFrame.maxBy { it.score }
            Log.i(
                "TrackingQuality",
                "initial=${initial.label}:${initial.score}, detectionsPerFrame=${detectionsByFrame.map { it.size }}",
            )

            var tracked = initial
            var matchedFrames = 1
            val centerJumps = mutableListOf<Float>()
            val followZooms = mutableListOf(initial.recommendedFollowZoomFactor())

            detectionsByFrame.drop(1).forEach { candidates ->
                val best = candidates.bestTrackingMatch(tracked, initial.label)
                if (best != null) {
                    centerJumps += tracked.centerDistanceTo(best)
                    tracked = tracked.smoothTowards(best)
                    followZooms += tracked.recommendedFollowZoomFactor()
                    matchedFrames += 1
                }
            }

            val matchRatio = matchedFrames.toFloat() / detectionsByFrame.size
            val averageJump = centerJumps.average().takeIf { !it.isNaN() } ?: 1.0
            val invalidZoom = followZooms.any { it < 1f || it > 5f }
            Log.i(
                "TrackingQuality",
                "matched=$matchedFrames/${detectionsByFrame.size}, matchRatio=$matchRatio, avgCenterJump=$averageJump, zooms=$followZooms, jumps=$centerJumps",
            )
            assertTrue(
                "Tracking too unstable: matched=$matchedFrames/${detectionsByFrame.size}, avgJump=$averageJump",
                matchRatio >= 0.72f && averageJump <= 0.28f,
            )
            assertTrue("Invalid follow zoom factors: $followZooms", !invalidZoom)
        } finally {
            detector.close()
        }
    }
}

private data class TestBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val label: String,
    val score: Float,
)

private fun File.durationMicros(): Long {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(absolutePath)
        (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) * 1_000L
    } finally {
        retriever.release()
    }
}

private fun List<TestBox>.bestTrackingMatch(previous: TestBox, label: String): TestBox? =
    map { candidate -> candidate to candidate.trackingScore(previous, label) }
        .filter { (_, score) -> score >= 0.34f }
        .maxByOrNull { (_, score) -> score }
        ?.first

private fun TestBox.trackingScore(previous: TestBox, label: String): Float {
    val iouScore = iouWith(previous)
    val distanceScore = (1f - centerDistanceTo(previous)).coerceIn(0f, 1f)
    val labelScore = if (label.isBlank() || this.label.isBlank() || this.label == label) 0.25f else -0.2f
    return (iouScore * 1.35f) + (distanceScore * 0.65f) + (score * 0.35f) + labelScore
}

private fun TestBox.smoothTowards(next: TestBox, alpha: Float = 0.68f): TestBox =
    copy(
        left = lerp(left, next.left, alpha).coerceIn(0f, 1f),
        top = lerp(top, next.top, alpha).coerceIn(0f, 1f),
        right = lerp(right, next.right, alpha).coerceIn(0f, 1f),
        bottom = lerp(bottom, next.bottom, alpha).coerceIn(0f, 1f),
        label = next.label.ifBlank { label },
        score = next.score,
    )

private fun TestBox.iouWith(other: TestBox): Float {
    val overlapLeft = maxOf(left, other.left)
    val overlapTop = maxOf(top, other.top)
    val overlapRight = minOf(right, other.right)
    val overlapBottom = minOf(bottom, other.bottom)
    val overlapArea = ((overlapRight - overlapLeft).coerceAtLeast(0f) *
        (overlapBottom - overlapTop).coerceAtLeast(0f))
    val unionArea = (area() + other.area() - overlapArea).coerceAtLeast(0.0001f)
    return (overlapArea / unionArea).coerceIn(0f, 1f)
}

private fun TestBox.area(): Float =
    ((right - left).coerceAtLeast(0f) * (bottom - top).coerceAtLeast(0f)).coerceIn(0f, 1f)

private fun TestBox.recommendedFollowZoomFactor(): Float {
    val boxWidth = (right - left).coerceIn(0.05f, 1f)
    val boxHeight = (bottom - top).coerceIn(0.05f, 1f)
    val longestSide = maxOf(boxWidth, boxHeight)
    val centerX = centerX()
    val centerY = centerY()
    val distanceFromCenterX = kotlin.math.abs((centerX * 2f) - 1f).coerceIn(0f, 0.92f)
    val distanceFromCenterY = kotlin.math.abs((centerY * 2f) - 1f).coerceIn(0f, 0.92f)
    val zoomNeededToCenterX = 1f / (1f - distanceFromCenterX)
    val zoomNeededToCenterY = 1f / (1f - distanceFromCenterY)
    val zoomNeededForSize = (0.46f / longestSide).coerceAtLeast(1f)
    return maxOf(zoomNeededForSize, zoomNeededToCenterX, zoomNeededToCenterY).coerceIn(1f, 5f)
}

private fun TestBox.centerDistanceTo(other: TestBox): Float {
    val dx = centerX() - other.centerX()
    val dy = centerY() - other.centerY()
    return kotlin.math.sqrt((dx * dx) + (dy * dy)).coerceIn(0f, 1.42f) / 1.42f
}

private fun TestBox.centerX(): Float = ((left + right) / 2f).coerceIn(0f, 1f)

private fun TestBox.centerY(): Float = ((top + bottom) / 2f).coerceIn(0f, 1f)

private fun lerp(start: Float, end: Float, alpha: Float): Float =
    start + ((end - start) * alpha.coerceIn(0f, 1f))
