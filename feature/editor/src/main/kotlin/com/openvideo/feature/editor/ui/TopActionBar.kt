package com.openvideo.feature.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TopActionBar(
    onImport: () -> Unit,
    onLoadProject: () -> Unit = {},
    onSaveProject: () -> Unit = {},
    onExport: () -> Unit = {},
    onCancelExport: () -> Unit = {},
    exporting: Boolean = false,
    progressPercent: Int? = null,
    saveStatus: String = "",
    canExport: Boolean = false,
) {
    TopAppBar(
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFFB4F06A)),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(Color(0xFF101114)),
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "openVideo",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 18.sp,
                    )
                    Text(
                        text = if (exporting) progressPercent?.let { "Export: $it %" } ?: "Export läuft …" else saveStatus.ifBlank { "Studio" },
                        color = Color(0xFF8F94A3),
                        fontSize = 11.sp,
                        maxLines = 2,
                    )
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = Color(0xFF090A0F),
            titleContentColor = Color.White,
            actionIconContentColor = Color.White,
        ),
        actions = {
            IconButton(
                onClick = onImport,
                modifier = Modifier.semantics { contentDescription = "import_top" },
            ) {
                Icon(Icons.Default.Add, contentDescription = "Video importieren")
            }
            IconButton(
                onClick = onLoadProject,
                modifier = Modifier.semantics { contentDescription = "load_project" },
            ) {
                Icon(Icons.Default.FolderOpen, contentDescription = "Projekt laden")
            }
            IconButton(
                onClick = onSaveProject,
                enabled = canExport,
                modifier = Modifier.semantics { contentDescription = "save_project" },
            ) {
                Icon(Icons.Default.Save, contentDescription = "Projekt speichern")
            }
            IconButton(
                onClick = if (exporting) onCancelExport else onExport,
                enabled = canExport,
                modifier = Modifier.semantics {
                    contentDescription = if (exporting) "export_cancel" else "export"
                },
            ) {
                if (exporting) {
                    Box(contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Export abbrechen",
                            modifier = Modifier.size(14.dp),
                        )
                    }
                } else {
                    Icon(Icons.Default.IosShare, contentDescription = "Exportieren")
                }
            }
        },
    )
}
