package com.openvideo.feature.editor.ui

import android.view.LayoutInflater
import androidx.annotation.OptIn
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.IntOffset
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.openvideo.core.model.AspectRatio
import com.openvideo.core.model.FilterPreset
import com.openvideo.core.model.NormalizedPoint
import com.openvideo.core.model.OverlayPosition
import com.openvideo.core.model.TextFont
import com.openvideo.feature.editor.DetectedBox
import com.openvideo.feature.editor.R
import com.openvideo.feature.editor.StickerOverlayState
import com.openvideo.feature.editor.TextOverlayState
import kotlinx.coroutines.delay

@OptIn(UnstableApi::class)
@Composable
fun PreviewSurface(
    player: Player,
    hasVideo: Boolean,
    detectedBoxes: List<DetectedBox>,
    selectedBoxIndex: Int?,
    selectedPoint: NormalizedPoint?,
    zoomFactor: Float,
    aspectCrop: AspectRatio,
    activeFilter: FilterPreset,
    filterIntensity: Float,
    textOverlay: TextOverlayState?,
    stickerOverlay: StickerOverlayState?,
    onTapAt: (NormalizedPoint) -> Unit,
    onDetectionTap: (Int) -> Unit,
    onImportClick: () -> Unit,
    onLoadTestVideo: () -> Unit,
    onTogglePlayPause: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val textMeasurer = rememberTextMeasurer()
    var videoAspectRatio by remember { mutableStateOf(player.videoAspectRatioOrDefault()) }
    var previewPositionMicros by remember { mutableLongStateOf(0L) }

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

    LaunchedEffect(player, hasVideo) {
        while (hasVideo) {
            previewPositionMicros = player.currentPosition.coerceAtLeast(0L) * 1_000L
            delay(100)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0E0E10))
            .testTag("preview_surface")
            .semantics { contentDescription = "preview_surface" }
            .pointerInput(hasVideo, detectedBoxes, videoAspectRatio, aspectCrop) {
                detectTapGestures { offset ->
                    if (!hasVideo) return@detectTapGestures
                    val frame = previewFrameViewport(
                        width = size.width.toFloat(),
                        height = size.height.toFloat(),
                        targetAspectRatio = aspectCrop.ratio,
                    )
                    val viewport = videoViewport(
                        width = frame.width,
                        height = frame.height,
                        aspectRatio = videoAspectRatio,
                    ).translated(frame.left, frame.top)
                    val normalized = viewport.normalizedOrNull(offset) ?: return@detectTapGestures
                    val nx = normalized.x
                    val ny = normalized.y
                    val minHitWidth = (44.dp.toPx() / viewport.width.coerceAtLeast(1f)).coerceIn(0f, 1f)
                    val minHitHeight = (44.dp.toPx() / viewport.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
                    val hitIndex = detectedBoxes.indexOfFirst { box ->
                        box.containsExpanded(nx, ny, minHitWidth, minHitHeight)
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
            val selectingDetectedObject = detectedBoxes.isNotEmpty() && selectedBoxIndex == null
            val zoomFocus = selectedBoxIndex
                ?.let { detectedBoxes.getOrNull(it)?.centerPoint() }
                ?: selectedPoint
                ?: NormalizedPoint(0.5f, 0.5f)
            val animatedZoom by animateFloatAsState(
                targetValue = if (selectingDetectedObject) 1f else zoomFactor,
                animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                label = "preview_zoom",
            )
            val animatedFocusX by animateFloatAsState(
                targetValue = zoomFocus.x,
                animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                label = "preview_focus_x",
            )
            val animatedFocusY by animateFloatAsState(
                targetValue = zoomFocus.y,
                animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                label = "preview_focus_y",
            )
            val animatedFocus = NormalizedPoint(
                x = animatedFocusX.coerceIn(0f, 1f),
                y = animatedFocusY.coerceIn(0f, 1f),
            )
            BoxWithConstraints(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .previewFrame(
                            aspectCrop = aspectCrop,
                            containerAspectRatio = maxWidth.value / maxHeight.value.coerceAtLeast(1f),
                        )
                        .clipToBounds()
                        .background(Color.Black)
                        .border(1.dp, Color.White.copy(alpha = 0.10f))
                        .semantics {
                            contentDescription = "format_preview_frame_${aspectCrop.name.lowercase()}"
                        },
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .previewZoom(
                                zoomFactor = animatedZoom,
                                focusPoint = animatedFocus,
                                aspectRatio = videoAspectRatio,
                            )
                            .semantics { contentDescription = "zoomed_preview_layer" },
                    ) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                (LayoutInflater.from(ctx).inflate(R.layout.editor_player_view, null) as PlayerView)
                                    .apply {
                                        useController = false
                                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                                        resizeMode = aspectCrop.previewResizeMode()
                                        this.player = player
                                    }
                            },
                            update = { view ->
                                view.player = player
                                view.resizeMode = aspectCrop.previewResizeMode()
                            },
                        )
                        FilterPreviewOverlay(
                            preset = activeFilter,
                            intensity = filterIntensity,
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
                            DetectionHitTargets(
                                boxes = detectedBoxes,
                                aspectRatio = videoAspectRatio,
                                onDetectionTap = onDetectionTap,
                            )
                        }
                        textOverlay?.takeIf { previewPositionMicros in it.startMicros..it.endMicros }?.let { text ->
                            TextPreviewOverlay(text = text)
                        }
                        stickerOverlay?.takeIf { previewPositionMicros in it.startMicros..it.endMicros }?.let { sticker ->
                            StickerPreviewOverlay(sticker = sticker)
                        }
                    }
                    if (aspectCrop != AspectRatio.ORIGINAL) {
                        FormatFrameOverlay()
                    }
                    if (activeFilter != FilterPreset.NONE) {
                        FilterActiveMarker()
                    }
                }
            }
            if (detectedBoxes.isNotEmpty() && selectedBoxIndex == null) {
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
            PlayPauseOverlay(
                player = player,
                onToggle = onTogglePlayPause,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp),
            )
        } else {
            EmptyState(
                onImportClick = onImportClick,
                onLoadTestVideo = onLoadTestVideo,
            )
        }
    }
}

