package com.openvideo.feature.editor.ui

import androidx.annotation.OptIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import com.openvideo.core.model.NormalizedPoint
import com.openvideo.feature.editor.DetectedBox

@OptIn(UnstableApi::class)
@Composable
fun PreviewSurface(
    player: Player,
    hasVideo: Boolean,
    detectedBoxes: List<DetectedBox>,
    selectedBoxIndex: Int?,
    selectedPoint: NormalizedPoint?,
    textOverlay: String?,
    onTapAt: (NormalizedPoint) -> Unit,
    onDetectionTap: (Int) -> Unit,
    onImportClick: () -> Unit,
    onTogglePlayPause: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val textMeasurer = rememberTextMeasurer()
    var videoAspectRatio by remember { mutableStateOf(player.videoAspectRatioOrDefault()) }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                videoAspectRatio = videoSize.aspectRatioOrNull() ?: videoAspectRatio
            }
        }
        player.addListener(listener)
        videoAspectRatio = player.videoAspectRatioOrDefault()
        onDispose { player.removeListener(listener) }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0E0E10))
            .testTag("preview_surface")
            .semantics { contentDescription = "preview_surface" }
            .pointerInput(hasVideo, detectedBoxes, videoAspectRatio) {
                detectTapGestures { offset ->
                    if (!hasVideo) return@detectTapGestures
                    val viewport = videoViewport(
                        width = size.width.toFloat(),
                        height = size.height.toFloat(),
                        aspectRatio = videoAspectRatio,
                    )
                    val normalized = viewport.normalizedOrNull(offset) ?: return@detectTapGestures
                    val nx = normalized.x
                    val ny = normalized.y
                    val hitIndex = detectedBoxes.indexOfFirst { box ->
                        nx in box.left..box.right && ny in box.top..box.bottom
                    }
                    if (hitIndex >= 0) {
                        onDetectionTap(hitIndex)
                    } else {
                        onTapAt(NormalizedPoint(nx, ny))
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (hasVideo) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                        this.player = player
                    }
                },
                update = { view -> view.player = player },
            )
            selectedPoint?.let { point ->
                FocusPointOverlay(
                    point = point,
                    aspectRatio = videoAspectRatio,
                )
            }
            if (detectedBoxes.isNotEmpty()) {
                DetectionOverlay(
                    boxes = detectedBoxes,
                    selectedIndex = selectedBoxIndex,
                    textMeasurer = textMeasurer,
                    aspectRatio = videoAspectRatio,
                )
                if (selectedBoxIndex == null) {
                    Text(
                        text = "Tippe ein Objekt an, um es zu verfolgen",
                        color = Color.White,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 12.dp)
                            .background(Color(0xCC000000))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
            PlayPauseOverlay(
                player = player,
                onToggle = onTogglePlayPause,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp),
            )
        } else {
            EmptyState(onImportClick = onImportClick)
        }
    }
}

@Composable
private fun EmptyState(onImportClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            "Tippe + um ein Video zu importieren",
            color = Color.White,
            modifier = Modifier.semantics { contentDescription = "preview_hint" },
        )
        Button(
            onClick = onImportClick,
            modifier = Modifier.semantics { contentDescription = "import_video" },
        ) {
            Icon(Icons.Default.VideoLibrary, contentDescription = null)
            Text("  Video auswählen")
        }
    }
}

@Composable
private fun FocusPointOverlay(
    point: NormalizedPoint,
    aspectRatio: Float,
) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val viewport = videoViewport(size.width, size.height, aspectRatio)
        val center = viewport.toCanvas(point)
        drawCircle(
            color = Color(0xFFFFD54F),
            radius = 24f,
            center = center,
            style = Stroke(width = 5f),
        )
        drawCircle(
            color = Color.White,
            radius = 5f,
            center = center,
        )
    }
}

