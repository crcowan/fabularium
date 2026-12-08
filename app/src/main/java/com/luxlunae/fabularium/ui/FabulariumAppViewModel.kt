package com.luxlunae.fabularium.ui

import android.app.Application
import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.luxlunae.fabularium.FabLogger
import com.luxlunae.fabularium.R
import com.luxlunae.fabularium.play.GameLibraryItem
import com.luxlunae.fabularium.play.GameLibraryRepository
import com.luxlunae.fabularium.play.IfdbResourceLink
import com.luxlunae.fabularium.play.LibrarySortField
import com.luxlunae.fabularium.prefs.FabulariumSettingsRepository
import com.luxlunae.fabularium.storage.CoreAssetsInstaller
import com.luxlunae.fabularium.storage.StagedSaveFile
import com.luxlunae.glk.GLKConstants
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

enum class AppDestination(val labelResId: Int, val icon: ImageVector) {
    LIBRARY(R.string.nav_library, Icons.Default.Home),
    WORKSPACE(R.string.nav_workspace, Icons.AutoMirrored.Filled.List),
    SETTINGS(R.string.nav_settings, Icons.Default.Settings)
}

/**
 * Activity-retained [AndroidViewModel] backing the top-level Fabularium shell (`FabulariumApp`).
 *
 * Owns [GameLibraryRepository], [FabulariumSettingsRepository], long-lived library/IFDB/SAF
 * coroutines (`viewModelScope`), and `SavedStateHandle`-backed pending SAF targets so orientation
 * flips, multi-window resizes, and external file pickers never drop transfers or state.
 */
