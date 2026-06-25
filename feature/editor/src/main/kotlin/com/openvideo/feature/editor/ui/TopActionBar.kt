package com.openvideo.feature.editor.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TopActionBar(
    onImport: () -> Unit,
    onSaveProject: () -> Unit = {},
    onExport: () -> Unit = {},
    exporting: Boolean = false,
    canExport: Boolean = false,
) {
    TopAppBar(
        title = { Text("openVideo") },
        actions = {
            IconButton(
                onClick = onImport,
                modifier = Modifier.semantics { contentDescription = "import_top" },
            ) {
                Icon(Icons.Default.Add, contentDescription = "Video importieren")
            }
            IconButton(
                onClick = onSaveProject,
                enabled = canExport,
                modifier = Modifier.semantics { contentDescription = "save_project" },
            ) {
                Icon(Icons.Default.Save, contentDescription = "Projekt speichern")
            }
            IconButton(
                onClick = onExport,
                enabled = canExport && !exporting,
                modifier = Modifier.semantics { contentDescription = "export" },
            ) {
                if (exporting) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp))
                } else {
                    Icon(Icons.Default.IosShare, contentDescription = "Exportieren")
                }
            }
        },
    )
}
