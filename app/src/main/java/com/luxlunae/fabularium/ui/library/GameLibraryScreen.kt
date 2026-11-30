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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.luxlunae.fabularium.R
import com.luxlunae.fabularium.play.GameLibraryItem
import com.luxlunae.fabularium.play.GameLibraryUiState
import com.luxlunae.fabularium.play.IfdbResourceLink
import com.luxlunae.fabularium.play.LibrarySortField
import com.luxlunae.fabularium.storage.StagedSaveFile
import com.luxlunae.fabularium.ui.components.GameDocsAndResourcesSection
import com.luxlunae.fabularium.ui.components.InAppDocViewerDialog
import com.luxlunae.fabularium.ui.components.ResponsivePostureSpec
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
    onCancelFetchMetadata: () -> Unit = {},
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
    var actionsMenuExpanded by remember { mutableStateOf(false) }
    var showPhoneDetailSheet by remember { mutableStateOf(false) }
    var confirmRemoveItem by remember { mutableStateOf<GameLibraryItem?>(null) }
    var previewDocFile by remember { mutableStateOf<File?>(null) }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val postureSpec = ResponsivePostureSpec.classify(maxWidth, maxHeight)
        val isTwoPane = postureSpec.useTwoPaneLibrary
        val isCompactWidth = postureSpec.isCompactWidth
        val isCompactHeight = postureSpec.isCompactHeight

        Column(modifier = Modifier.fillMaxSize()) {
            // Top search, sort, and action bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = if (isCompactWidth) 12.dp else 16.dp,
                        vertical = if (isCompactHeight) 6.dp else 10.dp
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (isCompactWidth) 6.dp else 8.dp)
            ) {
                OutlinedTextField(
                    value = uiState.searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = { Text(stringResource(R.string.library_search_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (uiState.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchQueryChange("") }) {
                                Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.library_clear_search))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.weight(1f)
                )

                Box {
                    OutlinedButton(
                        onClick = { sortMenuExpanded = true },
                        contentPadding = PaddingValues(horizontal = if (isCompactWidth) 10.dp else 14.dp, vertical = 8.dp)
                    ) {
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
                                    val asc = if (uiState.sortField == field) {
                                        !uiState.sortAscending
                                    } else {
                                        field != LibrarySortField.RATING
                                    }
                                    onSelectSort(field, asc)
                                    sortMenuExpanded = false
                                }
                            )
                        }
                    }
                }

                if (!isCompactWidth) {
                    IconButton(
                        onClick = onRefreshClick,
                        enabled = !uiState.isLoading,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.library_rescan))
                    }
                }

                Box {
                    IconButton(
                        onClick = { actionsMenuExpanded = true },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.library_more_actions))
                    }
                    DropdownMenu(
                        expanded = actionsMenuExpanded,
                        onDismissRequest = { actionsMenuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.library_import_stories)) },
                            onClick = {
                                actionsMenuExpanded = false
                                onImportStoriesClick()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.library_import_folder)) },
                            onClick = {
                                actionsMenuExpanded = false
                                onImportFolderClick()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.library_fetch_covers)) },
                            onClick = {
                                actionsMenuExpanded = false
                                onFetchMissingCovers()
                            }
                        )
                        if (isCompactWidth) {
                            DropdownMenuItem(
                                enabled = !uiState.isLoading,
                                text = { Text(stringResource(R.string.library_rescan)) },
                                onClick = {
                                    actionsMenuExpanded = false
                                    onRefreshClick()
                                }
                            )
                        }
                    }
                }
            }

            if (uiState.isFetchingCovers) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            val label = if (uiState.fetchTotalCount > 0) {
                                stringResource(
                                    R.string.library_fetching_progress,
                                    uiState.fetchCompletedCount,
                                    uiState.fetchTotalCount
                                )
                            } else {
                                stringResource(R.string.library_fetch_covers)
                            }
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onCancelFetchMetadata) {
                                Text(stringResource(R.string.dialog_cancel))
                            }
                        }
                        if (uiState.fetchTotalCount > 0) {
                            val progress = (uiState.fetchCompletedCount.toFloat() / uiState.fetchTotalCount.toFloat())
                                .coerceIn(0f, 1f)
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            } else if (uiState.isLoading || uiState.isImporting) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            val gridWithFab: @Composable (Modifier, (GameLibraryItem) -> Unit) -> Unit = { paneMod, onTapGame ->
                Box(modifier = paneMod) {
                    LibraryGridPane(
                        games = visibleGames,
                        isLoading = uiState.isLoading,
                        selectedIfid = uiState.selectedGame?.ifid,
                        gridMinCardWidth = postureSpec.libraryGridMinSizeDp,
                        useCompactHorizontalList = postureSpec.useCompactLibraryList,
                        onImportClick = onImportStoriesClick,
                        onCardClick = onTapGame,
                        onPlayClick = onPlayGame,
                        modifier = Modifier.fillMaxSize()
                    )

                    if (isCompactHeight) {
                        FloatingActionButton(
                            onClick = onImportStoriesClick,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(12.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = stringResource(R.string.library_import_story))
                        }
                    } else {
                        ExtendedFloatingActionButton(
                            onClick = onImportStoriesClick,
                            icon = { Icon(Icons.Default.Add, contentDescription = null) },
                            text = { Text(stringResource(R.string.library_import_story)) },
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(16.dp)
                        )
                    }
                }
            }

            if (isTwoPane) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    gridWithFab(
                        Modifier
                            .weight(0.56f)
                            .fillMaxHeight()
                    ) { item -> onSelectGame(item) }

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
                                    text = stringResource(R.string.library_select_story_prompt),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(24.dp)
                                )
                            }
                        }
                    }
                }
            } else {
                gridWithFab(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = if (isCompactWidth) 12.dp else 16.dp)
                ) { item ->
                    onSelectGame(item)
                    showPhoneDetailSheet = true
                }
            }
        }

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
    gridMinCardWidth: Dp,
    useCompactHorizontalList: Boolean,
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
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .padding(24.dp)
            ) {
                Text(
                    text = stringResource(R.string.library_empty_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    text = stringResource(R.string.library_empty_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(onClick = onImportClick) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.library_import_stories))
                }
            }
        }
        return
    }

    if (useCompactHorizontalList) {
        LazyColumn(
            modifier = modifier,
            contentPadding = PaddingValues(top = 4.dp, bottom = 84.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(games, key = { it.ifid }, contentType = { "compact_story_row" }) { game ->
                CompactLandscapeStoryCard(
                    game = game,
                    selected = game.ifid == selectedIfid,
                    onClick = { onCardClick(game) },
                    onPlay = { onPlayClick(game) }
                )
            }
        }
        return
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = gridMinCardWidth),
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
private fun CompactLandscapeStoryCard(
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
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            StoryCoverArt(
                coverPath = game.coverPath,
                coverLastModified = game.coverLastModified,
                title = game.title,
                format = game.format,
                modifier = Modifier
                    .width(52.dp)
                    .height(68.dp)
                    .clip(RoundedCornerShape(8.dp))
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = game.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = game.author,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                StaticMetadataBadge(text = game.format.uppercase(Locale.ROOT), highlight = true)
            }
            IconButton(onClick = onPlay, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = stringResource(R.string.library_play_action_cd, game.title),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun StaticMetadataBadge(
    text: String,
    highlight: Boolean = false
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (highlight) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        }
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = if (highlight) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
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
                IconButton(onClick = onPlay, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = stringResource(R.string.library_play_action_cd, game.title),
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
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.semantics { heading() }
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
                Text(stringResource(R.string.library_play_story))
            }
            FilledTonalButton(onClick = onFetchMetadata) {
                Text(stringResource(R.string.library_ifdb_info))
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            StaticMetadataBadge(text = game.format.uppercase(Locale.ROOT), highlight = true)
            StaticMetadataBadge(text = "IFID: ${game.ifid}")
            if (game.genre.isNotBlank()) {
                StaticMetadataBadge(text = game.genre)
            }
            if (game.firstPublished.isNotBlank()) {
                StaticMetadataBadge(text = game.firstPublished)
            }
            if (game.starRating > 0f) {
                StaticMetadataBadge(
                    text = String.format(Locale.US, "★ %.1f (%d)", game.starRating, game.ratingCount)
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
                text = stringResource(R.string.library_saves_heading, game.stagedSaves.size),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.semantics { heading() }
            )
            TextButton(onClick = onImportSave) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.library_import_save_saf))
            }
        }

        if (game.stagedSaves.isEmpty()) {
            Text(
                text = stringResource(R.string.library_no_saves),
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
