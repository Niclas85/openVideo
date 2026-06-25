package com.openvideo.feature.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openvideo.core.model.AspectRatio
import com.openvideo.core.model.FilterPreset
import com.openvideo.feature.editor.ContextAction
import com.openvideo.feature.editor.Selection

@Composable
fun ContextMenuSheet(
    hasVideo: Boolean,
    selection: Selection?,
    audioMuted: Boolean,
    zoomFactor: Float,
    activeFilter: FilterPreset,
    filterIntensity: Float,
    playbackSpeed: Float,
    aspectCrop: AspectRatio,
    textOverlay: String?,
    followObjectActive: Boolean,
    detecting: Boolean,
    onAction: (ContextAction) -> Unit,
    onZoomChange: (Float) -> Unit,
    onIntensityChange: (Float) -> Unit,
    onSpeedChange: (Float) -> Unit,
    onAspectChange: (AspectRatio) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!hasVideo) return

    val filters = listOf(
        FilterPreset.NONE to "Kein",
        FilterPreset.WARM to "Warm",
        FilterPreset.COOL to "Kuehl",
        FilterPreset.VIVID to "Vivid",
        FilterPreset.MONO to "Mono",
        FilterPreset.VINTAGE to "Vintage",
        FilterPreset.FADE to "Fade",
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xFF16171C))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Header(selection = selection)

        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                QuickActionButton(
                    label = when {
                        detecting -> "Suche..."
                        followObjectActive -> "Folgen aus"
                        else -> "Folgen"
                    },
                    icon = Icons.Default.CenterFocusStrong,
                    active = followObjectActive || detecting,
                    contentDescription = "action_follow",
                    onClick = { onAction(ContextAction.FollowObject) },
                )
            }
            item {
                QuickActionButton(
                    label = if (audioMuted) "Ton an" else "Ton aus",
                    icon = if (audioMuted) Icons.Default.VolumeUp else Icons.Default.VolumeOff,
                    active = audioMuted,
                    contentDescription = "action_mute",
                    onClick = { onAction(ContextAction.RemoveAudio) },
                )
            }
            item {
                QuickActionButton(
                    label = if (textOverlay == null) "Text" else "Text aus",
                    icon = Icons.Default.TextFields,
                    active = textOverlay != null,
                    contentDescription = "action_text",
                    onClick = { onAction(ContextAction.AddText) },
                )
            }
        }

        ControlBlock(
            title = "Zoom",
            value = "%.2fx".format(zoomFactor),
        ) {
            Slider(
                value = zoomFactor,
                onValueChange = onZoomChange,
                valueRange = 1f..5f,
                modifier = Modifier.semantics { contentDescription = "zoom_slider" },
            )
        }

        ControlBlock(
            title = "Tempo",
            value = "%.2fx".format(playbackSpeed),
        ) {
            Slider(
                value = playbackSpeed,
                onValueChange = onSpeedChange,
                valueRange = 0.25f..4f,
                steps = 14,
                modifier = Modifier.semantics { contentDescription = "speed_slider" },
            )
        }

        ControlBlock(title = "Format", value = aspectCrop.displayName) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AspectRatio.entries.forEach { ar ->
                    item {
                        FilterChip(
                            selected = ar == aspectCrop,
                            onClick = { onAspectChange(ar) },
                            label = { Text(ar.displayName) },
                            modifier = Modifier.semantics {
                                contentDescription = "aspect_${ar.name.lowercase()}"
                            },
                        )
                    }
                }
            }
        }

        ControlBlock(
            title = "Filter",
            value = filters.firstOrNull { it.first == activeFilter }?.second.orEmpty(),
        ) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                filters.forEach { (preset, label) ->
                    item {
                        FilterChip(
                            selected = preset == activeFilter,
                            onClick = { onAction(ContextAction.ApplyFilter(preset)) },
                            label = { Text(label) },
                            modifier = Modifier.semantics {
                                contentDescription = "filter_${preset.name.lowercase()}"
                            },
                        )
                    }
                }
            }

            if (activeFilter != FilterPreset.NONE) {
                Text(
                    text = "Intensitaet ${"%.0f".format(filterIntensity * 100)}%",
                    color = Color(0xFFE8E8EA),
                    fontSize = 13.sp,
                )
                Slider(
                    value = filterIntensity,
                    onValueChange = onIntensityChange,
                    valueRange = 0f..2f,
                    modifier = Modifier.semantics { contentDescription = "intensity_slider" },
                )
            }
        }
    }
}

@Composable
private fun Header(selection: Selection?) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = "Bearbeiten",
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
            fontSize = 18.sp,
        )
        Text(
            text = if (selection == null) "Fokus: Mitte" else "Fokus: Auswahl",
            color = Color(0xFFB9BBC6),
            fontSize = 13.sp,
        )
    }
}

@Composable
private fun QuickActionButton(
    label: String,
    icon: ImageVector,
    active: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val colors = if (active) {
        ButtonDefaults.buttonColors(
            containerColor = Color(0xFFB4F06A),
            contentColor = Color(0xFF101114),
        )
    } else {
        ButtonDefaults.buttonColors(
            containerColor = Color(0xFF2B2D35),
            contentColor = Color.White,
        )
    }

    Button(
        onClick = onClick,
        colors = colors,
        modifier = Modifier.semantics { this.contentDescription = contentDescription },
    ) {
        Icon(icon, contentDescription = null)
        Text(
            text = label,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

@Composable
private fun ControlBlock(
    title: String,
    value: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                color = Color.White,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
            )
            Text(
                text = value,
                color = Color(0xFFB9BBC6),
                fontSize = 13.sp,
            )
        }
        content()
    }
}
