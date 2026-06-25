package com.openvideo.feature.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.openvideo.feature.editor.ui.ContextMenuSheet
import com.openvideo.feature.editor.ui.PreviewSurface
import com.openvideo.feature.editor.ui.TimelinePanel
import com.openvideo.feature.editor.ui.TopActionBar

@Composable
fun EditorScreen(
    viewModel: EditorViewModel = viewModel(),
    onImportClick: () -> Unit = {},
) {
    val state by viewModel.state.collectAsState()
    val configuration = LocalConfiguration.current
    val isExpandedWidth = configuration.smallestScreenWidthDp >= 600 ||
        configuration.screenWidthDp >= 840

    val snackbarHostState = remember { SnackbarHostState() }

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
                onSaveProject = viewModel::onSaveProject,
                onExport = viewModel::onExport,
                exporting = state.exporting,
                canExport = state.project != null,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        val content = Modifier
            .fillMaxSize()
            .padding(padding)
            .safeDrawingPadding()

        if (isExpandedWidth) {
            Row(content) {
                Column(modifier = Modifier.weight(1f)) {
                    PreviewSurface(
                        player = viewModel.player,
                        hasVideo = state.project != null,
                        detectedBoxes = state.detectedBoxes,
                        selectedBoxIndex = state.followingBoxIndex,
                        selectedPoint = state.selection?.focusPoint,
                        textOverlay = state.textOverlay,
                        onTapAt = viewModel::onPreviewTap,
                        onDetectionTap = viewModel::onDetectionTap,
                        onImportClick = onImportClick,
                        onTogglePlayPause = viewModel::togglePlayPause,
                        modifier = Modifier.weight(1f),
                    )
                    TimelinePanel(
                        player = viewModel.player,
                        hasVideo = state.project != null,
                        onTogglePlayPause = viewModel::togglePlayPause,
                        state = state.timeline,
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
                        activeFilter = state.activeFilter,
                        filterIntensity = state.filterIntensity,
                        playbackSpeed = state.playbackSpeed,
                        aspectCrop = state.aspectCrop,
                        textOverlay = state.textOverlay,
                        followObjectActive = state.detectedBoxes.isNotEmpty(),
                        detecting = state.detecting,
                        onAction = viewModel::onContextAction,
                        onZoomChange = viewModel::setZoomFactor,
                        onIntensityChange = viewModel::setFilterIntensity,
                        onSpeedChange = viewModel::setSpeed,
                        onAspectChange = viewModel::setAspectCrop,
                    )
                }
            }
        } else {
            Column(
                content.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PreviewSurface(
                    player = viewModel.player,
                    hasVideo = state.project != null,
                    detectedBoxes = state.detectedBoxes,
                    selectedBoxIndex = state.followingBoxIndex,
                    selectedPoint = state.selection?.focusPoint,
                    textOverlay = state.textOverlay,
                    onTapAt = viewModel::onPreviewTap,
                    onDetectionTap = viewModel::onDetectionTap,
                    onImportClick = onImportClick,
                    onTogglePlayPause = viewModel::togglePlayPause,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f),
                )
                TimelinePanel(
                    player = viewModel.player,
                    hasVideo = state.project != null,
                    onTogglePlayPause = viewModel::togglePlayPause,
                    state = state.timeline,
                    modifier = Modifier.fillMaxWidth(),
                )
                ContextMenuSheet(
                    hasVideo = state.project != null,
                    selection = state.selection,
                    audioMuted = state.audioMuted,
                    zoomFactor = state.zoomFactor,
                    activeFilter = state.activeFilter,
                    filterIntensity = state.filterIntensity,
                    playbackSpeed = state.playbackSpeed,
                    aspectCrop = state.aspectCrop,
                    textOverlay = state.textOverlay,
                    followObjectActive = state.detectedBoxes.isNotEmpty(),
                    detecting = state.detecting,
                    onAction = viewModel::onContextAction,
                    onZoomChange = viewModel::setZoomFactor,
                    onIntensityChange = viewModel::setFilterIntensity,
                    onSpeedChange = viewModel::setSpeed,
                    onAspectChange = viewModel::setAspectCrop,
                )
            }
        }
    }
}
