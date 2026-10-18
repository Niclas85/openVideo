package com.openvideo.feature.editor.ui

import androidx.annotation.OptIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.testTag
import androidx.media3.exoplayer.ExoPlayer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.openvideo.core.model.AspectRatio
import com.openvideo.core.model.FilterPreset
import com.openvideo.feature.editor.FollowKeyframe
import com.openvideo.feature.editor.StabilizationKeyframe
import com.openvideo.feature.editor.StickerOverlayState
import com.openvideo.feature.editor.TextOverlayState
import com.openvideo.feature.editor.TimelineState
import com.openvideo.feature.editor.ValueKeyframe
import kotlinx.coroutines.delay

@OptIn(UnstableApi::class)
@Composable
fun TimelinePanel(
    player: Player,
    hasVideo: Boolean,
    onTogglePlayPause: () -> Unit,
    state: TimelineState,
    trimInMicros: Long,
    trimOutMicros: Long,
    zoomFactor: Float,
    zoomKeyframes: List<ValueKeyframe>,
    followKeyframes: List<FollowKeyframe>,
    stabilizationKeyframes: List<StabilizationKeyframe>,
    playbackSpeed: Float,
    speedKeyframes: List<ValueKeyframe>,
    activeFilter: FilterPreset,
    filterIntensity: Float,
    aspectCrop: AspectRatio,
    autoOptimizeEnabled: Boolean,
    stabilizationEnabled: Boolean,
    textOverlay: TextOverlayState?,
    stickerOverlay: StickerOverlayState?,
    modifier: Modifier = Modifier,
) {
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var isPlaying by remember { mutableStateOf(player.isPlaying) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubPosition by remember { mutableStateOf(0f) }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    LaunchedEffect(player, hasVideo) {
        while (hasVideo) {
            if (!scrubbing) {
                positionMs = player.currentPosition.coerceAtLeast(0L)
            }
            durationMs = player.duration.coerceAtLeast(0L)
            delay(100)
        }
    }

    LaunchedEffect(player, scrubbing) {
        while (scrubbing) {
            player.seekTo(scrubPosition.toLong())
            delay(80)
        }
    }

    val effectivePos = if (scrubbing) scrubPosition.toLong() else positionMs
    val effectiveDuration = durationMs.coerceAtLeast(1L)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xFF12141B))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = formatTime(effectivePos),
                color = Color.White,
                fontSize = 12.sp,
            )
            CompactPlaybackControls(
                player = player,
                hasVideo = hasVideo,
                isPlaying = isPlaying,
                onTogglePlayPause = onTogglePlayPause,
            )
            Text(
                text = formatTime(durationMs),
                color = Color(0xFFB0B0B0),
                fontSize = 12.sp,
            )
        }

        Slider(
            value = effectivePos.toFloat().coerceIn(0f, effectiveDuration.toFloat()),
            onValueChange = { v ->
                scrubbing = true
                scrubPosition = v
            },
            onValueChangeFinished = {
                player.seekTo(scrubPosition.toLong())
                positionMs = scrubPosition.toLong()
                scrubbing = false
            },
            valueRange = 0f..effectiveDuration.toFloat(),
            enabled = hasVideo && durationMs > 0,
            colors = SliderDefaults.colors(
                thumbColor = Color(0xFFB4F06A),
                activeTrackColor = Color(0xFFB4F06A),
                inactiveTrackColor = Color(0xFF303541),
                disabledThumbColor = Color(0xFF5B606D),
                disabledActiveTrackColor = Color(0xFF303541),
                disabledInactiveTrackColor = Color(0xFF222631),
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("timeline_scrubber")
                .semantics { contentDescription = "Videoposition" },
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            fun step(direction: Int) {
                player.pause()
                val fps = (player as? ExoPlayer)?.videoFormat?.frameRate?.takeIf { it > 0f } ?: 30f
                val target = (player.currentPosition + direction * (1000f / fps).toLong().coerceAtLeast(1L))
                    .coerceIn(0L, player.duration.coerceAtLeast(0L))
                player.seekTo(target)
            }
            TextButton(enabled = hasVideo, onClick = { step(-1) }) { Text("−1 Bild") }
            Text(text = "${effectivePos / 1000}.${(effectivePos % 1000).toString().padStart(3, '0')} s", color = Color.White)
            TextButton(enabled = hasVideo, onClick = { step(1) }) { Text("+1 Bild") }
        }

        EffectTimelineOverlay(
            hasVideo = hasVideo,
            durationMicros = durationMs.coerceAtLeast(0L) * 1_000L,
            trimInMicros = trimInMicros,
            trimOutMicros = trimOutMicros,
            zoomFactor = zoomFactor,
            zoomKeyframes = zoomKeyframes,
            followKeyframes = followKeyframes,
            stabilizationKeyframes = stabilizationKeyframes,
            playbackSpeed = playbackSpeed,
            speedKeyframes = speedKeyframes,
            activeFilter = activeFilter,
            filterIntensity = filterIntensity,
            aspectCrop = aspectCrop,
            autoOptimizeEnabled = autoOptimizeEnabled,
            stabilizationEnabled = stabilizationEnabled,
            textOverlay = textOverlay,
            stickerOverlay = stickerOverlay,
            modifier = Modifier
                .fillMaxWidth()
                .height(112.dp)
                .semantics { contentDescription = "timeline_effect_overview" },
        )

        if (!hasVideo) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp),
            )
        }
    }
}

