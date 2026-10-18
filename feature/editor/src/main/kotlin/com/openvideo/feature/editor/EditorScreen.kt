package com.openvideo.feature.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.openvideo.core.model.FilterPreset
import com.openvideo.feature.editor.ui.ContextMenuSheet
import com.openvideo.feature.editor.ui.PreviewSurface
import com.openvideo.feature.editor.ui.TimelinePanel
import com.openvideo.feature.editor.ui.TopActionBar
import java.text.DateFormat
import java.util.Date

@Composable
fun EditorScreen(
    viewModel: EditorViewModel = viewModel(),
    onImportClick: () -> Unit = {},
    onLoadTestVideo: () -> Unit = viewModel::loadTestVideo,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val player by viewModel.players.collectAsStateWithLifecycle()
    val configuration = LocalConfiguration.current
    val isExpandedWidth = configuration.smallestScreenWidthDp >= 600 ||
        configuration.screenWidthDp >= 840

    val snackbarHostState = remember { SnackbarHostState() }
    var exportDialogOpen by remember { mutableStateOf(false) }
    var projectDialogOpen by remember { mutableStateOf(false) }
    var exportName by rememberSaveable { mutableStateOf("mein_video") }
    var renameId by remember { mutableStateOf<String?>(null) }
    var renameName by remember { mutableStateOf("") }
    var deleteId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is EditorEvent.ShowToast -> snackbarHostState.showSnackbar(event.message)
                else -> {}
            }
        }
    }

    Scaffold(
        topBar = {
            TopActionBar(
                onImport = onImportClick,
                onLoadProject = {
                    viewModel.refreshSavedProjects()
                    projectDialogOpen = true
                },
                onSaveProject = viewModel::onSaveProject,
                onExport = { exportName = state.project?.name ?: "mein_video"; exportDialogOpen = true },
                onCancelExport = viewModel::cancelExport,
                exporting = state.exporting,
                progressPercent = state.exportProgressPercent,
                saveStatus = state.saveStatus,
                canExport = state.project != null,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = Color(0xFF090A0F),
        contentColor = Color.White,
    ) { padding ->
        if (projectDialogOpen) {
            AlertDialog(
                onDismissRequest = { projectDialogOpen = false },
                title = { Text("Projekt laden") },
                text = {
                    if (state.savedProjects.isEmpty() && state.trashedProjects.isEmpty()) {
                        Text("Noch keine gespeicherten Projekte vorhanden.")
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 420.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            state.savedProjects.forEach { project ->
                                Column {
                                TextButton(
                                    onClick = {
                                        viewModel.loadSavedProject(project.id)
                                        projectDialogOpen = false
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .semantics {
                                            contentDescription = "load_saved_project_${project.id}"
                                        },
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Text(project.name)
                                        Text(
                                            text = project.modifiedAtMillis.asProjectDate(),
                                            color = Color(0xFF8F94A3),
                                        )
                                    }
                                }
                                Row {
                                    TextButton(onClick = { renameId = project.id; renameName = project.name }) { Text("Umbenennen") }
                                    TextButton(onClick = { viewModel.duplicateProject(project.id) }) { Text("Kopie") }
                                    TextButton(onClick = { deleteId = project.id }) { Text("Löschen") }
                                }
                                }
                            }
                            if (state.trashedProjects.isNotEmpty()) {
                                Text("Papierkorb")
                                state.trashedProjects.forEach { project ->
                                    TextButton(onClick = { viewModel.restoreProject(project.id) }) {
                                        Text("Wiederherstellen: ${project.name}")
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    if (state.canRestoreProject) {
                        TextButton(onClick = viewModel::restoreDeletedProject) { Text("Löschen rückgängig") }
                    }
                    TextButton(onClick = { projectDialogOpen = false }) {
                        Text("Schließen")
                    }
                },
            )
        }

        renameId?.let { id ->
            AlertDialog(onDismissRequest = { renameId = null }, title = { Text("Projekt umbenennen") },
                text = { OutlinedTextField(value = renameName, onValueChange = { renameName = it.take(100) },
                    singleLine = true, label = { Text("Projektname") }) },
                confirmButton = { TextButton(enabled = renameName.isNotBlank(), onClick = {
                    viewModel.renameProject(id, renameName); renameId = null
                }) { Text("Speichern") } },
                dismissButton = { TextButton(onClick = { renameId = null }) { Text("Abbrechen") } })
        }
        deleteId?.let { id ->
            AlertDialog(onDismissRequest = { deleteId = null }, title = { Text("Projekt löschen?") },
                text = { Text("Das Projekt wird in den Papierkorb verschoben. Das Quellvideo bleibt unverändert.") },
                confirmButton = { TextButton(onClick = { viewModel.deleteProject(id); deleteId = null }) { Text("In Papierkorb") } },
                dismissButton = { TextButton(onClick = { deleteId = null }) { Text("Abbrechen") } })
        }

        if (exportDialogOpen) {
            AlertDialog(
                onDismissRequest = { if (!state.exporting) exportDialogOpen = false },
                title = { Text("Video exportieren") },
                text = {
                    Column {
                    OutlinedTextField(
                        value = exportName,
                        onValueChange = { exportName = it },
                        singleLine = true,
                        label = { Text("Dateiname") },
                        suffix = { Text(".mp4") },
                    )
                    Text("Bitte die App während des Exports geöffnet lassen. Du kannst den Export jederzeit oben abbrechen.")
                    }
                },
                confirmButton = {
                    Button(
                        enabled = !state.exporting,
                        onClick = {
                            viewModel.onExport(exportName)
                            exportDialogOpen = false
                        },
                    ) {
                        Text("Exportieren")
                    }
                },
                dismissButton = {
                    TextButton(
                        enabled = !state.exporting,
                        onClick = { exportDialogOpen = false },
                    ) {
                        Text("Abbrechen")
                    }
                },
            )
        }

        val content = Modifier
            .fillMaxSize()
            .padding(padding)
            .safeDrawingPadding()

        if (isExpandedWidth) {
            Row(content) {
                Column(modifier = Modifier.weight(1f)) {
                    PreviewSurface(
                        player = player,
                        hasVideo = state.project != null,
                        detectedBoxes = if (state.previewOriginal) emptyList() else state.detectedBoxes,
                        selectedBoxIndex = if (state.previewOriginal) null else state.followingBoxIndex,
                        selectedPoint = if (state.previewOriginal) null else state.selection?.focusPoint,
                        aspectCrop = if (state.previewOriginal) com.openvideo.core.model.AspectRatio.ORIGINAL else state.aspectCrop,
                        filterActive = !state.previewOriginal &&
                            (state.activeFilter != FilterPreset.NONE ||
                                !state.colorAdjustments.isNeutral),
                        onTapAt = viewModel::onPreviewTap,
                        onDetectionTap = viewModel::onDetectionTap,
                        onImportClick = onImportClick,
                        onLoadTestVideo = onLoadTestVideo,
                        onTogglePlayPause = viewModel::togglePlayPause,
                        modifier = Modifier.weight(1f),
                    )
                    TimelinePanel(
                        player = player,
                        hasVideo = state.project != null,
                        onTogglePlayPause = viewModel::togglePlayPause,
                        state = state.timeline,
                        trimInMicros = state.trimInMicros,
                        trimOutMicros = state.trimOutMicros,
                        zoomFactor = state.zoomFactor,
                        zoomKeyframes = state.zoomKeyframes,
                        followKeyframes = state.calculatedFollowKeyframes,
                        stabilizationKeyframes = state.stabilizationKeyframes,
                        playbackSpeed = state.playbackSpeed,
                        speedKeyframes = state.speedKeyframes,
                        activeFilter = state.activeFilter,
                        filterIntensity = state.filterIntensity,
                        aspectCrop = state.aspectCrop,
                        autoOptimizeEnabled = state.autoOptimizeEnabled,
                        stabilizationEnabled = state.stabilizationEnabled,
                        textOverlay = state.textOverlay,
                        stickerOverlay = state.stickerOverlay,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(0.4f)
                        .verticalScroll(rememberScrollState()),
                ) {
                    ContextMenuSheet(
                        hasVideo = state.project != null,
                        selection = state.selection,
                        audioMuted = state.audioMuted,
                        zoomFactor = state.zoomFactor,
                        zoomKeyframeCount = state.zoomKeyframes.size,
                        activeFilter = state.activeFilter,
                        filterIntensity = state.filterIntensity,
                        colorAdjustments = state.colorAdjustments,
                        playbackSpeed = state.playbackSpeed,
                        speedKeyframeCount = state.speedKeyframes.size,
                        aspectCrop = state.aspectCrop,
                        trimInMicros = state.trimInMicros,
                        trimOutMicros = state.trimOutMicros,
                        textOverlay = state.textOverlay,
                        stickerOverlay = state.stickerOverlay,
                        autoOptimizeEnabled = state.autoOptimizeEnabled,
                        stabilizationEnabled = state.stabilizationEnabled,
                        followObjectActive = state.detectedBoxes.isNotEmpty(),
                        detecting = state.detecting,
                        previewOriginal = state.previewOriginal,
                        canUndo = state.canUndo,
                        canRedo = state.canRedo,
                        trackingQuality = state.trackingQuality,
                        processingProgressPercent = state.processingProgressPercent,
                        processingLabel = state.processingLabel,
                        onAction = viewModel::onContextAction,
                        onUndo = viewModel::undo,
                        onRedo = viewModel::redo,
                        onToggleOriginalPreview = viewModel::toggleOriginalPreview,
                        onPreset = viewModel::applyPreset,
                        onZoomChange = viewModel::setZoomFactor,
                        onAddZoomKeyframe = viewModel::addZoomKeyframe,
                        onSmoothZoomKeyframes = viewModel::smoothZoomKeyframes,
                        onIntensityChange = viewModel::setFilterIntensity,
                        onColorAdjustmentsChange = viewModel::setColorAdjustments,
                        onSpeedChange = viewModel::setSpeed,
                        onAddSpeedKeyframe = viewModel::addSpeedKeyframe,
                        onSmoothSpeedKeyframes = viewModel::smoothSpeedKeyframes,
                        onAspectChange = viewModel::setAspectCrop,
                        onMarkTrimIn = viewModel::markTrimIn,
                        onMarkTrimOut = viewModel::markTrimOut,
                        onClearTrim = viewModel::clearTrim,
                        onResetZoom = viewModel::resetZoom,
                        onResetSpeed = viewModel::resetSpeed,
                        onResetFilter = viewModel::resetFilter,
                        onResetFormat = viewModel::resetFormat,
                        onTextChange = viewModel::setTextOverlayText,
                        onTextSizeChange = viewModel::setTextOverlaySize,
                        onTextPositionChange = viewModel::setTextOverlayPosition,
                        onTextFontChange = viewModel::setTextOverlayFont,
                        onTextStartToPlayhead = viewModel::setTextOverlayStartToPlayhead,
                        onTextEndToPlayhead = viewModel::setTextOverlayEndToPlayhead,
                        onStickerChange = viewModel::setSticker,
                        onStickerSizeChange = viewModel::setStickerSize,
                        onStickerPositionChange = viewModel::setStickerPosition,
                        onStickerStartToPlayhead = viewModel::setStickerStartToPlayhead,
                        onStickerEndToPlayhead = viewModel::setStickerEndToPlayhead,
                        onContinuousEditFinished = viewModel::finishContinuousEdit,
                    )
                }
            }
        } else {
            // On compact phones the preview and timeline can consume almost the
            // whole height. Scroll the full editor so tools retain usable space.
            Column(
                content.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PreviewSurface(
                    player = player,
                    hasVideo = state.project != null,
                    detectedBoxes = if (state.previewOriginal) emptyList() else state.detectedBoxes,
                    selectedBoxIndex = if (state.previewOriginal) null else state.followingBoxIndex,
                    selectedPoint = if (state.previewOriginal) null else state.selection?.focusPoint,
                    aspectCrop = if (state.previewOriginal) com.openvideo.core.model.AspectRatio.ORIGINAL else state.aspectCrop,
                    filterActive = !state.previewOriginal &&
                        (state.activeFilter != FilterPreset.NONE ||
                            !state.colorAdjustments.isNeutral),
                    onTapAt = viewModel::onPreviewTap,
                    onDetectionTap = viewModel::onDetectionTap,
                    onImportClick = onImportClick,
                    onLoadTestVideo = onLoadTestVideo,
                    onTogglePlayPause = viewModel::togglePlayPause,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f),
                )
                TimelinePanel(
                    player = player,
                    hasVideo = state.project != null,
                    onTogglePlayPause = viewModel::togglePlayPause,
                    state = state.timeline,
                    trimInMicros = state.trimInMicros,
                    trimOutMicros = state.trimOutMicros,
                    zoomFactor = state.zoomFactor,
                    zoomKeyframes = state.zoomKeyframes,
                    followKeyframes = state.calculatedFollowKeyframes,
                    stabilizationKeyframes = state.stabilizationKeyframes,
                    playbackSpeed = state.playbackSpeed,
                    speedKeyframes = state.speedKeyframes,
                    activeFilter = state.activeFilter,
                    filterIntensity = state.filterIntensity,
                    aspectCrop = state.aspectCrop,
                    autoOptimizeEnabled = state.autoOptimizeEnabled,
                    stabilizationEnabled = state.stabilizationEnabled,
                    textOverlay = state.textOverlay,
                    stickerOverlay = state.stickerOverlay,
                    modifier = Modifier.fillMaxWidth(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(),
                ) {
                    ContextMenuSheet(
                        hasVideo = state.project != null,
                        selection = state.selection,
                        audioMuted = state.audioMuted,
                        zoomFactor = state.zoomFactor,
                        zoomKeyframeCount = state.zoomKeyframes.size,
                        activeFilter = state.activeFilter,
                        filterIntensity = state.filterIntensity,
                        colorAdjustments = state.colorAdjustments,
                        playbackSpeed = state.playbackSpeed,
                        speedKeyframeCount = state.speedKeyframes.size,
                        aspectCrop = state.aspectCrop,
                        trimInMicros = state.trimInMicros,
                        trimOutMicros = state.trimOutMicros,
                        textOverlay = state.textOverlay,
                        stickerOverlay = state.stickerOverlay,
                        autoOptimizeEnabled = state.autoOptimizeEnabled,
                        stabilizationEnabled = state.stabilizationEnabled,
                        followObjectActive = state.detectedBoxes.isNotEmpty(),
                        detecting = state.detecting,
                        previewOriginal = state.previewOriginal,
                        canUndo = state.canUndo,
                        canRedo = state.canRedo,
                        trackingQuality = state.trackingQuality,
                        processingProgressPercent = state.processingProgressPercent,
                        processingLabel = state.processingLabel,
                        onAction = viewModel::onContextAction,
                        onUndo = viewModel::undo,
                        onRedo = viewModel::redo,
                        onToggleOriginalPreview = viewModel::toggleOriginalPreview,
                        onPreset = viewModel::applyPreset,
                        onZoomChange = viewModel::setZoomFactor,
                        onAddZoomKeyframe = viewModel::addZoomKeyframe,
                        onSmoothZoomKeyframes = viewModel::smoothZoomKeyframes,
                        onIntensityChange = viewModel::setFilterIntensity,
                        onColorAdjustmentsChange = viewModel::setColorAdjustments,
                        onSpeedChange = viewModel::setSpeed,
                        onAddSpeedKeyframe = viewModel::addSpeedKeyframe,
                        onSmoothSpeedKeyframes = viewModel::smoothSpeedKeyframes,
                        onAspectChange = viewModel::setAspectCrop,
                        onMarkTrimIn = viewModel::markTrimIn,
                        onMarkTrimOut = viewModel::markTrimOut,
                        onClearTrim = viewModel::clearTrim,
                        onResetZoom = viewModel::resetZoom,
                        onResetSpeed = viewModel::resetSpeed,
                        onResetFilter = viewModel::resetFilter,
                        onResetFormat = viewModel::resetFormat,
                        onTextChange = viewModel::setTextOverlayText,
                        onTextSizeChange = viewModel::setTextOverlaySize,
                        onTextPositionChange = viewModel::setTextOverlayPosition,
                        onTextFontChange = viewModel::setTextOverlayFont,
                        onTextStartToPlayhead = viewModel::setTextOverlayStartToPlayhead,
                        onTextEndToPlayhead = viewModel::setTextOverlayEndToPlayhead,
                        onStickerChange = viewModel::setSticker,
                        onStickerSizeChange = viewModel::setStickerSize,
                        onStickerPositionChange = viewModel::setStickerPosition,
                        onStickerStartToPlayhead = viewModel::setStickerStartToPlayhead,
                        onStickerEndToPlayhead = viewModel::setStickerEndToPlayhead,
                        onContinuousEditFinished = viewModel::finishContinuousEdit,
                    )
                }
            }
        }
    }
}

private fun Long.asProjectDate(): String =
    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(this))
