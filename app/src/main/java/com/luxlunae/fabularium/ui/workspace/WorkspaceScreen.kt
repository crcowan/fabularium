package com.luxlunae.fabularium.ui.workspace

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.luxlunae.fabularium.R
import com.luxlunae.fabularium.TextEditorActivity
import com.luxlunae.fabularium.storage.FabulariumStorageManager
import com.luxlunae.fabularium.ui.components.ResponsivePostureSpec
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

    val rootDir = remember(context) { FabulariumStorageManager.getDefaultRootDir(context) }
    var selectedShortcut by remember { mutableStateOf(WORKSPACE_SHORTCUTS.first()) }
    var savedDirPath by rememberSaveable { mutableStateOf("") }
    var currentDir by remember {
        mutableStateOf(
            savedDirPath.takeIf { it.isNotEmpty() }?.let(::File)?.takeIf { it.isDirectory }
                ?: runCatching { FabulariumStorageManager.resolveDir(context, GLKConstants.SUBDIR.GAME) }
                    .getOrElse { rootDir }
        )
    }
    LaunchedEffect(currentDir) {
        savedDirPath = currentDir.absolutePath
    }
    var children by remember { mutableStateOf<List<WorkspaceEntryItem>>(emptyList()) }
    var reloadTrigger by remember { mutableIntStateOf(0) }
    val workspaceScope = rememberCoroutineScope()
    var newFolderPrompt by remember { mutableStateOf(false) }
    var newFilePrompt by remember { mutableStateOf(false) }
    var pendingExportFile by remember { mutableStateOf<File?>(null) }
    var confirmDeleteFile by remember { mutableStateOf<File?>(null) }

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

    val canGoUp = currentDir.canonicalPath != rootDir.canonicalPath && currentDir.parentFile != null
    BackHandler(enabled = canGoUp) {
        currentDir.parentFile?.let { parent ->
            if (parent.canonicalPath.startsWith(rootDir.canonicalPath)) {
                currentDir = parent
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        val postureSpec = ResponsivePostureSpec.classify(maxWidth, maxHeight)
        val collapseRowActions = postureSpec.collapseWorkspaceRowActions
        var toolbarOverflowExpanded by remember { mutableStateOf(false) }

        Column(
            modifier = Modifier
                .fillMaxHeight()
                .widthIn(max = postureSpec.maxReadablePanelWidthDp)
                .fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = if (postureSpec.isCompactHeight) 4.dp else 8.dp),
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
                if (canGoUp) {
                    IconButton(
                        onClick = {
                            currentDir.parentFile?.let { parent ->
                                if (parent.canonicalPath.startsWith(rootDir.canonicalPath)) {
                                    currentDir = parent
                                }
                            }
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.workspace_up_folder)
                        )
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
                if (collapseRowActions) {
                    IconButton(onClick = { reloadTrigger++ }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.workspace_reload))
                    }
                    Box {
                        IconButton(
                            onClick = { toolbarOverflowExpanded = true },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.workspace_more_actions))
                        }
                        DropdownMenu(
                            expanded = toolbarOverflowExpanded,
                            onDismissRequest = { toolbarOverflowExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_new_file)) },
                                onClick = {
                                    toolbarOverflowExpanded = false
                                    newFilePrompt = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_new_folder)) },
                                onClick = {
                                    toolbarOverflowExpanded = false
                                    newFolderPrompt = true
                                }
                            )
                        }
                    }
                } else {
                    TextButton(onClick = { newFilePrompt = true }) {
                        Text(stringResource(R.string.workspace_new_file))
                    }
                    TextButton(onClick = { newFolderPrompt = true }) {
                        Text(stringResource(R.string.workspace_new_folder))
                    }
                    IconButton(onClick = { reloadTrigger++ }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.workspace_reload))
                    }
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
                    Text(stringResource(R.string.workspace_empty_title), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.workspace_empty_subtitle),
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
                        val isKnownStory = item.isFile && FabulariumStorageManager.isKnownStoryExtension(ext)
                        val triggerUnzip: () -> Unit = {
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
                        val triggerEdit: () -> Unit = {
                            val intent = Intent(context, TextEditorActivity::class.java).apply {
                                putExtra(TextEditorActivity.TEXTFILE, item.absolutePath)
                            }
                            context.startActivity(intent)
                        }
                        val triggerExport: () -> Unit = {
                            pendingExportFile = item
                            exportFileLauncher.launch(item.name)
                        }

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
                                if (collapseRowActions) {
                                    var rowMenuExpanded by remember(item.absolutePath) { mutableStateOf(false) }
                                    Box {
                                        IconButton(
                                            onClick = { rowMenuExpanded = true },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.MoreVert,
                                                contentDescription = "${item.name} actions"
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = rowMenuExpanded,
                                            onDismissRequest = { rowMenuExpanded = false }
                                        ) {
                                            if (item.isFile) {
                                                if (isZip) {
                                                    DropdownMenuItem(
                                                        text = { Text(stringResource(R.string.workspace_unzip)) },
                                                        onClick = {
                                                            rowMenuExpanded = false
                                                            triggerUnzip()
                                                        }
                                                    )
                                                } else if (isKnownStory) {
                                                    DropdownMenuItem(
                                                        text = { Text(stringResource(R.string.workspace_add_to_library)) },
                                                        onClick = {
                                                            rowMenuExpanded = false
                                                            onAddFileToLibrary(item)
                                                        }
                                                    )
                                                }
                                                if (isEditable) {
                                                    DropdownMenuItem(
                                                        text = { Text("Edit") },
                                                        onClick = {
                                                            rowMenuExpanded = false
                                                            triggerEdit()
                                                        }
                                                    )
                                                }
                                                DropdownMenuItem(
                                                    text = { Text(stringResource(R.string.exportGlkFile)) },
                                                    onClick = {
                                                        rowMenuExpanded = false
                                                        triggerExport()
                                                    }
                                                )
                                            }
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        stringResource(R.string.menu_delete),
                                                        color = MaterialTheme.colorScheme.error
                                                    )
                                                },
                                                onClick = {
                                                    rowMenuExpanded = false
                                                    confirmDeleteFile = item
                                                }
                                            )
                                        }
                                    }
                                } else {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (item.isFile) {
                                            if (isZip) {
                                                TextButton(onClick = triggerUnzip) {
                                                    Text(stringResource(R.string.workspace_unzip))
                                                }
                                            } else if (isKnownStory) {
                                                IconButton(
                                                    onClick = { onAddFileToLibrary(item) },
                                                    modifier = Modifier.size(48.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Default.Add,
                                                        contentDescription = stringResource(R.string.workspace_add_to_library)
                                                    )
                                                }
                                            }
                                            if (isEditable) {
                                                IconButton(
                                                    onClick = triggerEdit,
                                                    modifier = Modifier.size(48.dp)
                                                ) {
                                                    Icon(Icons.Default.Edit, contentDescription = "Edit ${item.name}")
                                                }
                                            }
                                            IconButton(
                                                onClick = triggerExport,
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Icon(Icons.Default.Share, contentDescription = "Export ${item.name}")
                                            }
                                        }
                                        IconButton(
                                            onClick = { confirmDeleteFile = item },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(Icons.Default.Delete, contentDescription = "Delete ${item.name}")
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.clickable {
                                if (item.isDirectory) {
                                    currentDir = item
                                } else if (isEditable) {
                                    triggerEdit()
                                } else if (isKnownStory) {
                                    onAddFileToLibrary(item)
                                } else {
                                    Toast.makeText(
                                        context,
                                        "Tap Export or use Library import for binary files.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        )
                        HorizontalDivider()
                    }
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
