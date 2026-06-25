package com.openvideo.feature.editor.ui

import androidx.annotation.OptIn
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
import androidx.compose.material3.Slider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.openvideo.feature.editor.TimelineState
import kotlinx.coroutines.delay

@OptIn(UnstableApi::class)
@Composable
fun TimelinePanel(
    player: Player,
    hasVideo: Boolean,
    onTogglePlayPause: () -> Unit,
    state: TimelineState,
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

    val effectivePos = if (scrubbing) scrubPosition.toLong() else positionMs
    val effectiveDuration = durationMs.coerceAtLeast(1L)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xFF1A1A1E))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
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
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = "timeline_scrubber" },
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = { player.seekTo((player.currentPosition - 10_000L).coerceAtLeast(0L)) },
                enabled = hasVideo,
                modifier = Modifier.semantics { contentDescription = "skip_back" },
            ) {
                Icon(Icons.Default.Replay10, contentDescription = "10 Sek. zurück", tint = Color.White)
            }
            IconButton(
                onClick = onTogglePlayPause,
                enabled = hasVideo,
                modifier = Modifier
                    .size(64.dp)
                    .semantics { contentDescription = if (isPlaying) "pause" else "play" },
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(40.dp),
                )
            }
            IconButton(
                onClick = {
                    val target = (player.currentPosition + 10_000L)
                        .coerceAtMost(player.duration.coerceAtLeast(0L))
                    player.seekTo(target)
                },
                enabled = hasVideo,
                modifier = Modifier.semantics { contentDescription = "skip_forward" },
            ) {
                Icon(Icons.Default.Forward10, contentDescription = "10 Sek. vor", tint = Color.White)
            }
        }

        if (!hasVideo) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp),
            )
        }
    }
}

private fun formatTime(ms: Long): String {
    if (ms < 0) return "00:00"
    val totalSec = ms / 1000
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}