private fun Modifier.previewFrame(
    aspectCrop: AspectRatio,
    containerAspectRatio: Float,
): Modifier {
    val ratio = aspectCrop.ratio ?: return fillMaxSize()
    return if (containerAspectRatio > ratio) {
        fillMaxHeight().aspectRatio(ratio)
    } else {
        fillMaxWidth().aspectRatio(ratio)
    }
}

private fun AspectRatio.previewResizeMode(): Int =
    if (this == AspectRatio.ORIGINAL) {
        AspectRatioFrameLayout.RESIZE_MODE_FIT
    } else {
        AspectRatioFrameLayout.RESIZE_MODE_ZOOM
    }

@Composable
private fun BoxScope.FilterPreviewOverlay(
    preset: FilterPreset,
    intensity: Float,
) {
    if (preset == FilterPreset.NONE) return
    val k = intensity.coerceIn(0f, 2f)
    val color = when (preset) {
        FilterPreset.WARM -> Color(0xFFFF7A2F).copy(alpha = 0.16f * k)
        FilterPreset.COOL -> Color(0xFF35A7FF).copy(alpha = 0.18f * k)
        FilterPreset.VIVID -> Color(0xFFFF2FB2).copy(alpha = 0.14f * k)
        FilterPreset.VINTAGE -> Color(0xFFB97835).copy(alpha = 0.22f * k)
        FilterPreset.MONO -> Color(0xFF8E8E8E).copy(alpha = 0.34f * k)
        FilterPreset.FADE -> Color.White.copy(alpha = 0.20f * k)
        FilterPreset.CINEMA -> Color(0xFF203CFF).copy(alpha = 0.14f * k)
        FilterPreset.GOLD -> Color(0xFFFFB52E).copy(alpha = 0.20f * k)
        FilterPreset.TEAL -> Color(0xFF00D7C8).copy(alpha = 0.17f * k)
        FilterPreset.ROSE -> Color(0xFFFF4F9A).copy(alpha = 0.16f * k)
        FilterPreset.NONE -> Color.Transparent
    }
    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .semantics { contentDescription = "filter_preview_overlay" },
    ) {
        drawRect(color)
        if (preset == FilterPreset.MONO) {
            drawRect(Color.Black.copy(alpha = 0.10f * k))
        }
    }
}