@Composable
private fun CompactPlaybackControls(
    player: Player,
    hasVideo: Boolean,
    isPlaying: Boolean,
    onTogglePlayPause: () -> Unit,
) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 48.dp) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = { player.seekTo((player.currentPosition - 10_000L).coerceAtLeast(0L)) },
                enabled = hasVideo,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("skip_back")
                    .semantics { contentDescription = "Zehn Sekunden zurück" },
            ) {
                Icon(
                    imageVector = Icons.Default.Replay10,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
            IconButton(
                onClick = onTogglePlayPause,
                enabled = hasVideo,
                modifier = Modifier
                    .size(48.dp)
                    .testTag(if (isPlaying) "pause" else "play")
                    .semantics { contentDescription = if (isPlaying) "Pause" else "Abspielen" },
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(26.dp),
                )
            }
            IconButton(
                onClick = {
                    val target = (player.currentPosition + 10_000L)
                        .coerceAtMost(player.duration.coerceAtLeast(0L))
                    player.seekTo(target)
                },
                enabled = hasVideo,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("skip_forward")
                    .semantics { contentDescription = "Zehn Sekunden vor" },
            ) {
                Icon(
                    imageVector = Icons.Default.Forward10,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun EffectTimelineOverlay(
    hasVideo: Boolean,
    durationMicros: Long,
    trimInMicros: Long,
    trimOutMicros: Long,
    zoomFactor: Float,
    zoomKeyframes: List<ValueKeyframe>,
    followKeyframes: List<FollowKeyframe>,
    stabilizationKeyframes: List<StabilizationKeyframe>,
    playbackSpeed: Float,
    speedKeyframes: List<ValueKeyframe>,
    activeFilter: FilterPreset,
    filterIntensity: Float,
    aspectCrop: AspectRatio,
    autoOptimizeEnabled: Boolean,
    stabilizationEnabled: Boolean,
    textOverlay: TextOverlayState?,
    stickerOverlay: StickerOverlayState?,
    modifier: Modifier = Modifier,
) {
    Canvas(
        modifier = modifier
            .background(Color(0xFF0D0F15)),
    ) {
        val w = size.width.coerceAtLeast(1f)
        val h = size.height.coerceAtLeast(1f)
        drawRect(Color(0xFF171A22), size = Size(w, h))
        if (!hasVideo || durationMicros <= 0L) return@Canvas

        fun xFor(timeMicros: Long): Float =
            ((timeMicros.toFloat() / durationMicros.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f) * w)

        fun lane(top: Float, laneHeight: Float, color: Color, normalized: Float) {
            val safe = normalized.coerceIn(0f, 1f)
            drawRect(
                color = color.copy(alpha = 0.14f),
                topLeft = Offset(0f, top),
                size = Size(w, laneHeight),
            )
            if (safe <= 0.001f) return
            val fillHeight = (laneHeight * safe).coerceAtLeast(2f)
            drawRect(
                color = color.copy(alpha = 0.86f),
                topLeft = Offset(0f, top + laneHeight - fillHeight),
                size = Size(w, fillHeight),
            )
        }

        fun curve(points: List<Pair<Long, Float>>, top: Float, laneHeight: Float, color: Color) {
            drawRect(
                color = color.copy(alpha = 0.16f),
                topLeft = Offset(0f, top),
                size = Size(w, laneHeight),
            )
            val sorted = points.sortedBy { it.first }
            if (sorted.isEmpty()) return
            if (sorted.size == 1) {
                val y = top + laneHeight - (laneHeight * sorted.first().second.coerceIn(0f, 1f))
                drawLine(color, Offset(0f, y), Offset(w, y), strokeWidth = 6f, cap = StrokeCap.Round)
            } else {
                val offsets = sorted.map { (timeMicros, value) ->
                    Offset(
                        x = xFor(timeMicros),
                        y = top + laneHeight - (laneHeight * value.coerceIn(0f, 1f)),
                    )
                }
                val path = Path().apply {
                    moveTo(offsets.first().x, offsets.first().y)
                    for (i in 1 until offsets.size) {
                        val previous = offsets[i - 1]
                        val current = offsets[i]
                        val midX = (previous.x + current.x) / 2f
                        cubicTo(midX, previous.y, midX, current.y, current.x, current.y)
                    }
                }
                drawPath(path, color, style = Stroke(width = 6f, cap = StrokeCap.Round))
            }
            sorted.forEach { (timeMicros, value) ->
                val x = xFor(timeMicros)
                val y = top + laneHeight - (laneHeight * value.coerceIn(0f, 1f))
                drawCircle(color, radius = 4.5f, center = Offset(x, y))
            }
        }

        val curveHeight = h * 0.21f
        val laneHeight = h * 0.08f
        val zoomTop = h * 0.03f
        val speedTop = h * 0.29f
        val filterTop = h * 0.56f
        val formatTop = h * 0.66f
        val optimizeTop = h * 0.76f
        val stabilizeTop = h * 0.86f

        if (trimInMicros > 0L || trimOutMicros > 0L) {
            val trimStartX = xFor(trimInMicros)
            val trimEndX = xFor(trimOutMicros.takeIf { it > trimInMicros } ?: durationMicros)
            drawRect(
                color = TimelineColors.Trim.copy(alpha = 0.18f),
                topLeft = Offset(trimStartX, 0f),
                size = Size((trimEndX - trimStartX).coerceAtLeast(2f), h),
            )
            drawLine(
                color = TimelineColors.Trim,
                start = Offset(trimStartX, 2f),
                end = Offset(trimStartX, h - 2f),
                strokeWidth = 3f,
            )
            if (trimOutMicros > trimInMicros) {
                drawLine(
                    color = TimelineColors.Trim,
                    start = Offset(trimEndX, 2f),
                    end = Offset(trimEndX, h - 2f),
                    strokeWidth = 3f,
                )
            }
        }

        val zoomPoints = when {
            followKeyframes.isNotEmpty() -> followKeyframes.map { keyframe ->
                keyframe.playheadMicros to ((keyframe.zoomFactor - 1f) / 1.8f).coerceIn(0f, 1f)
            }
            zoomKeyframes.isNotEmpty() -> zoomKeyframes.map { keyframe ->
                keyframe.playheadMicros to ((keyframe.value - 1f) / 1.8f).coerceIn(0f, 1f)
            }
            else -> {
                val normalized = ((zoomFactor - 1f) / 1.8f).coerceIn(0f, 1f)
                listOf(0L to normalized, durationMicros to normalized)
            }
        }
        curve(zoomPoints, zoomTop, curveHeight, TimelineColors.Zoom)

        val speedPoints = if (speedKeyframes.isNotEmpty()) {
            speedKeyframes.map { keyframe ->
                keyframe.playheadMicros to ((keyframe.value - 0.25f) / 1.75f).coerceIn(0f, 1f)
            }
        } else {
            val speedNormalized = ((playbackSpeed - 0.25f) / 1.75f).coerceIn(0f, 1f)
            listOf(0L to speedNormalized, durationMicros to speedNormalized)
        }
        curve(
            points = speedPoints,
            top = speedTop,
            laneHeight = curveHeight,
            color = TimelineColors.Speed,
        )

        lane(
            top = filterTop,
            laneHeight = laneHeight,
            color = TimelineColors.Filter,
            normalized = if (activeFilter == FilterPreset.NONE) 0f else (filterIntensity / 2f).coerceIn(0f, 1f),
        )
        lane(
            top = formatTop,
            laneHeight = laneHeight,
            color = TimelineColors.Format,
            normalized = if (aspectCrop == AspectRatio.ORIGINAL) 0f else 1f,
        )
        lane(
            top = optimizeTop,
            laneHeight = laneHeight,
            color = TimelineColors.Optimize,
            normalized = if (autoOptimizeEnabled) 1f else 0f,
        )
        if (stabilizationEnabled && stabilizationKeyframes.isNotEmpty()) {
            curve(
                points = stabilizationKeyframes.map { keyframe ->
                    keyframe.playheadMicros to keyframe.intensity.coerceIn(0f, 1f)
                },
                top = stabilizeTop,
                laneHeight = laneHeight,
                color = TimelineColors.Stabilize,
            )
        } else {
            lane(
                top = stabilizeTop,
                laneHeight = laneHeight,
                color = TimelineColors.Stabilize,
                normalized = if (stabilizationEnabled) 1f else 0f,
            )
        }
        if (textOverlay != null) {
            val startX = xFor(textOverlay.startMicros)
            val endX = xFor(textOverlay.endMicros.coerceAtMost(durationMicros))
            drawRect(
                color = TimelineColors.Text.copy(alpha = 0.82f),
                topLeft = Offset(startX, h - 14f),
                size = Size((endX - startX).coerceAtLeast(5f), 5f),
            )
        }
        if (stickerOverlay != null) {
            val startX = xFor(stickerOverlay.startMicros)
            val endX = xFor(stickerOverlay.endMicros.coerceAtMost(durationMicros))
            drawRect(
                color = TimelineColors.Sticker.copy(alpha = 0.9f),
                topLeft = Offset(startX, h - 7f),
                size = Size((endX - startX).coerceAtLeast(5f), 5f),
            )
        }

        drawRect(
            color = Color.White.copy(alpha = 0.18f),
            style = Stroke(width = 1f),
        )
    }
}

private object TimelineColors {
    val Trim = Color(0xFFFFD54F)
    val Zoom = Color(0xFFB26BFF)
    val Speed = Color(0xFFFF8A3D)
    val Filter = Color(0xFF55D47A)
    val Format = Color(0xFF3FC7FF)
    val Optimize = Color(0xFF2DE2C5)
    val Stabilize = Color(0xFFFF5C8A)
    val Text = Color(0xFFEDEDED)
    val Sticker = Color(0xFFFFC857)
}

private fun formatTime(ms: Long): String {
    if (ms < 0) return "00:00"
    val totalSec = ms / 1000
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}
