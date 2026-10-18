package com.openvideo.feature.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import com.openvideo.core.model.ColorAdjustments
import com.openvideo.core.model.FilterPreset
import com.openvideo.core.model.OverlayPosition
import com.openvideo.core.model.TextFont
import com.openvideo.feature.editor.ContextAction
import com.openvideo.feature.editor.EditorPreset
import com.openvideo.feature.editor.Selection
import com.openvideo.feature.editor.StickerOverlayState
import com.openvideo.feature.editor.TextOverlayState
import com.openvideo.feature.editor.TrackingQuality
import com.openvideo.feature.editor.formatMicros

@Composable
fun ContextMenuSheet(
    hasVideo: Boolean,
    selection: Selection?,
    audioMuted: Boolean,
    zoomFactor: Float,
    zoomKeyframeCount: Int,
    activeFilter: FilterPreset,
    filterIntensity: Float,
    colorAdjustments: ColorAdjustments,
    playbackSpeed: Float,
    speedKeyframeCount: Int,
    aspectCrop: AspectRatio,
    trimInMicros: Long,
    trimOutMicros: Long,
    textOverlay: TextOverlayState?,
    stickerOverlay: StickerOverlayState?,
    autoOptimizeEnabled: Boolean,
    stabilizationEnabled: Boolean,
    followObjectActive: Boolean,
    detecting: Boolean,
    previewOriginal: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    trackingQuality: TrackingQuality?,
    processingProgressPercent: Int?,
    processingLabel: String?,
    onAction: (ContextAction) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onToggleOriginalPreview: () -> Unit,
    onPreset: (EditorPreset) -> Unit,
    onZoomChange: (Float) -> Unit,
    onAddZoomKeyframe: () -> Unit,
    onSmoothZoomKeyframes: () -> Unit,
    onIntensityChange: (Float) -> Unit,
    onColorAdjustmentsChange: (ColorAdjustments) -> Unit,
    onSpeedChange: (Float) -> Unit,
    onAddSpeedKeyframe: () -> Unit,
    onSmoothSpeedKeyframes: () -> Unit,
    onAspectChange: (AspectRatio) -> Unit,
    onMarkTrimIn: () -> Unit,
    onMarkTrimOut: () -> Unit,
    onClearTrim: () -> Unit,
    onResetZoom: () -> Unit,
    onResetSpeed: () -> Unit,
    onResetFilter: () -> Unit,
    onResetFormat: () -> Unit,
    onTextChange: (String) -> Unit,
    onTextSizeChange: (Float) -> Unit,
    onTextPositionChange: (OverlayPosition) -> Unit,
    onTextFontChange: (TextFont) -> Unit,
    onTextStartToPlayhead: () -> Unit,
    onTextEndToPlayhead: () -> Unit,
    onStickerChange: (String) -> Unit,
    onStickerSizeChange: (Float) -> Unit,
    onStickerPositionChange: (OverlayPosition) -> Unit,
    onStickerStartToPlayhead: () -> Unit,
    onStickerEndToPlayhead: () -> Unit,
    onContinuousEditFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!hasVideo) return
    val optimizeBusy = processingLabel == "Optimieren"
    val stabilizeBusy = processingLabel == "Stabilisieren"
    val progressText = processingProgressPercent?.let { percent ->
        "${processingLabel ?: "Verarbeitung"} ${percent.coerceIn(0, 100)}%"
    }

    val filters = listOf(
        FilterPreset.NONE to "Kein",
        FilterPreset.NATURAL to "Natürlich",
        FilterPreset.WARM to "Warm",
        FilterPreset.COOL to "Kühl",
        FilterPreset.VIVID to "Vivid",
        FilterPreset.PORTRAIT to "Porträt",
        FilterPreset.LANDSCAPE to "Landschaft",
        FilterPreset.NIGHT to "Nacht",
        FilterPreset.MONO to "Mono",
        FilterPreset.VINTAGE to "Vintage",
        FilterPreset.RETRO to "Retro",
        FilterPreset.FADE to "Fade",
        FilterPreset.CINEMA to "Cinema",
        FilterPreset.GOLD to "Gold",
        FilterPreset.TEAL to "Teal",
        FilterPreset.ROSE to "Rose",
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xFF11131A))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Header(selection = selection)

        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                QuickActionButton(
                    label = when {
                        detecting -> "Suche ${processingProgressPercent ?: 0}%"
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
                    label = "Zurueck",
                    icon = Icons.Default.CenterFocusStrong,
                    active = false,
                    enabled = canUndo,
                    accentColor = MenuColors.History,
                    contentDescription = "action_undo",
                    onClick = onUndo,
                )
            }
            item {
                QuickActionButton(
                    label = "Wieder",
                    icon = Icons.Default.CenterFocusStrong,
                    active = false,
                    enabled = canRedo,
                    accentColor = MenuColors.History,
                    contentDescription = "action_redo",
                    onClick = onRedo,
                )
            }
            item {
                QuickActionButton(
                    label = if (previewOriginal) "Bearbeitet" else "Original",
                    icon = Icons.Default.CenterFocusStrong,
                    active = previewOriginal,
                    accentColor = MenuColors.Preview,
                    contentDescription = "action_original_preview",
                    onClick = onToggleOriginalPreview,
                )
            }
            item {
                QuickActionButton(
                    label = "Bild speichern",
                    icon = Icons.Default.IosShare,
                    active = false,
                    contentDescription = "action_export_frame",
                    onClick = { onAction(ContextAction.ExportFrame) },
                )
            }
            item {
                QuickActionButton(
                    label = "Originalbild",
                    icon = Icons.Default.IosShare,
                    active = false,
                    contentDescription = "action_export_original_frame",
                    onClick = { onAction(ContextAction.ExportOriginalFrame) },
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
            item {
                QuickActionButton(
                    label = if (stickerOverlay == null) "Sticker" else "Sticker aus",
                    icon = Icons.Default.CenterFocusStrong,
                    active = stickerOverlay != null,
                    accentColor = MenuColors.Sticker,
                    contentDescription = "action_sticker",
                    onClick = { onAction(ContextAction.AddSticker) },
                )
            }
            item {
                QuickActionButton(
                    label = when {
                        optimizeBusy -> "Optimiere ${processingProgressPercent ?: 0}%"
                        autoOptimizeEnabled -> "Optimiert"
                        else -> "Optimieren"
                    },
                    icon = Icons.Default.CenterFocusStrong,
                    active = autoOptimizeEnabled || optimizeBusy,
                    accentColor = MenuColors.Optimize,
                    contentDescription = "action_optimize",
                    onClick = { onAction(ContextAction.ToggleOptimize) },
                )
            }
            item {
                QuickActionButton(
                    label = when {
                        stabilizeBusy -> "Stabilisiere ${processingProgressPercent ?: 0}%"
                        stabilizationEnabled -> "Stabil"
                        else -> "Stabilisieren"
                    },
                    icon = Icons.Default.CenterFocusStrong,
                    active = stabilizationEnabled || stabilizeBusy,
                    accentColor = MenuColors.Stabilize,
                    contentDescription = "action_stabilize",
                    onClick = { onAction(ContextAction.ToggleStabilize) },
                )
            }
        }

        trackingQuality?.let { quality ->
            val qualityColor = when (quality) {
                TrackingQuality.GOOD -> Color(0xFF7CFF92)
                TrackingQuality.MEDIUM -> Color(0xFFFFD166)
                TrackingQuality.UNCERTAIN -> Color(0xFFFF6B6B)
            }
            Text(
                text = quality.displayName,
                color = qualityColor,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
                modifier = Modifier.semantics { contentDescription = "tracking_quality" },
            )
        }

        processingProgressPercent?.let { percent ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = progressText ?: "Verarbeitung ${percent.coerceIn(0, 100)}%",
                    color = Color(0xFFE8E8EA),
                    fontSize = 13.sp,
                )
                LinearProgressIndicator(
                    progress = { percent.coerceIn(0, 100) / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "processing_progress" },
                    color = Color(0xFFB4F06A),
                    trackColor = Color(0xFF30323A),
                )
            }
        }

        ControlBlock(title = "Presets", value = "", color = MenuColors.Preview) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EditorPreset.entries.forEach { preset ->
                    item {
                        FilterChip(
                            selected = false,
                            onClick = { onPreset(preset) },
                            label = { Text(preset.displayName) },
                            colors = chipColors(MenuColors.Preview),
                            modifier = Modifier.semantics {
                                contentDescription = "preset_${preset.name.lowercase()}"
                            },
                        )
                    }
                }
            }
        }

        ControlBlock(
            title = "Zoom",
            color = MenuColors.Zoom,
            value = if (zoomKeyframeCount > 0) {
                "%.2fx · %d Punkte".format(zoomFactor, zoomKeyframeCount)
            } else {
                "%.2fx".format(zoomFactor)
            },
        ) {
            Slider(
                value = zoomFactor,
                onValueChange = onZoomChange,
                onValueChangeFinished = onContinuousEditFinished,
                valueRange = 1f..5f,
                colors = sliderColors(MenuColors.Zoom),
                modifier = Modifier.semantics { contentDescription = "zoom_slider" },
            )
            KeyframeButtons(
                color = MenuColors.Zoom,
                setLabel = "Punkt setzen",
                smoothEnabled = zoomKeyframeCount >= 3,
                setDescription = "zoom_keyframe_set",
                smoothDescription = "zoom_keyframe_smooth",
                onSet = onAddZoomKeyframe,
                onSmooth = onSmoothZoomKeyframes,
            )
            ResetButton(
                label = "Zoom reset",
                color = MenuColors.Zoom,
                contentDescription = "zoom_reset",
                onClick = onResetZoom,
            )
        }

        ControlBlock(
            title = "Tempo",
            color = MenuColors.Speed,
            value = if (speedKeyframeCount > 0) {
                "%.2fx · %d Punkte".format(playbackSpeed, speedKeyframeCount)
            } else {
                "%.2fx".format(playbackSpeed)
            },
        ) {
            Slider(
                value = playbackSpeed,
                onValueChange = onSpeedChange,
                onValueChangeFinished = onContinuousEditFinished,
                valueRange = 0.25f..4f,
                steps = 14,
                colors = sliderColors(MenuColors.Speed),
                modifier = Modifier.semantics { contentDescription = "speed_slider" },
            )
            KeyframeButtons(
                color = MenuColors.Speed,
                setLabel = "Punkt setzen",
                smoothEnabled = speedKeyframeCount >= 3,
                setDescription = "speed_keyframe_set",
                smoothDescription = "speed_keyframe_smooth",
                onSet = onAddSpeedKeyframe,
                onSmooth = onSmoothSpeedKeyframes,
            )
            ResetButton(
                label = "Tempo reset",
                color = MenuColors.Speed,
                contentDescription = "speed_reset",
                onClick = onResetSpeed,
            )
        }

        ControlBlock(title = "Format", value = aspectCrop.displayName, color = MenuColors.Format) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AspectRatio.entries.forEach { ar ->
                    item {
                        FilterChip(
                            selected = ar == aspectCrop,
                            onClick = { onAspectChange(ar) },
                            label = { Text(ar.displayName) },
                            colors = chipColors(MenuColors.Format),
                            modifier = Modifier.semantics {
                                contentDescription = "aspect_${ar.name.lowercase()}"
                            },
                        )
                    }
                }
            }
            ResetButton(
                label = "Format reset",
                color = MenuColors.Format,
                contentDescription = "format_reset",
                onClick = onResetFormat,
            )
        }

        ControlBlock(
            title = "Schneiden",
            color = MenuColors.Trim,
            value = "${formatMicros(trimInMicros)} - ${trimOutMicros.takeIf { it > 0L }?.let(::formatMicros) ?: "Ende"}",
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onMarkTrimIn,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { contentDescription = "trim_in" },
                    colors = actionButtonColors(MenuColors.Trim),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                ) {
                    Text("Start")
                }
                Button(
                    onClick = onMarkTrimOut,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { contentDescription = "trim_out" },
                    colors = actionButtonColors(MenuColors.Trim),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                ) {
                    Text("Ende")
                }
                Button(
                    onClick = onClearTrim,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { contentDescription = "trim_clear" },
                    colors = actionButtonColors(MenuColors.Trim),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                ) {
                    Text("Reset")
                }
            }
        }

        textOverlay?.let { text ->
            ControlBlock(
                title = "Text",
                color = MenuColors.Text,
                value = "${text.font.displayName} · ${text.sizeSp}sp · ${text.position.displayName}",
            ) {
                OutlinedTextField(
                    value = text.text,
                    onValueChange = onTextChange,
                    singleLine = true,
                    label = { Text("Text") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "text_overlay_input" },
                )
                Text(
                    text = "Groesse ${text.sizeSp}sp",
                    color = Color(0xFFE8E8EA),
                    fontSize = 13.sp,
                )
                Slider(
                    value = text.sizeSp.toFloat(),
                    onValueChange = onTextSizeChange,
                    onValueChangeFinished = onContinuousEditFinished,
                    valueRange = 18f..96f,
                    colors = sliderColors(MenuColors.Text),
                    modifier = Modifier.semantics { contentDescription = "text_size_slider" },
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextFont.entries.forEach { font ->
                        item {
                            FilterChip(
                                selected = text.font == font,
                                onClick = { onTextFontChange(font) },
                                label = { Text(font.displayName) },
                                colors = chipColors(MenuColors.Text),
                                modifier = Modifier.semantics {
                                    contentDescription = "text_font_${font.name.lowercase()}"
                                },
                            )
                        }
                    }
                }
                PositionChips(
                    active = text.position,
                    color = MenuColors.Text,
                    prefix = "text_position",
                    onChange = onTextPositionChange,
                )
                RangeButtons(
                    color = MenuColors.Text,
                    startDescription = "text_start",
                    endDescription = "text_end",
                    onStart = onTextStartToPlayhead,
                    onEnd = onTextEndToPlayhead,
                )
            }
        }

        stickerOverlay?.let { sticker ->
            val stickers = listOf("⭐", "🔥", "❤️", "✅", "🎯", "🚀")
            ControlBlock(
                title = "Sticker",
                color = MenuColors.Sticker,
                value = "${sticker.sticker} · ${sticker.sizeSp}sp · ${sticker.position.displayName}",
            ) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    stickers.forEach { value ->
                        item {
                            FilterChip(
                                selected = sticker.sticker == value,
                                onClick = { onStickerChange(value) },
                                label = { Text(value) },
                                colors = chipColors(MenuColors.Sticker),
                                modifier = Modifier.semantics {
                                    contentDescription = "sticker_$value"
                                },
                            )
                        }
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("STAR", "FIRE", "HEART", "OK", "TARGET", "GO", "WOW", "NEW", "SALE", "LIKE").forEach { value ->
                        item {
                            FilterChip(
                                selected = sticker.sticker == value,
                                onClick = { onStickerChange(value) },
                                label = { Text(value) },
                                colors = chipColors(MenuColors.Sticker),
                                modifier = Modifier.semantics {
                                    contentDescription = "sticker_ascii_${value.lowercase()}"
                                },
                            )
                        }
                    }
                }
                Text(
                    text = "Groesse ${sticker.sizeSp}sp",
                    color = Color(0xFFE8E8EA),
                    fontSize = 13.sp,
                )
                Slider(
                    value = sticker.sizeSp.toFloat(),
                    onValueChange = onStickerSizeChange,
                    onValueChangeFinished = onContinuousEditFinished,
                    valueRange = 32f..120f,
                    colors = sliderColors(MenuColors.Sticker),
                    modifier = Modifier.semantics { contentDescription = "sticker_size_slider" },
                )
                PositionChips(
                    active = sticker.position,
                    color = MenuColors.Sticker,
                    prefix = "sticker_position",
                    onChange = onStickerPositionChange,
                )
                RangeButtons(
                    color = MenuColors.Sticker,
                    startDescription = "sticker_start",
                    endDescription = "sticker_end",
                    onStart = onStickerStartToPlayhead,
                    onEnd = onStickerEndToPlayhead,
                )
            }
        }

        ControlBlock(
            title = "Filter",
            color = MenuColors.Filter,
            value = filters.firstOrNull { it.first == activeFilter }?.second.orEmpty(),
        ) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                filters.forEach { (preset, label) ->
                    item {
                        FilterChip(
                            selected = preset == activeFilter,
                            onClick = { onAction(ContextAction.ApplyFilter(preset)) },
                            label = { Text(label) },
                            colors = chipColors(MenuColors.Filter),
                            modifier = Modifier.semantics {
                                contentDescription = "filter_${preset.name.lowercase()}"
                            },
                        )
                    }
                }
            }

            if (activeFilter != FilterPreset.NONE) {
                Text(
                    text = "Preset-Intensität ${"%.0f".format(filterIntensity * 100)}%",
                    color = Color(0xFFE8E8EA),
                    fontSize = 13.sp,
                )
                Slider(
                    value = filterIntensity,
                    onValueChange = onIntensityChange,
                    onValueChangeFinished = onContinuousEditFinished,
                    valueRange = 0f..2f,
                    colors = sliderColors(MenuColors.Filter),
                    modifier = Modifier.semantics { contentDescription = "intensity_slider" },
                )
            }
            Text(
                text = "Feinabstimmung",
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
            AdjustmentSlider(
                label = "Belichtung",
                value = colorAdjustments.exposure,
                contentDescription = "adjustment_exposure",
                color = MenuColors.Filter,
                onValueChange = {
                    onColorAdjustmentsChange(colorAdjustments.copy(exposure = it))
                },
                onValueChangeFinished = onContinuousEditFinished,
            )
            AdjustmentSlider(
                label = "Kontrast",
                value = colorAdjustments.contrast,
                contentDescription = "adjustment_contrast",
                color = MenuColors.Filter,
                onValueChange = {
                    onColorAdjustmentsChange(colorAdjustments.copy(contrast = it))
                },
                onValueChangeFinished = onContinuousEditFinished,
            )
            AdjustmentSlider(
                label = "Sättigung",
                value = colorAdjustments.saturation,
                contentDescription = "adjustment_saturation",
                color = MenuColors.Filter,
                onValueChange = {
                    onColorAdjustmentsChange(colorAdjustments.copy(saturation = it))
                },
                onValueChangeFinished = onContinuousEditFinished,
            )
            AdjustmentSlider(
                label = "Temperatur",
                value = colorAdjustments.temperature,
                contentDescription = "adjustment_temperature",
                color = MenuColors.Filter,
                onValueChange = {
                    onColorAdjustmentsChange(colorAdjustments.copy(temperature = it))
                },
                onValueChangeFinished = onContinuousEditFinished,
            )
            AdjustmentSlider(
                label = "Farbton",
                value = colorAdjustments.tint,
                contentDescription = "adjustment_tint",
                color = MenuColors.Filter,
                onValueChange = {
                    onColorAdjustmentsChange(colorAdjustments.copy(tint = it))
                },
                onValueChangeFinished = onContinuousEditFinished,
            )
            AdjustmentSlider(
                label = "Verblassen",
                value = colorAdjustments.fade,
                valueRange = 0f..1f,
                signedValue = false,
                contentDescription = "adjustment_fade",
                color = MenuColors.Filter,
                onValueChange = {
                    onColorAdjustmentsChange(colorAdjustments.copy(fade = it))
                },
                onValueChangeFinished = onContinuousEditFinished,
            )
            ResetButton(
                label = "Filter und Korrekturen zurücksetzen",
                color = MenuColors.Filter,
                contentDescription = "filter_reset",
                onClick = onResetFilter,
            )
        }
    }
}

