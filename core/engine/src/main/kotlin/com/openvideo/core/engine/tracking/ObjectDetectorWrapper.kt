package com.openvideo.core.engine.tracking

import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.objectdetector.ObjectDetector
import com.google.mediapipe.tasks.vision.objectdetector.ObjectDetectorResult
import java.io.Closeable
import kotlin.math.roundToInt

private const val MAX_RESULTS = 12
private const val SCORE_THRESHOLD = 0.18f
private const val MAX_DETECTION_EDGE_PX = 1280
private const val BOX_PADDING_FRACTION = 0.12f
private const val MIN_BOX_PADDING_PX = 6f

data class DetectedObject(
    val left: Float, val top: Float, val right: Float, val bottom: Float,
    val label: String,
    val score: Float,
)

class ObjectDetectorWrapper(context: Context) : Closeable {

    private val detector: ObjectDetector? = runCatching {
        val baseOptions = BaseOptions.builder()
            .setModelAssetPath(MODEL_ASSET)
            .build()
        val options = ObjectDetector.ObjectDetectorOptions.builder()
            .setBaseOptions(baseOptions)
            .setRunningMode(RunningMode.IMAGE)
            .setMaxResults(MAX_RESULTS)
            .setScoreThreshold(SCORE_THRESHOLD)
            .build()
        ObjectDetector.createFromOptions(context, options)
    }.getOrNull()

    val isAvailable: Boolean get() = detector != null

    fun detect(bitmap: Bitmap): List<DetectedObject> {
        val det = detector ?: return emptyList()
        val workingBitmap = bitmap.scaledForDetection()
        return try {
            val mpImage = BitmapImageBuilder(workingBitmap).build()
            val result: ObjectDetectorResult = det.detect(mpImage)
            val w = workingBitmap.width.toFloat().coerceAtLeast(1f)
            val h = workingBitmap.height.toFloat().coerceAtLeast(1f)
            result.detections().map { d ->
                val box = d.boundingBox()
                val cat = d.categories().maxByOrNull { it.score() }
                val padX = (box.width() * BOX_PADDING_FRACTION).coerceAtLeast(MIN_BOX_PADDING_PX)
                val padY = (box.height() * BOX_PADDING_FRACTION).coerceAtLeast(MIN_BOX_PADDING_PX)
                DetectedObject(
                    left = ((box.left - padX) / w).coerceIn(0f, 1f),
                    top = ((box.top - padY) / h).coerceIn(0f, 1f),
                    right = ((box.right + padX) / w).coerceIn(0f, 1f),
                    bottom = ((box.bottom + padY) / h).coerceIn(0f, 1f),
                    label = cat?.categoryName().orEmpty(),
                    score = cat?.score() ?: 0f,
                )
            }.sortedByDescending { it.score }
        } finally {
            if (workingBitmap !== bitmap) {
                workingBitmap.recycle()
            }
        }
    }

    override fun close() {
        detector?.close()
    }

    companion object {
        const val MODEL_ASSET = "efficientdet_lite0.tflite"
    }
}

private fun Bitmap.scaledForDetection(): Bitmap {
    val longestEdge = maxOf(width, height)
    if (longestEdge <= MAX_DETECTION_EDGE_PX) return this
    val scale = MAX_DETECTION_EDGE_PX.toFloat() / longestEdge
    val targetWidth = (width * scale).roundToInt().coerceAtLeast(1)
    val targetHeight = (height * scale).roundToInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(this, targetWidth, targetHeight, true)
}
