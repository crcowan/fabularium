package com.luxlunae.fabularium.ui

import android.content.Intent
import android.net.Uri
import android.preference.PreferenceManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luxlunae.fabularium.FabLogger
import com.luxlunae.fabularium.MainActivity
import com.luxlunae.fabularium.PreferencesActivity
import com.luxlunae.fabularium.R
import com.luxlunae.fabularium.play.GameLibraryItem
import com.luxlunae.fabularium.play.GameLibraryRepository
import com.luxlunae.fabularium.prefs.FabulariumSettingsRepository
import com.luxlunae.fabularium.storage.CoreAssetsInstaller
import com.luxlunae.fabularium.storage.StagedSaveFile
import com.luxlunae.fabularium.ui.components.ResponsivePostureSpec
import com.luxlunae.fabularium.ui.library.GameLibraryScreen
import com.luxlunae.fabularium.ui.settings.SettingsScreen
import com.luxlunae.fabularium.ui.workspace.WorkspaceScreen
import com.luxlunae.glk.GLKActivity
import com.luxlunae.glk.GLKConstants
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

private enum class AppDestination(val labelResId: Int, val icon: ImageVector) {
    LIBRARY(R.string.nav_library, Icons.Default.Home),
    WORKSPACE(R.string.nav_workspace, Icons.AutoMirrored.Filled.List),
    SETTINGS(R.string.nav_settings, Icons.Default.Settings)
}