class FabulariumAppViewModel(
    application: Application,
    private val savedStateHandle: SavedStateHandle
) : AndroidViewModel(application) {

    val libraryRepository = GameLibraryRepository(application)
    val settingsRepository = FabulariumSettingsRepository(application)

    private val _currentDestination = MutableStateFlow(
        AppDestination.entries.firstOrNull { it.name == savedStateHandle.get<String>(KEY_DEST) }
            ?: AppDestination.LIBRARY
    )
    val currentDestination: StateFlow<AppDestination> = _currentDestination.asStateFlow()

    private val _uiMessages = MutableSharedFlow<String>(extraBufferCapacity = 12)
    val uiMessages: SharedFlow<String> = _uiMessages.asSharedFlow()

    private var startupTriggered = false

    init {
        savedStateHandle.get<String>(KEY_SELECTED_IFID)?.let { restored ->
            libraryRepository.selectGame(restored)
        }
    }

    fun ensureStartupLoaded() {
        if (startupTriggered) return
        startupTriggered = true
        viewModelScope.launch {
            runCatching {
                val appCtx = getApplication<Application>()
                CoreAssetsInstaller.ensureCoreAssets(appCtx, forceOverwrite = false)
                libraryRepository.loadFromDb(settingsRepository.state.value.serverUrl)
                savedStateHandle.get<String>(KEY_SELECTED_IFID)?.let { restored ->
                    libraryRepository.selectGame(restored)
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                FabLogger.error("FabulariumAppViewModel: initial startup failed: ${err.message}")
                val detail = err.message?.takeIf { it.isNotBlank() }
                _uiMessages.tryEmit(
                    if (detail != null) "Library load error: $detail" else "Could not load story library"
                )
            }
        }
    }

    fun onHostResumed() {
        settingsRepository.refresh()
    }

    fun setDestination(destination: AppDestination) {
        savedStateHandle[KEY_DEST] = destination.name
        _currentDestination.value = destination
    }

    fun setSearchQuery(query: String) {
        libraryRepository.setSearchQuery(query)
    }

    fun setSort(field: LibrarySortField, ascending: Boolean) {
        libraryRepository.setSort(field, ascending)
    }

    fun selectGame(ifid: String) {
        savedStateHandle[KEY_SELECTED_IFID] = ifid
        libraryRepository.selectGame(ifid)
    }

    fun clearStatusMessage() {
        libraryRepository.clearStatusMessage()
    }

    fun prepareSaveImport(game: GameLibraryItem) {
        savedStateHandle[KEY_PENDING_SAVE_IMPORT_IFID] = game.ifid
    }

    fun handleSaveImportResult(uri: Uri?) {
        val ifid = savedStateHandle.remove<String>(KEY_PENDING_SAVE_IMPORT_IFID)
        if (uri != null && !ifid.isNullOrBlank()) {
            launchGuarded("Import save") {
                libraryRepository.importSaveForGame(ifid, GLKConstants.fileusage_SavedGame, uri)
            }
        }
    }

    fun prepareSaveExport(save: StagedSaveFile) {
        savedStateHandle[KEY_PENDING_SAVE_EXPORT_PATH] = save.file.absolutePath
    }

    fun handleSaveExportResult(uri: Uri?) {
        val path = savedStateHandle.remove<String>(KEY_PENDING_SAVE_EXPORT_PATH)
        if (uri != null && !path.isNullOrBlank()) {
            launchGuarded("Export save") {
                libraryRepository.exportSaveForGame(File(path), uri)
            }
        }
    }

    fun rescanLibrary() {
        launchGuarded("Scan library") {
            libraryRepository.rescanGamesDirectory(settingsRepository.state.value.serverUrl)
        }
    }

    fun importStories(uris: List<Uri>) {
        if (uris.isEmpty()) return
        launchGuarded("Import stories") {
            libraryRepository.importStories(uris, settingsRepository.state.value.serverUrl)
        }
    }

    fun importFolder(treeUri: Uri) {
        launchGuarded("Import folder") {
            libraryRepository.importFolder(treeUri, settingsRepository.state.value.serverUrl)
        }
    }

    fun fetchMissingCovers() {
        launchGuarded("Fetch covers") {
            libraryRepository.fetchMissingMetadataAndCovers(
                serverUrl = settingsRepository.state.value.serverUrl,
                forceAllMissing = true
            )
        }
    }

    fun cancelFetchMetadata() {
        libraryRepository.cancelMetadataFetch()
    }

    fun fetchMetadata(game: GameLibraryItem) {
        launchGuarded("Fetch metadata") {
            libraryRepository.downloadMetadataFromIfdb(game.ifid, settingsRepository.state.value.serverUrl)
        }
    }

    suspend fun downloadResource(game: GameLibraryItem, resource: IfdbResourceLink): File? {
        return libraryRepository.downloadResourceForGame(game.ifid, resource)
    }

    fun deleteSave(save: StagedSaveFile) {
        launchGuarded("Delete save") {
            libraryRepository.deleteSaveForGame(save.file)
        }
    }

    fun removeGame(game: GameLibraryItem, deleteFile: Boolean) {
        launchGuarded("Remove story") {
            libraryRepository.removeGame(game.ifid, deleteFile)
        }
    }

    fun addManualStoryFromWorkspace(file: File) {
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
            _uiMessages.tryEmit("Added ${file.name} to Library")
        }
    }

    fun postMessage(message: String) {
        _uiMessages.tryEmit(message)
    }

    private fun launchGuarded(actionLabel: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            runCatching { block() }
                .onFailure { err ->
                    if (err is CancellationException) throw err
                    FabLogger.error("FabulariumAppViewModel: $actionLabel failed: ${err.message}")
                    val detail = err.message?.takeIf { it.isNotBlank() }
                    _uiMessages.tryEmit(
                        if (detail != null) "$actionLabel failed: $detail" else "$actionLabel failed"
                    )
                }
        }
    }

    override fun onCleared() {
        settingsRepository.release()
        super.onCleared()
    }

    companion object {
        private const val KEY_DEST = "fabularium_destination"
        private const val KEY_SELECTED_IFID = "fabularium_selected_ifid"
        private const val KEY_PENDING_SAVE_IMPORT_IFID = "pending_save_import_ifid"
        private const val KEY_PENDING_SAVE_EXPORT_PATH = "pending_save_export_path"
    }
}
