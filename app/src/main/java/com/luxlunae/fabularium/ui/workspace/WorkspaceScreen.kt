package com.luxlunae.fabularium.ui.workspace

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.luxlunae.fabularium.TextEditorActivity
import com.luxlunae.fabularium.storage.FabulariumStorageManager
import com.luxlunae.glk.GLKConstants
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.util.Locale

private data class WorkspaceEntryItem(
    val file: File,
    val isDirectory: Boolean,
    val ext: String,
    val isEditable: Boolean,
    val isZip: Boolean,
    val subtitle: String
)

private data class WorkspaceShortcut(
    val label: String,
    val subdir: GLKConstants.SUBDIR?
)

private val WORKSPACE_SHORTCUTS = listOf(
    WorkspaceShortcut("Games", GLKConstants.SUBDIR.GAME),
    WorkspaceShortcut("GameData", GLKConstants.SUBDIR.GAMEDATA),
    WorkspaceShortcut("Projects", GLKConstants.SUBDIR.PROJECTS),
    WorkspaceShortcut("Fonts", GLKConstants.SUBDIR.FONTS),
    WorkspaceShortcut("Lib", GLKConstants.SUBDIR.LIB),
    WorkspaceShortcut("Include", GLKConstants.SUBDIR.INCLUDE),
    WorkspaceShortcut("Root", null)
)

private val EDITABLE_TEXT_EXTENSIONS = setOf(
    "txt", "ini", "log", "inf", "h", "t", "t3m", "rec", "sol", "html", "htm"
)

/**
 * Clean Compose browser over app-private workspace folders (`Games`, `GameData`, `Projects`, etc.),
 * enabling editing Inform/TADS source files & configs in [TextEditorActivity], extracting `.zip`
 * archives safely, staging files via SAF, and exporting staged files out via SAF.
 */