/**
 * Top-level Material 3 adaptive shell supporting both compact phones (bottom NavigationBar)
 * and wider tablets/foldables (NavigationRail + multi-pane Library detail view).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FabulariumApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val libraryRepository = remember(context) { GameLibraryRepository(context) }
    val settingsRepository = remember(context) { FabulariumSettingsRepository(context) }

    DisposableEffect(settingsRepository) {
        onDispose { settingsRepository.release() }
    }

    val settingsState by settingsRepository.state.collectAsStateWithLifecycle()
    val libraryState by libraryRepository.state.collectAsStateWithLifecycle()
    var currentDestination by remember { mutableStateOf(AppDestination.LIBRARY) }
    var pendingSaveImportGame by remember { mutableStateOf<GameLibraryItem?>(null) }
    var pendingSaveExportFile by remember { mutableStateOf<StagedSaveFile?>(null) }

    val launchGuarded: (String, suspend () -> Unit) -> Unit = { actionLabel, block ->
        scope.launch {
            runCatching { block() }
                .onFailure { err ->
                    FabLogger.error("FabulariumApp: $actionLabel failed: ${err.message}")
                    val detail = err.message?.takeIf { it.isNotBlank() }
                    snackbarHostState.showSnackbar(
                        if (detail != null) "$actionLabel failed: $detail" else "$actionLabel failed"
                    )
                }
        }
    }

    LaunchedEffect(Unit) {
        @Suppress("DEPRECATION")
        PreferenceManager.setDefaultValues(context, R.xml.preferences, false)
        runCatching {
            CoreAssetsInstaller.ensureCoreAssets(context, forceOverwrite = false)
            libraryRepository.loadFromDb(settingsState.serverUrl)
        }.onFailure { err ->
            FabLogger.error("FabulariumApp: initial startup failed: ${err.message}")
            snackbarHostState.showSnackbar(
                err.message?.takeIf { it.isNotBlank() }
                    ?.let { "Library load error: $it" }
                    ?: "Could not load story library"
            )
        }
    }

    LaunchedEffect(libraryState.statusMessage) {
        val msg = libraryState.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        libraryRepository.clearStatusMessage()
    }

    val importStoriesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            launchGuarded("Import stories") { libraryRepository.importStories(uris, settingsState.serverUrl) }
        }
    }

    val importFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        if (treeUri != null) {
            launchGuarded("Import folder") { libraryRepository.importFolder(treeUri, settingsState.serverUrl) }
        }
    }

    val importSaveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        val game = pendingSaveImportGame
        pendingSaveImportGame = null
        if (uri != null && game != null) {
            launchGuarded("Import save") {
                libraryRepository.importSaveForGame(game.ifid, GLKConstants.fileusage_SavedGame, uri)
            }
        }
    }

    val exportSaveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri: Uri? ->
        val save = pendingSaveExportFile
        pendingSaveExportFile = null
        if (uri != null && save != null) {
            launchGuarded("Export save") { libraryRepository.exportSaveForGame(save.file, uri) }
        }
    }

    val launchGame: (GameLibraryItem) -> Unit = { game ->
        val f = File(game.filePath)
        if (!f.exists()) {
            scope.launch {
                snackbarHostState.showSnackbar("Story file missing on disk. Try refreshing or re-importing.")
            }
        } else {
            val intent = Intent(context, GLKActivity::class.java).apply {
                putExtra(MainActivity.GAME_PATH, game.filePath)
                putExtra(MainActivity.GAME_FORMAT, game.format)
                putExtra(MainActivity.GAME_IFID, game.ifid)
                putExtra(MainActivity.USER_PREFS, PreferencesActivity.getReadOnlyPrefs(context))
            }
            context.startActivity(intent)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val postureSpec = ResponsivePostureSpec.classify(maxWidth, maxHeight)
        val useRail = postureSpec.useNavigationRail

        Scaffold(
            topBar = {
                if (postureSpec.showTopAppBar) {
                    CenterAlignedTopAppBar(
                        title = {
                            val titleResId = when (currentDestination) {
                                AppDestination.LIBRARY -> R.string.title_fabularium
                                AppDestination.WORKSPACE -> R.string.title_workspace
                                AppDestination.SETTINGS -> R.string.title_settings
                            }
                            Text(stringResource(titleResId))
                        }
                    )
                }
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar {
                        AppDestination.entries.forEach { dest ->
                            val label = stringResource(dest.labelResId)
                            NavigationBarItem(
                                selected = currentDestination == dest,
                                onClick = { currentDestination = dest },
                                icon = { Icon(dest.icon, contentDescription = label) },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(modifier = Modifier.fillMaxHeight()) {
                        AppDestination.entries.forEach { dest ->
                            val label = stringResource(dest.labelResId)
                            NavigationRailItem(
                                selected = currentDestination == dest,
                                onClick = { currentDestination = dest },
                                icon = { Icon(dest.icon, contentDescription = label) },
                                label = { Text(label) }
                            )
                        }
                    }
                }

                when (currentDestination) {
                    AppDestination.LIBRARY -> {
                        GameLibraryScreen(
                            uiState = libraryState,
                            onSearchQueryChange = libraryRepository::setSearchQuery,
                            onSelectSort = libraryRepository::setSort,
                            onImportStoriesClick = { importStoriesLauncher.launch(arrayOf("*/*")) },
                            onImportFolderClick = { importFolderLauncher.launch(null) },
                            onRefreshClick = {
                                launchGuarded("Scan library") { libraryRepository.rescanGamesDirectory(settingsState.serverUrl) }
                            },
                            onFetchMissingCovers = {
                                launchGuarded("Fetch covers") {
                                    libraryRepository.fetchMissingMetadataAndCovers(
                                        serverUrl = settingsState.serverUrl,
                                        forceAllMissing = true
                                    )
                                }
                            },
                            onCancelFetchMetadata = libraryRepository::cancelMetadataFetch,
                            onSelectGame = { libraryRepository.selectGame(it.ifid) },
                            onPlayGame = launchGame,
                            onFetchMetadata = { game ->
                                launchGuarded("Fetch metadata") {
                                    libraryRepository.downloadMetadataFromIfdb(game.ifid, settingsState.serverUrl)
                                }
                            },
                            onDownloadResource = { game, resource ->
                                libraryRepository.downloadResourceForGame(game.ifid, resource)
                            },
                            onImportSaveForGame = { game ->
                                pendingSaveImportGame = game
                                importSaveLauncher.launch(arrayOf("*/*"))
                            },
                            onExportSaveFile = { save ->
                                pendingSaveExportFile = save
                                exportSaveLauncher.launch(save.fileName)
                            },
                            onDeleteSaveFile = { save ->
                                launchGuarded("Delete save") { libraryRepository.deleteSaveForGame(save.file) }
                            },
                            onRemoveGame = { game, deleteFile ->
                                launchGuarded("Remove story") { libraryRepository.removeGame(game.ifid, deleteFile) }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    AppDestination.WORKSPACE -> {
                        WorkspaceScreen(
                            onAddFileToLibrary = { file ->
                                val ext = file.extension.lowercase(Locale.ROOT)
                                val guessedFormat = when (ext) {
                                    "z1", "z2", "z3", "z4", "z5", "z6", "z7", "z8", "zblorb", "zlb" -> "zcode"
                                    "ulx", "gblorb", "glb", "blb" -> "glulx"
                                    "t3" -> "tads3"
                                    "t2", "gam" -> "tads2"
                                    "taf" -> "adrift"
                                    "hex" -> "hugo"
                                    "html", "htm" -> "html"
                                    else -> "glulx"
                                }
                                launchGuarded("Add story to Library") {
                                    libraryRepository.addManualStory(
                                        file = file,
                                        title = file.nameWithoutExtension,
                                        author = "Unknown author",
                                        format = guessedFormat
                                    )
                                    snackbarHostState.showSnackbar("Added ${file.name} to Library")
                                }
                            },
                            onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    AppDestination.SETTINGS -> {
                        SettingsScreen(
                            settingsRepository = settingsRepository,
                            onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}
