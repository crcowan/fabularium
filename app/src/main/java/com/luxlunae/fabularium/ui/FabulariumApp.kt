package com.luxlunae.fabularium.ui

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luxlunae.fabularium.MainActivity
import com.luxlunae.fabularium.PreferencesActivity
import com.luxlunae.fabularium.R
import com.luxlunae.fabularium.play.GameLibraryItem
import com.luxlunae.fabularium.ui.components.ResponsivePostureSpec
import com.luxlunae.fabularium.ui.library.GameLibraryScreen
import com.luxlunae.fabularium.ui.settings.SettingsScreen
import com.luxlunae.fabularium.ui.workspace.WorkspaceScreen
import com.luxlunae.glk.GLKActivity
import kotlinx.coroutines.launch
import java.io.File

private tailrec fun Context.findComponentActivity(): ComponentActivity {
    return when (this) {
        is ComponentActivity -> this
        is ContextWrapper -> baseContext.findComponentActivity()
        else -> error("FabulariumApp must be hosted inside a ComponentActivity")
    }
}

/**
 * Top-level Material 3 adaptive shell supporting both compact phones (bottom NavigationBar)
 * and wider tablets/foldables (NavigationRail + multi-pane Library detail view).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FabulariumApp() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val componentActivity = remember(context) { context.findComponentActivity() }
    val appViewModel = remember(componentActivity) {
        ViewModelProvider(componentActivity)[FabulariumAppViewModel::class.java]
    }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val saveableStateHolder = rememberSaveableStateHolder()

    val settingsState by appViewModel.settingsRepository.state.collectAsStateWithLifecycle()
    val libraryState by appViewModel.libraryRepository.state.collectAsStateWithLifecycle()
    val currentDestination by appViewModel.currentDestination.collectAsStateWithLifecycle()

    DisposableEffect(appViewModel, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                appViewModel.onHostResumed()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(appViewModel) {
        appViewModel.ensureStartupLoaded()
    }

    LaunchedEffect(appViewModel) {
        appViewModel.uiMessages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(libraryState.statusMessage) {
        val msg = libraryState.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        appViewModel.clearStatusMessage()
    }

    val importStoriesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        appViewModel.importStories(uris)
    }

    val importFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        if (treeUri != null) {
            appViewModel.importFolder(treeUri)
        }
    }

    val importSaveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        appViewModel.handleSaveImportResult(uri)
    }

    val exportSaveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri: Uri? ->
        appViewModel.handleSaveExportResult(uri)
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
                                onClick = { appViewModel.setDestination(dest) },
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
                                onClick = { appViewModel.setDestination(dest) },
                                icon = { Icon(dest.icon, contentDescription = label) },
                                label = { Text(label) }
                            )
                        }
                    }
                }

                saveableStateHolder.SaveableStateProvider(currentDestination.name) {
                    when (currentDestination) {
                        AppDestination.LIBRARY -> {
                            GameLibraryScreen(
                                uiState = libraryState,
                                onSearchQueryChange = appViewModel::setSearchQuery,
                                onSelectSort = appViewModel::setSort,
                                onImportStoriesClick = { importStoriesLauncher.launch(arrayOf("*/*")) },
                                onImportFolderClick = { importFolderLauncher.launch(null) },
                                onRefreshClick = appViewModel::rescanLibrary,
                                onFetchMissingCovers = appViewModel::fetchMissingCovers,
                                onCancelFetchMetadata = appViewModel::cancelFetchMetadata,
                                onSelectGame = { appViewModel.selectGame(it.ifid) },
                                onPlayGame = launchGame,
                                onFetchMetadata = appViewModel::fetchMetadata,
                                onDownloadResource = appViewModel::downloadResource,
                                onImportSaveForGame = { game ->
                                    appViewModel.prepareSaveImport(game)
                                    importSaveLauncher.launch(arrayOf("*/*"))
                                },
                                onExportSaveFile = { save ->
                                    appViewModel.prepareSaveExport(save)
                                    exportSaveLauncher.launch(save.fileName)
                                },
                                onDeleteSaveFile = appViewModel::deleteSave,
                                onRemoveGame = appViewModel::removeGame,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        AppDestination.WORKSPACE -> {
                            WorkspaceScreen(
                                onAddFileToLibrary = appViewModel::addManualStoryFromWorkspace,
                                onShowMessage = appViewModel::postMessage,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        AppDestination.SETTINGS -> {
                            SettingsScreen(
                                settingsRepository = appViewModel.settingsRepository,
                                onShowMessage = appViewModel::postMessage,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}
