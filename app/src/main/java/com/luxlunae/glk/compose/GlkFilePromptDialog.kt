package com.luxlunae.glk.compose

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.luxlunae.fabularium.storage.FabulariumStorageManager
import com.luxlunae.fabularium.storage.StagedSaveFile
import com.luxlunae.glk.GLKConstants
import com.luxlunae.glk.repository.GlkFilePromptRequest
import kotlinx.coroutines.launch
import java.io.File
import java.text.DateFormat
import java.util.Date

/**
 * Material 3 Compose file selector for `glk_fileref_create_by_prompt`, staging files in
 * app-private `GameData/<ifid>/` while supporting SAF import/export.
 */
@Composable
fun GlkFilePromptDialog(
    prompt: GlkFilePromptRequest,
    onSelectPath: (String) -> Unit,
    onCancel: () -> Unit,
    onRefreshFiles: () -> Unit,
    onImportFromUri: suspend (Uri) -> File?,
    onExportToUri: suspend (File, Uri) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dateFormat = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }

    val allowWrite = prompt.fileMode != GLKConstants.filemode_Read
    var newBaseName by remember(prompt.requestId) {
        mutableStateOf(
            prompt.suggestedNewFileName.removeSuffix(prompt.extension)
        )
    }
    var pendingRenameTarget by remember { mutableStateOf<StagedSaveFile?>(null) }
    var pendingDeleteTarget by remember { mutableStateOf<StagedSaveFile?>(null) }
    var pendingExportTarget by remember { mutableStateOf<StagedSaveFile?>(null) }
    var pendingOverwriteTarget by remember { mutableStateOf<File?>(null) }
    val requiresOverwriteConfirm = allowWrite && prompt.fileMode != GLKConstants.filemode_WriteAppend

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                runCatching { onImportFromUri(uri) }
                    .onSuccess { staged ->
                        if (staged != null) {
                            Toast.makeText(context, "Imported ${staged.name}", Toast.LENGTH_SHORT).show()
                        }
                    }
                    .onFailure { err ->
                        Toast.makeText(context, "Import failed: ${err.message}", Toast.LENGTH_LONG).show()
                    }
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(
            FabulariumStorageManager.fileTypeToMimeType(prompt.fileType)
        )
    ) { uri: Uri? ->
        val src = pendingExportTarget
        pendingExportTarget = null
        if (uri != null && src != null) {
            scope.launch {
                runCatching { onExportToUri(src.file, uri) }
                    .onSuccess { Toast.makeText(context, "Exported ${src.fileName}", Toast.LENGTH_SHORT).show() }
                    .onFailure { err -> Toast.makeText(context, "Export failed: ${err.message}", Toast.LENGTH_LONG).show() }
            }
        }
    }

    val title = remember(prompt.fileType, prompt.fileMode) {
        val isRead = prompt.fileMode == GLKConstants.filemode_Read
        when (prompt.fileType and GLKConstants.fileusage_TypeMask) {
            GLKConstants.fileusage_SavedGame -> if (isRead) "Restore Saved Game" else "Save Game"
            GLKConstants.fileusage_Transcript -> if (isRead) "Open Transcript" else "Save Transcript"
            GLKConstants.fileusage_InputRecord -> if (isRead) "Load Input Record" else "Save Input Record"
            else -> if (isRead) "Open Data File" else "Save Data File"
        }
    }

    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (allowWrite) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = newBaseName,
                            onValueChange = { newBaseName = it },
                            label = { Text("New filename (${prompt.extension})") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            enabled = newBaseName.isNotBlank(),
                            onClick = {
                                val resolved = FabulariumStorageManager.resolveSaveFileName(
                                    newBaseName,
                                    prompt.extension
                                )
                                val target = FabulariumStorageManager.ensureChildInsideDir(
                                    File(prompt.gameDataDirPath),
                                    resolved
                                )
                                if (requiresOverwriteConfirm && target.exists()) {
                                    pendingOverwriteTarget = target
                                } else {
                                    onSelectPath(target.absolutePath)
                                }
                            }
                        ) {
                            Text("Save")
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }

                if (prompt.existingFiles.isEmpty()) {
                    Text(
                        text = if (allowWrite) {
                            "No existing ${prompt.extension} files yet. Enter a name above or import via SAF."
                        } else {
                            "No ${prompt.extension} files found. Import one via SAF to continue."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(prompt.existingFiles, key = { it.absolutePath }) { item ->
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (requiresOverwriteConfirm && item.file.exists()) {
                                            pendingOverwriteTarget = item.file
                                        } else {
                                            onSelectPath(item.absolutePath)
                                        }
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.nameWithoutExtension,
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = dateFormat.format(Date(item.lastModifiedMs)),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            pendingExportTarget = item
                                            exportLauncher.launch(item.fileName)
                                        }
                                    ) {
                                        Icon(Icons.Default.Share, contentDescription = "Export ${item.fileName}")
                                    }
                                    IconButton(onClick = { pendingRenameTarget = item }) {
                                        Icon(Icons.Default.Edit, contentDescription = "Rename ${item.fileName}")
                                    }
                                    IconButton(onClick = { pendingDeleteTarget = item }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete ${item.fileName}")
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(top = 10.dp))
                OutlinedButton(
                    onClick = { importLauncher.launch(arrayOf("*/*")) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Import from device (SAF)…")
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onCancel) {
                Text("Cancel")
            }
        }
    )

    pendingRenameTarget?.let { target ->
        var draft by remember(target) { mutableStateOf(target.nameWithoutExtension) }
        AlertDialog(
            onDismissRequest = { pendingRenameTarget = null },
            title = { Text("Rename File") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            dismissButton = {
                TextButton(onClick = { pendingRenameTarget = null }) { Text("Cancel") }
            },
            confirmButton = {
                TextButton(
                    enabled = draft.isNotBlank(),
                    onClick = {
                        val renamed = FabulariumStorageManager.renameStagedFile(
                            target.file,
                            draft,
                            prompt.extension
                        )
                        if (renamed == null) {
                            Toast.makeText(context, "Could not rename file", Toast.LENGTH_SHORT).show()
                        } else {
                            onRefreshFiles()
                        }
                        pendingRenameTarget = null
                    }
                ) { Text("Rename") }
            }
        )
    }

    pendingDeleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteTarget = null },
            title = { Text("Delete \"${target.nameWithoutExtension}\"?") },
            text = { Text("This file will be deleted from staged game storage.") },
            dismissButton = {
                TextButton(onClick = { pendingDeleteTarget = null }) { Text("Cancel") }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        FabulariumStorageManager.deleteStagedFile(target.file)
                        onRefreshFiles()
                        pendingDeleteTarget = null
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            }
        )
    }

    pendingOverwriteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingOverwriteTarget = null },
            title = { Text("Overwrite existing file?") },
            text = { Text("Replace \"${target.name}\"? The previous contents will be overwritten.") },
            dismissButton = {
                TextButton(onClick = { pendingOverwriteTarget = null }) { Text("Cancel") }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val path = target.absolutePath
                        pendingOverwriteTarget = null
                        onSelectPath(path)
                    }
                ) {
                    Text("Overwrite", color = MaterialTheme.colorScheme.error)
                }
            }
        )
    }
}