@Composable
private fun DetectionOverlay(
    boxes: List<DetectedBox>,
    selectedIndex: Int?,
    textMeasurer: TextMeasurer,
    aspectRatio: Float,
) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val viewport = videoViewport(size.width, size.height, aspectRatio)
        boxes.forEachIndexed { i, box ->
            val isSelected = i == selectedIndex
            val color = if (isSelected) Color(0xFF40FF80) else Color(0xCC00E5FF)
            val strokeWidth = if (isSelected) 8f else 4f
            val left = viewport.left + box.left * viewport.width
            val top = viewport.top + box.top * viewport.height
            val width = (box.right - box.left) * viewport.width
            val height = (box.bottom - box.top) * viewport.height
            drawRect(
                color = color,
                topLeft = Offset(left, top),
                size = Size(width, height),
                style = Stroke(width = strokeWidth),
            )
            val labelText = box.displayLabel(i)
            val layout = textMeasurer.measure(
                text = labelText,
                style = TextStyle(color = Color.White, fontSize = 14.sp),
            )
            drawRect(
                color = if (isSelected) Color(0xFF40FF80) else Color(0xCC00B7D4),
                topLeft = Offset(
                    left,
                    (top - layout.size.height - 8f).coerceAtLeast(viewport.top),
                ),
                size = Size(layout.size.width.toFloat() + 12f, layout.size.height.toFloat() + 4f),
            )
            drawText(
                textLayoutResult = layout,
                topLeft = Offset(
                    left + 6f,
                    (top - layout.size.height - 6f).coerceAtLeast(viewport.top + 2f),
                ),
            )
        }
    }
}

private data class VideoViewport(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
) {
    fun normalizedOrNull(offset: Offset): NormalizedPoint? {
        val right = left + width
        val bottom = top + height
        if (offset.x !in left..right || offset.y !in top..bottom) return null
        return NormalizedPoint(
            x = ((offset.x - left) / width).coerceIn(0f, 1f),
            y = ((offset.y - top) / height).coerceIn(0f, 1f),
        )
    }

    fun toCanvas(point: NormalizedPoint): Offset =
        Offset(left + point.x * width, top + point.y * height)
}

private fun videoViewport(width: Float, height: Float, aspectRatio: Float): VideoViewport {
    val safeWidth = width.coerceAtLeast(1f)
    val safeHeight = height.coerceAtLeast(1f)
    val safeAspect = aspectRatio.takeIf { it > 0f } ?: (16f / 9f)
    val containerAspect = safeWidth / safeHeight
    return if (containerAspect > safeAspect) {
        val videoWidth = safeHeight * safeAspect
        VideoViewport(
            left = (safeWidth - videoWidth) / 2f,
            top = 0f,
            width = videoWidth,
            height = safeHeight,
        )
    } else {
        val videoHeight = safeWidth / safeAspect
        VideoViewport(
            left = 0f,
            top = (safeHeight - videoHeight) / 2f,
            width = safeWidth,
            height = videoHeight,
        )
    }
}

private fun VideoSize.aspectRatioOrNull(): Float? {
    if (width <= 0 || height <= 0) return null
    return width * pixelWidthHeightRatio / height
}

private fun Player.videoAspectRatioOrDefault(): Float =
    videoSize.aspectRatioOrNull() ?: (16f / 9f)

private fun DetectedBox.displayLabel(index: Int): String {
    val name = label.ifBlank { "Objekt #${index + 1}" }
    return if (score > 0f) "$name ${"%.0f".format(score * 100)}%" else name
}

@OptIn(UnstableApi::class)
@Composable
private fun PlayPauseOverlay(
    player: Player,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var playing by remember { mutableStateOf(player.isPlaying) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    IconButton(
        onClick = onToggle,
        modifier = modifier
            .background(Color(0x88000000), shape = CircleShape)
            .semantics { contentDescription = if (playing) "pause" else "play" },
    ) {
        Icon(
            imageVector = if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
            contentDescription = null,
            tint = Color.White,
        )
    }
}