@Composable
private fun BoxScope.FormatFrameOverlay() {
    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .semantics { contentDescription = "format_preview_overlay" },
    ) {
        drawRect(
            color = Color.White.copy(alpha = 0.55f),
            style = Stroke(width = 3f),
        )
    }
}

@Composable
private fun BoxScope.FilterActiveMarker() {
    Canvas(
        modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(10.dp)
            .semantics { contentDescription = "filter_active_marker" },
    ) {
        drawCircle(
            color = Color.White.copy(alpha = 0.72f),
            radius = 7f,
            center = Offset(8f, 8f),
        )
    }
}

private fun Modifier.previewZoom(
    zoomFactor: Float,
    focusPoint: NormalizedPoint,
    aspectRatio: Float,
): Modifier = graphicsLayer {
    val zoom = zoomFactor.coerceIn(1f, 5f)
    if (zoom <= 1.001f) return@graphicsLayer

    val viewport = videoViewport(size.width, size.height, aspectRatio)
    val focus = viewport.toCanvas(focusPoint)
    val minTranslationX = size.width - (size.width * zoom)
    val minTranslationY = size.height - (size.height * zoom)

    transformOrigin = TransformOrigin(0f, 0f)
    scaleX = zoom
    scaleY = zoom
    val centeredX = (size.width / 2f) - (focus.x * zoom)
    val centeredY = (size.height / 2f) - (focus.y * zoom)
    translationX = centeredX.coerceIn(minTranslationX, 0f).takeIf { zoom < 4.95f } ?: centeredX
    translationY = centeredY.coerceIn(minTranslationY, 0f).takeIf { zoom < 4.95f } ?: centeredY
}

@Composable
private fun EmptyState(
    onImportClick: () -> Unit,
    onLoadTestVideo: () -> Unit,
) {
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
            Text("  Video auswaehlen")
        }
        Button(
            onClick = onLoadTestVideo,
            modifier = Modifier.semantics { contentDescription = "load_test_video" },
        ) {
            Icon(Icons.Default.PlayArrow, contentDescription = null)
            Text("  Testvideo laden")
        }
    }
}