@Composable
fun WorkspaceScreen(
    onAddFileToLibrary: (File) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedShortcut by remember { mutableStateOf(WORKSPACE_SHORTCUTS.first()) }
    var currentDir by remember {
        mutableStateOf(
            runCatching { FabulariumStorageManager.resolveDir(context, GLKConstants.SUBDIR.GAME) }
                .getOrElse { FabulariumStorageManager.getDefaultRootDir(context) }
        )
    }
    var children by remember { mutableStateOf<List<WorkspaceEntryItem>>(emptyList()) }
    var reloadTrigger by remember { mutableIntStateOf(0) }
    val workspaceScope = rememberCoroutineScope()
    var newFolderPrompt by remember { mutableStateOf(false) }
    var newFilePrompt by remember { mutableStateOf(false) }
    var pendingExportFile by remember { mutableStateOf<File?>(null) }
    var confirmDeleteFile by remember { mutableStateOf<File?>(null) }

    val rootDir = remember(context) { FabulariumStorageManager.getDefaultRootDir(context) }

    val exportFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri: Uri? ->
        val src = pendingExportFile
        pendingExportFile = null
        if (uri != null && src != null) {
            scope.launch {
                runCatching { FabulariumStorageManager.exportFileToUri(context, src, uri) }
                    .onSuccess { onShowMessage("Exported ${src.name}") }
                    .onFailure { onShowMessage("Export failed: ${it.message}") }
            }
        }
    }

    LaunchedEffect(currentDir, reloadTrigger) {
        children = withContext(Dispatchers.IO) {
            (currentDir.listFiles()?.toList() ?: emptyList())
                .sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) })
                .map { file ->
                    val isDir = file.isDirectory
                    val isRegularFile = file.isFile
                    val ext = file.extension.lowercase(Locale.ROOT)
                    val subtitle = if (isDir) {
                        "${file.listFiles()?.size ?: 0} items"
                    } else {
                        "${file.length()} bytes"
                    }
                    WorkspaceEntryItem(
                        file = file,
                        isDirectory = isDir,
                        ext = ext,
                        isEditable = isRegularFile && EDITABLE_TEXT_EXTENSIONS.contains(ext),
                        isZip = isRegularFile && ext == "zip",
                        subtitle = subtitle
                    )
                }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            WORKSPACE_SHORTCUTS.forEach { sc ->
                FilterChip(
                    selected = selectedShortcut == sc,
                    onClick = {
                        selectedShortcut = sc
                        workspaceScope.launch {
                            val resolved = withContext(Dispatchers.IO) {
                                runCatching { FabulariumStorageManager.resolveDir(context, sc.subdir) }.getOrNull()
                            }
                            if (resolved != null && selectedShortcut == sc) {
                                currentDir = resolved
                            }
                        }
                    },
                    label = { Text(sc.label) }
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val canGoUp = currentDir.canonicalPath != rootDir.canonicalPath && currentDir.parentFile != null
            if (canGoUp) {
                IconButton(
                    onClick = {
                        currentDir.parentFile?.let { parent ->
                            if (parent.canonicalPath.startsWith(rootDir.canonicalPath)) {
                                currentDir = parent
                            }
                        }
                    }
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Up folder")
                }
            }
            Text(
                text = currentDir.absolutePath.removePrefix(rootDir.parentFile?.absolutePath ?: ""),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = { newFilePrompt = true }) {
                Text("+ File")
            }
            TextButton(onClick = { newFolderPrompt = true }) {
                Text("+ Folder")
            }
            IconButton(onClick = { reloadTrigger++ }) {
                Icon(Icons.Default.Refresh, contentDescription = "Reload folder")
            }
        }

        HorizontalDivider()

        if (children.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Empty folder", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Files stored here are directly readable by C/POSIX and Java interpreters.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(
                    items = children,
                    key = { it.file.absolutePath },
                    contentType = { if (it.isDirectory) "dir" else "file" }
                ) { entry ->
                    val item = entry.file
                    val ext = entry.ext
                    val isEditable = entry.isEditable
                    val isZip = entry.isZip
                    ListItem(
                        headlineContent = {
                            Text(
                                text = if (item.isDirectory) "${item.name}/" else item.name,
                                fontWeight = if (item.isDirectory) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        supportingContent = {
                            Text(entry.subtitle)
                        },
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (item.isFile) {
                                    if (isZip) {
                                        TextButton(
                                            onClick = {
                                                scope.launch {
                                                    runCatching {
                                                        withContext(Dispatchers.IO) {
                                                            FileInputStream(item).use { input ->
                                                                FabulariumStorageManager.extractZipSafely(input, currentDir)
                                                            }
                                                        }
                                                    }.onSuccess { extracted ->
                                                        reloadTrigger++
                                                        onShowMessage("Unzipped ${extracted.size} file(s)")
                                                    }.onFailure { err ->
                                                        onShowMessage("Unzip failed: ${err.message}")
                                                    }
                                                }
                                            }
                                        ) { Text("Unzip") }
                                    } else if (FabulariumStorageManager.isKnownStoryExtension(ext)) {
                                        IconButton(onClick = { onAddFileToLibrary(item) }) {
                                            Icon(Icons.Default.Add, contentDescription = "Add to library")
                                        }
                                    }
                                    if (isEditable) {
                                        IconButton(
                                            onClick = {
                                                val intent = Intent(context, TextEditorActivity::class.java).apply {
                                                    putExtra(TextEditorActivity.TEXTFILE, item.absolutePath)
                                                }
                                                context.startActivity(intent)
                                            }
                                        ) {
                                            Icon(Icons.Default.Edit, contentDescription = "Edit ${item.name}")
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            pendingExportFile = item
                                            exportFileLauncher.launch(item.name)
                                        }
                                    ) {
                                        Icon(Icons.Default.Share, contentDescription = "Export ${item.name}")
                                    }
                                }
                                IconButton(onClick = { confirmDeleteFile = item }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete ${item.name}")
                                }
                            }
                        },
                        modifier = Modifier.clickable {
                            if (item.isDirectory) {
                                currentDir = item
                            } else if (isEditable) {
                                val intent = Intent(context, TextEditorActivity::class.java).apply {
                                    putExtra(TextEditorActivity.TEXTFILE, item.absolutePath)
                                }
                                context.startActivity(intent)
                            } else if (FabulariumStorageManager.isKnownStoryExtension(ext)) {
                                onAddFileToLibrary(item)
                            } else {
                                Toast.makeText(context, "Tap Export or use Library import for binary files.", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                    HorizontalDivider()
                }
            }
        }
    }

    if (newFolderPrompt) {
        CreateEntryDialog(
            title = "New folder",
            label = "Folder name",
            onDismiss = { newFolderPrompt = false },
            onCreate = { raw ->
                val clean = FabulariumStorageManager.sanitizeFileName(raw, "")
                if (clean.isNotEmpty()) {
                    val target = FabulariumStorageManager.ensureChildInsideDir(currentDir, clean)
                    if (target.mkdirs()) {
                        reloadTrigger++
                    }
                }
                newFolderPrompt = false
            }
        )
    }

    if (newFilePrompt) {
        CreateEntryDialog(
            title = "New text file",
            label = "Filename (e.g. story.inf)",
            onDismiss = { newFilePrompt = false },
            onCreate = { raw ->
                val clean = FabulariumStorageManager.sanitizeFileName(raw, "")
                if (clean.isNotEmpty()) {
                    val target = FabulariumStorageManager.ensureChildInsideDir(currentDir, clean)
                    if (target.createNewFile()) {
                        reloadTrigger++
                    }
                }
                newFilePrompt = false
            }
        )
    }

    confirmDeleteFile?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmDeleteFile = null },
            title = { Text("Delete \"${target.name}\"?") },
            text = { Text("This permanently deletes the staged file or folder from app storage.") },
            dismissButton = {
                TextButton(onClick = { confirmDeleteFile = null }) { Text("Cancel") }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch(Dispatchers.IO) {
                            target.deleteRecursively()
                            withContext(Dispatchers.Main) {
                                confirmDeleteFile = null
                                reloadTrigger++
                            }
                        }
                    }
                ) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            }
        )
    }
}

@Composable
private fun CreateEntryDialog(
    title: String,
    label: String,
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onCreate(name) }) {
                Text("Create")
            }
        }
    )
}
