package com.luxlunae.fabularium.ui.library

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.luxlunae.fabularium.play.GameLibraryItem
import com.luxlunae.fabularium.play.GameLibraryUiState
import com.luxlunae.fabularium.play.IfdbResourceLink
import com.luxlunae.fabularium.play.LibrarySortField
import com.luxlunae.fabularium.storage.StagedSaveFile
import com.luxlunae.fabularium.ui.components.GameDocsAndResourcesSection
import com.luxlunae.fabularium.ui.components.InAppDocViewerDialog
import com.luxlunae.fabularium.ui.components.openLocalDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GameLibraryScreen(
    uiState: GameLibraryUiState,
    onSearchQueryChange: (String) -> Unit,
    onSelectSort: (LibrarySortField, Boolean) -> Unit,
    onImportStoriesClick: () -> Unit,
    onImportFolderClick: () -> Unit,
    onRefreshClick: () -> Unit,
    onFetchMissingCovers: () -> Unit,
    onSelectGame: (GameLibraryItem) -> Unit,
    onPlayGame: (GameLibraryItem) -> Unit,
    onFetchMetadata: (GameLibraryItem) -> Unit,
    onDownloadResource: suspend (GameLibraryItem, IfdbResourceLink) -> File?,
    onImportSaveForGame: (GameLibraryItem) -> Unit,
    onExportSaveFile: (StagedSaveFile) -> Unit,
    onDeleteSaveFile: (StagedSaveFile) -> Unit,
    onRemoveGame: (GameLibraryItem, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val visibleGames = uiState.visibleItems
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var showPhoneDetailSheet by remember { mutableStateOf(false) }
    var confirmRemoveItem by remember { mutableStateOf<GameLibraryItem?>(null) }
    var previewDocFile by remember { mutableStateOf<File?>(null) }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isTwoPane = maxWidth >= 720.dp

        Column(modifier = Modifier.fillMaxSize()) {
            // Top search and action bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = uiState.searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = { Text("Search stories, authors, formats…") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (uiState.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchQueryChange("") }) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.weight(1f)
                )

                Box {
                    OutlinedButton(onClick = { sortMenuExpanded = true }) {
                        Text(
                            text = "${uiState.sortField.displayLabel} ${if (uiState.sortAscending) "↑" else "↓"}",
                            maxLines = 1
                        )
                    }
                    DropdownMenu(
                        expanded = sortMenuExpanded,
                        onDismissRequest = { sortMenuExpanded = false }
                    ) {
                        LibrarySortField.entries.forEach { field ->
                            DropdownMenuItem(
                                text = {
                                    val arrow = if (uiState.sortField == field) {
                                        if (uiState.sortAscending) " (Asc)" else " (Desc)"
                                    } else ""
                                    Text("${field.displayLabel}$arrow")
                                },
                                onClick = {
                                    val asc = if (uiState.sortField == field) !uiState.sortAscending else true
                                    onSelectSort(field, asc)
                                    sortMenuExpanded = false
                                }
                            )
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("Fetch covers & info (IFDB)") },
                            onClick = {
                                sortMenuExpanded = false
                                onFetchMissingCovers()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Import story folder (SAF)") },
                            onClick = {
                                sortMenuExpanded = false
                                onImportFolderClick()
                            }
                        )
                    }
                }

                IconButton(onClick = onRefreshClick, enabled = !uiState.isLoading) {
                    Icon(Icons.Default.Refresh, contentDescription = "Rescan stories")
                }
            }

            if (uiState.isLoading || uiState.isImporting || uiState.isFetchingCovers) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            if (isTwoPane) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    LibraryGridPane(
                        games = visibleGames,
                        isLoading = uiState.isLoading,
                        selectedIfid = uiState.selectedGame?.ifid,
                        onImportClick = onImportStoriesClick,
                        onCardClick = { item -> onSelectGame(item) },
                        onPlayClick = onPlayGame,
                        modifier = Modifier
                            .weight(0.56f)
                            .fillMaxHeight()
                    )

                    ElevatedCard(
                        modifier = Modifier
                            .weight(0.44f)
                            .fillMaxHeight()
                            .padding(bottom = 16.dp)
                    ) {
                        val selected = uiState.selectedGame
                        if (selected != null) {
                            GameDetailContent(
                                game = selected,
                                downloadingResourceUrl = uiState.downloadingResourceUrl,
                                onPlay = { onPlayGame(selected) },
                                onFetchMetadata = { onFetchMetadata(selected) },
                                onOpenLocalDoc = { f -> openLocalDocument(context, f) { previewDocFile = it } },
                                onDownloadResource = { res ->
                                    scope.launch {
                                        val staged = onDownloadResource(selected, res)
                                        if (staged != null) {
                                            openLocalDocument(context, staged) { previewDocFile = it }
                                        }
                                    }
                                },
                                onImportSave = { onImportSaveForGame(selected) },
                                onExportSave = onExportSaveFile,
                                onDeleteSave = onDeleteSaveFile,
                                onRemove = { confirmRemoveItem = selected },
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    text = "Select a story to inspect metadata and manage saves.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(24.dp)
                                )
                            }
                        }
                    }
                }
            } else {
                LibraryGridPane(
                    games = visibleGames,
                    isLoading = uiState.isLoading,
                    selectedIfid = uiState.selectedGame?.ifid,
                    onImportClick = onImportStoriesClick,
                    onCardClick = { item ->
                        onSelectGame(item)
                        showPhoneDetailSheet = true
                    },
                    onPlayClick = onPlayGame,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                )
            }
        }

        ExtendedFloatingActionButton(
            onClick = onImportStoriesClick,
            icon = { Icon(Icons.Default.Add, contentDescription = null) },
            text = { Text("Import story") },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
        )

        if (!isTwoPane && showPhoneDetailSheet) {
            val selected = uiState.selectedGame
            if (selected != null) {
                val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                ModalBottomSheet(
                    onDismissRequest = { showPhoneDetailSheet = false },
                    sheetState = sheetState
                ) {
                    GameDetailContent(
                        game = selected,
                        downloadingResourceUrl = uiState.downloadingResourceUrl,
                        onPlay = {
                            showPhoneDetailSheet = false
                            onPlayGame(selected)
                        },
                        onFetchMetadata = { onFetchMetadata(selected) },
                        onOpenLocalDoc = { f -> openLocalDocument(context, f) { previewDocFile = it } },
                        onDownloadResource = { res ->
                            scope.launch {
                                val staged = onDownloadResource(selected, res)
                                if (staged != null) {
                                    openLocalDocument(context, staged) { previewDocFile = it }
                                }
                            }
                        },
                        onImportSave = { onImportSaveForGame(selected) },
                        onExportSave = onExportSaveFile,
                        onDeleteSave = onDeleteSaveFile,
                        onRemove = {
                            showPhoneDetailSheet = false
                            confirmRemoveItem = selected
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 24.dp)
                    )
                }
            }
        }
    }

    previewDocFile?.let { docFile ->
        InAppDocViewerDialog(
            file = docFile,
            onDismiss = { previewDocFile = null }
        )
    }

    confirmRemoveItem?.let { item ->
        AlertDialog(
            onDismissRequest = { confirmRemoveItem = null },
            title = { Text("Remove \"${item.title}\"?") },
            text = { Text("Remove from your library list, or also delete the staged game file from app storage?") },
            dismissButton = {
                TextButton(onClick = { confirmRemoveItem = null }) { Text("Cancel") }
            },
            confirmButton = {
                Row {
                    TextButton(
                        onClick = {
                            confirmRemoveItem = null
                            onRemoveGame(item, false)
                        }
                    ) { Text("Unlist only") }
                    TextButton(
                        onClick = {
                            confirmRemoveItem = null
                            onRemoveGame(item, true)
                        }
                    ) { Text("Delete file", color = MaterialTheme.colorScheme.error) }
                }
            }
        )
    }
}

