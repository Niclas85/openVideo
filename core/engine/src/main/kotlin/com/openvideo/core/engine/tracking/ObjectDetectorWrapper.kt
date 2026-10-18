package com.openvideo.core.engine.tracking

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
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

    @Volatile private var closed = false

    private val options = ObjectDetector.ObjectDetectorOptions.builder()
        .setBaseOptions(BaseOptions.builder()
            .setModelAssetPath(MODEL_ASSET)
            .build())
        .setRunningMode(RunningMode.IMAGE)
        .setMaxResults(MAX_RESULTS)
        .setScoreThreshold(SCORE_THRESHOLD)
        .build()

    private val detector: ObjectDetector? = runCatching {
        ObjectDetector.createFromOptions(context, options)
    }.onFailure { Log.e("ObjectDetector", "Unable to initialize object detection", it) }.getOrNull()

    val isAvailable: Boolean get() = detector != null && !closed

    @Synchronized
    fun detect(bitmap: Bitmap): List<DetectedObject> {
        if (!isAvailable) return emptyList()
        val workingBitmap = bitmap.scaledForDetection()
        return try {
            val mpImage = BitmapImageBuilder(workingBitmap).build()
            try {
                val result: ObjectDetectorResult = requireNotNull(detector).detect(mpImage)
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
                mpImage.close()
            }
        } finally {
            if (!workingBitmap.isRecycled) {
                workingBitmap.recycle()
            }
        }
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        detector?.close()
    }

    companion object {
        const val MODEL_ASSET = "efficientdet_lite0.tflite"
    }
}

private fun Bitmap.scaledForDetection(): Bitmap {
    val longestEdge = maxOf(width, height)
    // MPImage.close() recycles the BitmapImageContainer's bitmap. Never hand it
    // the caller-owned bitmap, even if no downscaling is needed.
    if (longestEdge <= MAX_DETECTION_EDGE_PX) return copy(Bitmap.Config.ARGB_8888, false)
    val scale = MAX_DETECTION_EDGE_PX.toFloat() / longestEdge
    val targetWidth = (width * scale).roundToInt().coerceAtLeast(1)
    val targetHeight = (height * scale).roundToInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(this, targetWidth, targetHeight, true)
}