@Composable
private fun BoxScope.TextPreviewOverlay(text: TextOverlayState) {
    Text(
        text = text.text,
        color = Color.White,
        fontSize = text.sizeSp.sp,
        fontWeight = when (text.font) {
            TextFont.BOLD -> FontWeight.Bold
            TextFont.SERIF -> FontWeight.SemiBold
            TextFont.MONO -> FontWeight.Medium
        },
        modifier = Modifier
            .padding(20.dp)
            .align(text.position.previewAlignment())
            .background(Color(0x99000000))
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@Composable
private fun BoxScope.StickerPreviewOverlay(sticker: StickerOverlayState) {
    Text(
        text = sticker.sticker,
        color = Color.White,
        fontSize = sticker.sizeSp.sp,
        modifier = Modifier
            .padding(20.dp)
            .align(sticker.position.previewAlignment()),
    )
}

private fun OverlayPosition.previewAlignment(): Alignment =
    when (this) {
        OverlayPosition.TOP -> Alignment.TopCenter
        OverlayPosition.CENTER -> Alignment.Center
        OverlayPosition.BOTTOM -> Alignment.BottomCenter
        OverlayPosition.TOP_LEFT -> Alignment.TopStart
        OverlayPosition.TOP_RIGHT -> Alignment.TopEnd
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

@Composable
private fun DetectionHitTargets(
    boxes: List<DetectedBox>,
    aspectRatio: Float,
    onDetectionTap: (Int) -> Unit,
) {
    val density = LocalDensity.current
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val viewport = videoViewport(
            width = constraints.maxWidth.toFloat(),
            height = constraints.maxHeight.toFloat(),
            aspectRatio = aspectRatio,
        )
        boxes.forEachIndexed { index, box ->
            val leftPx = viewport.left + box.left * viewport.width
            val topPx = viewport.top + box.top * viewport.height
            val widthPx = ((box.right - box.left) * viewport.width).coerceAtLeast(1f)
            val heightPx = ((box.bottom - box.top) * viewport.height).coerceAtLeast(1f)
            val targetWidthPx = maxOf(widthPx, with(density) { 44.dp.toPx() })
            val targetHeightPx = maxOf(heightPx, with(density) { 44.dp.toPx() })
            val targetLeftPx = (leftPx + widthPx / 2f - targetWidthPx / 2f).coerceIn(
                viewport.left,
                (viewport.left + viewport.width - targetWidthPx).coerceAtLeast(viewport.left),
            )
            val targetTopPx = (topPx + heightPx / 2f - targetHeightPx / 2f).coerceIn(
                viewport.top,
                (viewport.top + viewport.height - targetHeightPx).coerceAtLeast(viewport.top),
            )
            Box(
                modifier = Modifier
                    .offset { IntOffset(targetLeftPx.toInt(), targetTopPx.toInt()) }
                    .size(
                        width = with(density) { targetWidthPx.toDp() },
                        height = with(density) { targetHeightPx.toDp() },
                    )
                    .semantics { contentDescription = "detected_object_$index" }
                    .clickable { onDetectionTap(index) },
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

    fun translated(dx: Float, dy: Float): VideoViewport =
        copy(left = left + dx, top = top + dy)
}

private fun previewFrameViewport(
    width: Float,
    height: Float,
    targetAspectRatio: Float?,
): VideoViewport {
    val safeWidth = width.coerceAtLeast(1f)
    val safeHeight = height.coerceAtLeast(1f)
    val ratio = targetAspectRatio ?: return VideoViewport(
        left = 0f,
        top = 0f,
        width = safeWidth,
        height = safeHeight,
    )
    val containerAspect = safeWidth / safeHeight
    return if (containerAspect > ratio) {
        val frameWidth = safeHeight * ratio
        VideoViewport(
            left = (safeWidth - frameWidth) / 2f,
            top = 0f,
            width = frameWidth,
            height = safeHeight,
        )
    } else {
        val frameHeight = safeWidth / ratio
        VideoViewport(
            left = 0f,
            top = (safeHeight - frameHeight) / 2f,
            width = safeWidth,
            height = frameHeight,
        )
    }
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

private fun DetectedBox.centerPoint(): NormalizedPoint =
    NormalizedPoint(
        x = ((left + right) / 2f).coerceIn(0f, 1f),
        y = ((top + bottom) / 2f).coerceIn(0f, 1f),
    )

private fun DetectedBox.containsExpanded(
    x: Float,
    y: Float,
    minWidth: Float,
    minHeight: Float,
): Boolean {
    val width = (right - left).coerceAtLeast(0f)
    val height = (bottom - top).coerceAtLeast(0f)
    val extraX = ((minWidth - width).coerceAtLeast(0f) / 2f)
    val extraY = ((minHeight - height).coerceAtLeast(0f) / 2f)
    return x in (left - extraX).coerceAtLeast(0f)..(right + extraX).coerceAtMost(1f) &&
        y in (top - extraY).coerceAtLeast(0f)..(bottom + extraY).coerceAtMost(1f)
}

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