@Composable
private fun LibraryGridPane(
    games: List<GameLibraryItem>,
    isLoading: Boolean,
    selectedIfid: String?,
    onImportClick: () -> Unit,
    onCardClick: (GameLibraryItem) -> Unit,
    onPlayClick: (GameLibraryItem) -> Unit,
    modifier: Modifier = Modifier
) {
    if (games.isEmpty() && !isLoading) {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(24.dp)
            ) {
                Text(
                    text = "Your library is empty",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Import `.z5`, `.z8`, `.ulx`, `.gblorb`, `.t3`, `.taf`, or `.zip` interactive fiction archives safely using Android's file picker.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(onClick = onImportClick) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Import Story Files")
                }
            }
        }
        return
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 164.dp),
        modifier = modifier,
        contentPadding = PaddingValues(top = 4.dp, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(games, key = { it.ifid }) { game ->
            val isSelected = game.ifid == selectedIfid
            StoryCard(
                game = game,
                selected = isSelected,
                onClick = { onCardClick(game) },
                onPlay = { onPlayClick(game) }
            )
        }
    }
}

@Composable
private fun StoryCard(
    game: GameLibraryItem,
    selected: Boolean,
    onClick: () -> Unit,
    onPlay: () -> Unit
) {
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }

    ElevatedCard(
        colors = CardDefaults.elevatedCardColors(containerColor = containerColor),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            StoryCoverArt(
                coverPath = game.coverPath,
                coverLastModified = game.coverLastModified,
                title = game.title,
                format = game.format,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.85f)
                    .clip(RoundedCornerShape(10.dp))
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = game.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = game.author,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = game.format.uppercase(Locale.ROOT),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                IconButton(onClick = onPlay, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Play ${game.title}",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GameDetailContent(
    game: GameLibraryItem,
    downloadingResourceUrl: String?,
    onPlay: () -> Unit,
    onFetchMetadata: () -> Unit,
    onOpenLocalDoc: (File) -> Unit,
    onDownloadResource: (IfdbResourceLink) -> Unit,
    onImportSave: () -> Unit,
    onExportSave: (StagedSaveFile) -> Unit,
    onDeleteSave: (StagedSaveFile) -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dateFormat = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    val uriHandler = LocalUriHandler.current
    var pendingDeleteSave by remember(game.ifid) { mutableStateOf<StagedSaveFile?>(null) }
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StoryCoverArt(
                coverPath = game.coverPath,
                coverLastModified = game.coverLastModified,
                title = game.title,
                format = game.format,
                modifier = Modifier
                    .width(96.dp)
                    .height(124.dp)
                    .clip(RoundedCornerShape(12.dp))
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = game.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = game.author,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (game.headline.isNotBlank()) {
                    Text(
                        text = game.headline,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(onClick = onPlay, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Play Story")
            }
            FilledTonalButton(onClick = onFetchMetadata) {
                Text("IFDB Info")
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AssistChip(onClick = {}, label = { Text(game.format.uppercase(Locale.ROOT)) })
            AssistChip(onClick = {}, label = { Text("IFID: ${game.ifid}") })
            if (game.genre.isNotBlank()) {
                AssistChip(onClick = {}, label = { Text(game.genre) })
            }
            if (game.firstPublished.isNotBlank()) {
                AssistChip(onClick = {}, label = { Text(game.firstPublished) })
            }
            if (game.starRating > 0f) {
                AssistChip(
                    onClick = {},
                    label = { Text(String.format(Locale.US, "★ %.1f (%d)", game.starRating, game.ratingCount)) }
                )
            }
        }

        if (game.description.isNotBlank()) {
            val linkColor = MaterialTheme.colorScheme.primary
            val styledDescription = remember(game.description, linkColor) {
                val prepared = prepareLibraryDescriptionHtml(game.description)
                val parsed = AnnotatedString.fromHtml(
                    htmlString = prepared,
                    linkStyles = TextLinkStyles(
                        style = SpanStyle(
                            color = linkColor,
                            textDecoration = TextDecoration.Underline
                        )
                    ),
                    linkInteractionListener = { link ->
                        val url = (link as? LinkAnnotation.Url)?.url?.trim() ?: return@fromHtml
                        val resolved = when {
                            url.startsWith("http://") || url.startsWith("https://") -> url
                            url.startsWith("/") -> "https://ifdb.org$url"
                            else -> null
                        } ?: return@fromHtml
                        runCatching { uriHandler.openUri(resolved) }
                    }
                )
                trimTrailingAnnotatedWhitespace(parsed)
            }
            SelectionContainer {
                Text(
                    text = styledDescription,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        GameDocsAndResourcesSection(
            localDocs = game.localDocs,
            extras = game.extras,
            downloadingUrl = downloadingResourceUrl,
            onOpenLocalDoc = onOpenLocalDoc,
            onOpenRemoteUrl = { url -> runCatching { uriHandler.openUri(url) } },
            onDownloadResource = onDownloadResource
        )

        HorizontalDivider()

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Saves & Transcripts (${game.stagedSaves.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            TextButton(onClick = onImportSave) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Import Save (SAF)")
            }
        }

        if (game.stagedSaves.isEmpty()) {
            Text(
                text = "No saves or transcripts yet for this story.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            game.stagedSaves.forEach { save ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = save.fileName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "${dateFormat.format(Date(save.lastModifiedMs))} • ${save.sizeBytes} bytes",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { onExportSave(save) }) {
                            Icon(Icons.Default.Share, contentDescription = "Export ${save.fileName} via SAF")
                        }
                        IconButton(onClick = { pendingDeleteSave = save }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete ${save.fileName}")
                        }
                    }
                }
            }
        }

        pendingDeleteSave?.let { targetSave ->
            AlertDialog(
                onDismissRequest = { pendingDeleteSave = null },
                title = { Text("Delete saved file?") },
                text = { Text("Permanently delete \"${targetSave.fileName}\"? This cannot be undone.") },
                dismissButton = {
                    TextButton(onClick = { pendingDeleteSave = null }) { Text("Cancel") }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            pendingDeleteSave = null
                            onDeleteSave(targetSave)
                        }
                    ) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
            )
        }

        HorizontalDivider()
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = File(game.filePath).name,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onRemove) {
                Text("Remove", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

private val COVER_BITMAP_CACHE: LruCache<String, ImageBitmap> =
    object : LruCache<String, ImageBitmap>(16 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int {
            return ((value.width * value.height * 4L) / 1024L).toInt().coerceAtLeast(1)
        }
    }

@Composable
private fun StoryCoverArt(
    coverPath: String?,
    coverLastModified: Long,
    title: String,
    format: String,
    modifier: Modifier = Modifier
) {
    val cacheKey = remember(coverPath, coverLastModified) {
        if (coverPath != null) "$coverPath@$coverLastModified" else null
    }
    val initialCached = remember(cacheKey) {
        if (cacheKey != null) COVER_BITMAP_CACHE.get(cacheKey) else null
    }
    val bitmap by produceState<ImageBitmap?>(initialValue = initialCached, cacheKey) {
        if (cacheKey == null || coverPath == null) {
            value = null
            return@produceState
        }
        val cachedHit = COVER_BITMAP_CACHE.get(cacheKey)
        if (cachedHit != null) {
            value = cachedHit
            return@produceState
        }
        val decoded = withContext(Dispatchers.IO) {
            runCatching { decodeSampledCover(coverPath, maxDimensionPx = 512)?.asImageBitmap() }.getOrNull()
        }
        if (decoded != null) {
            COVER_BITMAP_CACHE.put(cacheKey, decoded)
        }
        value = decoded
    }

    if (bitmap != null) {
        Box(
            modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center
        ) {
            Image(
                bitmap = bitmap!!,
                contentDescription = "$title cover art",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }
    } else {
        Box(
            modifier = modifier.background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = title.take(2).uppercase(Locale.ROOT).ifBlank { "IF" },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = format.take(8).uppercase(Locale.ROOT),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                )
            }
        }
    }
}

private fun decodeSampledCover(path: String, maxDimensionPx: Int): android.graphics.Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
        return BitmapFactory.decodeFile(path)
    }
    var sampleSize = 1
    while (bounds.outWidth / sampleSize > maxDimensionPx || bounds.outHeight / sampleSize > maxDimensionPx) {
        sampleSize *= 2
    }
    val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    return BitmapFactory.decodeFile(path, opts)
}

private val ESCAPED_HTML_TAG_HINT = Regex("(?i)&lt;\\s*/?\\s*(br|p|div|i|b|em|strong|u|ul|ol|li|a\\b)")
private val BLOCK_HTML_TAG_REGEX = Regex("(?i)<\\s*/?\\s*(br|p|div|ul|ol|li|h[1-6]|blockquote|pre)\\b")

internal fun prepareLibraryDescriptionHtml(raw: String): String {
    var normalized = raw.replace("\r\n", "\n").replace('\r', '\n').trim()
    if (!normalized.contains('<') && ESCAPED_HTML_TAG_HINT.containsMatchIn(normalized)) {
        normalized = normalized
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&amp;", "&")
    }
    return if (BLOCK_HTML_TAG_REGEX.containsMatchIn(normalized)) {
        normalized
    } else {
        normalized.replace("\n", "<br/>")
    }
}

internal fun trimTrailingAnnotatedWhitespace(text: AnnotatedString): AnnotatedString {
    var end = text.length
    while (end > 0 && text[end - 1].isWhitespace()) {
        end--
    }
    return if (end == text.length) text else text.subSequence(0, end)
}