@Composable
private fun AdjustmentSlider(
    label: String,
    value: Float,
    contentDescription: String,
    color: Color,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    valueRange: ClosedFloatingPointRange<Float> = -1f..1f,
    signedValue: Boolean = true,
) {
    val percent = (value * 100f).toInt()
    val formattedValue = if (signedValue && percent > 0) "+$percent%" else "$percent%"
    Text(
        text = "$label $formattedValue",
        color = Color(0xFFE8E8EA),
        fontSize = 13.sp,
    )
    Slider(
        value = value,
        onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished,
        valueRange = valueRange,
        colors = sliderColors(color),
        modifier = Modifier.semantics { this.contentDescription = contentDescription },
    )
}

@Composable
private fun KeyframeButtons(
    color: Color,
    setLabel: String,
    smoothEnabled: Boolean,
    setDescription: String,
    smoothDescription: String,
    onSet: () -> Unit,
    onSmooth: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Button(
            onClick = onSet,
            modifier = Modifier
                .weight(1f)
                .semantics { contentDescription = setDescription },
            colors = ButtonDefaults.buttonColors(
                containerColor = color.copy(alpha = 0.28f),
                contentColor = Color.White,
            ),
            shape = RoundedCornerShape(8.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
        ) {
            Text(setLabel)
        }
        Button(
            onClick = onSmooth,
            enabled = smoothEnabled,
            modifier = Modifier
                .weight(1f)
                .semantics { contentDescription = smoothDescription },
            colors = ButtonDefaults.buttonColors(
                containerColor = color,
                contentColor = Color(0xFF101114),
                disabledContainerColor = Color(0xFF25272E),
                disabledContentColor = Color(0xFF777A84),
            ),
            shape = RoundedCornerShape(8.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
        ) {
            Text("Glätten")
        }
    }
}

@Composable
private fun RangeButtons(
    color: Color,
    startDescription: String,
    endDescription: String,
    onStart: () -> Unit,
    onEnd: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Button(
            onClick = onStart,
            modifier = Modifier
                .weight(1f)
                .semantics { contentDescription = startDescription },
            colors = actionButtonColors(color),
            shape = RoundedCornerShape(8.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
        ) {
            Text("Start hier")
        }
        Button(
            onClick = onEnd,
            modifier = Modifier
                .weight(1f)
                .semantics { contentDescription = endDescription },
            colors = actionButtonColors(color),
            shape = RoundedCornerShape(8.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
        ) {
            Text("Ende hier")
        }
    }
}

@Composable
private fun ResetButton(
    label: String,
    color: Color,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { this.contentDescription = contentDescription },
        colors = ButtonDefaults.buttonColors(
            containerColor = color.copy(alpha = 0.18f),
            contentColor = Color.White,
        ),
        shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(label)
    }
}

@Composable
private fun PositionChips(
    active: OverlayPosition,
    color: Color,
    prefix: String,
    onChange: (OverlayPosition) -> Unit,
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OverlayPosition.entries.forEach { position ->
            item {
                FilterChip(
                    selected = active == position,
                    onClick = { onChange(position) },
                    label = { Text(position.displayName) },
                    colors = chipColors(color),
                    modifier = Modifier.semantics {
                        contentDescription = "${prefix}_${position.name.lowercase()}"
                    },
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
    enabled: Boolean = true,
    accentColor: Color = Color(0xFFB4F06A),
    contentDescription: String,
    onClick: () -> Unit,
) {
    val colors = if (active) {
        ButtonDefaults.buttonColors(
            containerColor = accentColor,
            contentColor = Color(0xFF101114),
            disabledContainerColor = Color(0xFF252A33),
            disabledContentColor = Color(0xFF69707E),
        )
    } else {
        ButtonDefaults.buttonColors(
            containerColor = Color(0xFF242832),
            contentColor = Color.White,
            disabledContainerColor = Color(0xFF1E222B),
            disabledContentColor = Color(0xFF69707E),
        )
    }

    Button(
        onClick = onClick,
        enabled = enabled,
        colors = colors,
        shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        modifier = Modifier
            .heightIn(min = 40.dp)
            .semantics { this.contentDescription = contentDescription },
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
    color: Color,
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
                color = color,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
            )
            Text(
                text = value,
                color = color.copy(alpha = 0.82f),
                fontSize = 13.sp,
            )
        }
        content()
    }
}

@Composable
private fun sliderColors(color: Color) = SliderDefaults.colors(
    thumbColor = color,
    activeTrackColor = color,
    inactiveTrackColor = color.copy(alpha = 0.24f),
    activeTickColor = Color(0xFF101114),
    inactiveTickColor = color.copy(alpha = 0.34f),
)

@Composable
private fun chipColors(color: Color) = FilterChipDefaults.filterChipColors(
    selectedContainerColor = color.copy(alpha = 0.9f),
    selectedLabelColor = Color(0xFF101114),
    containerColor = color.copy(alpha = 0.14f),
    labelColor = Color.White,
)

@Composable
private fun actionButtonColors(color: Color) = ButtonDefaults.buttonColors(
    containerColor = color.copy(alpha = 0.24f),
    contentColor = Color.White,
)

private object MenuColors {
    val History = Color(0xFFE8E8EA)
    val Preview = Color(0xFFB4F06A)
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
