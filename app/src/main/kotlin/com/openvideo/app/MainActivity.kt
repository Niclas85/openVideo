package com.openvideo.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.openvideo.app.ui.theme.OpenVideoTheme
import com.openvideo.feature.editor.EditorEvent
import com.openvideo.feature.editor.EditorScreen
import com.openvideo.feature.editor.EditorViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            OpenVideoApp()
        }
    }
}

@Composable
private fun OpenVideoApp() {
    val viewModel: EditorViewModel = viewModel()
    val context = LocalContext.current

    val pickVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        uri?.let(viewModel::onVideoSelected)
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is EditorEvent.ExportFinished -> {
                    val uri = event.publishedUri ?: FileProvider.getUriForFile(
                        context,
                        context.packageName + ".fileprovider",
                        event.file,
                    )
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "video/mp4"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(send, "Export teilen"))
                }
                is EditorEvent.FrameExportFinished -> {
                    val uri = event.publishedUri ?: FileProvider.getUriForFile(
                        context,
                        context.packageName + ".fileprovider",
                        event.file,
                    )
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "image/png"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(send, "Frame teilen"))
                }
                else -> {}
            }
        }
    }

    OpenVideoTheme {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color(0xFF090A0F),
        ) {
            EditorScreen(
                viewModel = viewModel,
                onImportClick = {
                    pickVideoLauncher.launch(
                        PickVisualMediaRequest(
                            ActivityResultContracts.PickVisualMedia.VideoOnly
                        )
                    )
                },
            )
        }
    }
}
