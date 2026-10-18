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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.openvideo.app.ui.theme.OpenVideoTheme
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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

    val editorState by viewModel.state.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) viewModel.player.pause()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    DisposableEffect(editorState.exporting) {
        val window = (context as? android.app.Activity)?.window
        if (editorState.exporting) window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    OpenVideoTheme {
        editorState.completedExport?.let { result ->
            fun openResult(share: Boolean) {
                val uri = result.uri ?: FileProvider.getUriForFile(context,
                    context.packageName + ".fileprovider", result.file)
                val intent = if (share) Intent(Intent.ACTION_SEND).apply {
                    type = result.mimeType
                    putExtra(Intent.EXTRA_STREAM, uri)
                } else Intent(Intent.ACTION_VIEW).setDataAndType(uri, result.mimeType)
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                try {
                    context.startActivity(Intent.createChooser(intent, if (share) "Export teilen" else "Export öffnen"))
                } catch (_: android.content.ActivityNotFoundException) {
                    android.widget.Toast.makeText(context, "Keine passende App installiert", android.widget.Toast.LENGTH_LONG).show()
                }
            }
            AlertDialog(
                onDismissRequest = viewModel::dismissCompletedExport,
                title = { Text("Export fertig") },
                text = { Text(if (result.uri != null) "In der Galerie gespeichert." else "Zum dauerhaften Speichern bitte teilen oder in einer anderen App sichern.") },
                confirmButton = {
                    Column {
                        TextButton(onClick = { openResult(false) }) { Text("Öffnen") }
                        TextButton(onClick = { openResult(true) }) { Text("Teilen") }
                        TextButton(onClick = viewModel::dismissCompletedExport) { Text("Fertig") }
                    }
                },
            )
        }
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
