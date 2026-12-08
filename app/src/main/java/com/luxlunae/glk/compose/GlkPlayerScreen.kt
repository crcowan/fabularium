package com.luxlunae.glk.compose

import android.annotation.SuppressLint
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luxlunae.fabularium.PreferencesActivity
import com.luxlunae.fabularium.R
import com.luxlunae.fabularium.play.GueMapAutoFollowEngine
import com.luxlunae.fabularium.play.GueMapCodec
import com.luxlunae.fabularium.play.GueMapDocument
import com.luxlunae.fabularium.play.GueMapEditor
import com.luxlunae.fabularium.play.GueMapFollowState
import com.luxlunae.fabularium.play.GueMapPathfinder
import com.luxlunae.fabularium.play.GueMapSaveSlotSnapshot
import com.luxlunae.fabularium.play.GueMapSaveSlotsJson
import com.luxlunae.fabularium.play.GueMapSessionStore
import com.luxlunae.fabularium.play.GueRoomCorner
import com.luxlunae.fabularium.play.LocalGameDoc
import com.luxlunae.fabularium.prefs.CommandTranscriptInputHelper
import com.luxlunae.fabularium.prefs.FabulariumSettingsRepository
import com.luxlunae.fabularium.ui.components.DevicePosture
import com.luxlunae.fabularium.ui.components.GueMapNewMapDialog
import com.luxlunae.fabularium.ui.components.GueMapSaveAsDialog
import com.luxlunae.fabularium.ui.components.InGameDocsDialog
import com.luxlunae.fabularium.ui.components.InGameGueMapPanel
import com.luxlunae.fabularium.ui.components.PlayerMapSplitMode
import com.luxlunae.fabularium.ui.components.QuickChipEditorDialog
import com.luxlunae.fabularium.ui.components.ResponsivePostureSpec
import com.luxlunae.glk.GLKConstants
import com.luxlunae.glk.model.GLKModel
import com.luxlunae.glk.repository.GlkInputRequest
import com.luxlunae.glk.repository.GlkMapperTelemetry
import com.luxlunae.glk.repository.GlkSessionRepository
import com.luxlunae.glk.repository.GlkSessionStatus
import com.luxlunae.glk.repository.GlkStyledRun
import com.luxlunae.glk.repository.GlkWindowNode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

private data class TextCursorState(
    val clearGeneration: Long,
    val runCount: Int
)

private data class PendingTurnCommand(
    val command: String,
    val baselineCursors: Map<Int, TextCursorState>,
    val baselineLineGen: Int,
    val preTurnRoomKey: String = ""
)

private fun captureBufferCursors(windowsById: Map<Int, GlkWindowNode>): Map<Int, TextCursorState> {
    val result = HashMap<Int, TextCursorState>()
    windowsById.values.filterIsInstance<GlkWindowNode.TextBuffer>().forEach { tb ->
        result[tb.windowId] = TextCursorState(tb.clearGeneration, tb.runs.size)
    }
    return result
}

private fun extractBufferDeltas(
    windowsById: Map<Int, GlkWindowNode>,
    cursors: MutableMap<Int, TextCursorState>
): List<String> {
    val segments = mutableListOf<String>()
    windowsById.values.filterIsInstance<GlkWindowNode.TextBuffer>().forEach { tb ->
        val prev = cursors[tb.windowId]
        val startIdx = if (prev != null && prev.clearGeneration == tb.clearGeneration) {
            prev.runCount.coerceIn(0, tb.runs.size)
        } else {
            0
        }
        if (startIdx < tb.runs.size) {
            val delta = tb.runs.subList(startIdx, tb.runs.size)
                .joinToString(separator = "") { it.text }
                .trim()
            if (delta.isNotEmpty()) {
                segments.add(delta)
            }
            cursors[tb.windowId] = TextCursorState(tb.clearGeneration, tb.runs.size)
        }
    }
    return segments
}

private fun extractBufferDeltaRuns(
    windowsById: Map<Int, GlkWindowNode>,
    cursors: Map<Int, TextCursorState>
): List<GlkStyledRun> {
    val deltaRuns = mutableListOf<GlkStyledRun>()
    windowsById.values.filterIsInstance<GlkWindowNode.TextBuffer>().forEach { tb ->
        val prev = cursors[tb.windowId]
        val startIdx = if (prev != null && prev.clearGeneration == tb.clearGeneration) {
            prev.runCount.coerceIn(0, tb.runs.size)
        } else {
            0
        }
        if (startIdx < tb.runs.size) {
            deltaRuns.addAll(tb.runs.subList(startIdx, tb.runs.size))
        }
    }
    return deltaRuns
}

private fun collectRecentBufferRuns(
    windowsById: Map<Int, GlkWindowNode>,
    maxRuns: Int = 16
): List<GlkStyledRun> {
    val all = windowsById.values.filterIsInstance<GlkWindowNode.TextBuffer>().flatMap { it.runs }
    val recent = if (all.size <= maxRuns) all else all.takeLast(maxRuns)
    return recent.asReversed()
}

private fun collectStatusLines(node: GlkWindowNode?): List<String> = when (node) {
    is GlkWindowNode.Pair -> collectStatusLines(node.first) + collectStatusLines(node.second)
    is GlkWindowNode.TextGrid -> node.lines.map { it.plainText }.filter { it.isNotBlank() }
    is GlkWindowNode.TextBuffer -> if (node.isStatusBanner) {
        node.runs.joinToString(separator = "") { it.text }.lines().filter { it.isNotBlank() }
    } else {
        emptyList()
    }
    else -> emptyList()
}

private fun withRoomArrival(
    state: GueMapFollowState,
    newRoomIndex: Int,
    telemetry: GlkMapperTelemetry,
    previousRoomKey: String = "",
    previousRoomIndex: Int? = null
): GueMapFollowState {
    val updatedBindings = if (telemetry.hasRoomId) {
        val mutable = state.roomKeyBindings.toMutableMap()
        if (previousRoomIndex != null &&
            previousRoomKey.isNotEmpty() &&
            previousRoomKey != telemetry.roomKey &&
            !mutable.containsKey(previousRoomKey)
        ) {
            mutable[previousRoomKey] = previousRoomIndex
        }
        val sameKeyAcrossDistinctRooms = previousRoomIndex != null &&
            newRoomIndex != previousRoomIndex &&
            previousRoomKey.isNotEmpty() &&
            telemetry.roomKey == previousRoomKey
        if (sameKeyAcrossDistinctRooms) {
            // A Global 0 value that stays identical across two distinct rooms is not a room ID.
            mutable.remove(telemetry.roomKey)
        } else if (previousRoomKey.isEmpty() || telemetry.roomKey != previousRoomKey || !mutable.containsKey(telemetry.roomKey)) {
            mutable[telemetry.roomKey] = newRoomIndex
        }
        mutable
    } else {
        state.roomKeyBindings
    }
    return state.copy(
        currentRoomIndex = newRoomIndex,
        visitedRooms = state.visitedRooms + setOfNotNull(previousRoomIndex, newRoomIndex),
        roomKeyBindings = updatedBindings
    )
}

private fun anchorRoomInDoc(
    doc: GueMapDocument,
    statusLines: List<String>,
    telemetry: GlkMapperTelemetry,
    roomKeyBindings: Map<String, Int>
): GueMapAutoFollowEngine.StatusRoomMatch? {
    if (telemetry.hasRoomId) {
        val boundIdx = roomKeyBindings[telemetry.roomKey]?.takeIf { it in doc.rooms.indices }
        if (boundIdx != null) {
            return GueMapAutoFollowEngine.StatusRoomMatch(
                roomIndex = boundIdx,
                isExact = true,
                isConnectorStub = false
            )
        }
    }
    val signals = GueMapAutoFollowEngine.buildStatusSignals(statusLines, telemetry)
    return GueMapAutoFollowEngine.matchRoomFromStatus(doc, signals)
}

/**
 * Full Jetpack Compose gameplay host for interactive fiction sessions, pairing the
 * Material 3 Glk window renderer with the docked native `TextField` command bar,
 * quick-action chips, command history, tap-to-insert word support, `evtype_CharInput`,
 * and Compose SAF file prompts.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlkPlayerScreen(
    model: GLKModel,
    sessionRepository: GlkSessionRepository,
    onViewportSizeChanged: (widthPx: Int, heightPx: Int) -> Unit,
    onSpeakText: (String) -> Unit,
    onStopTts: () -> Unit,
    onConfirmExitGame: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by sessionRepository.uiState.collectAsStateWithLifecycle()
    val settingsRepo = remember(context) { FabulariumSettingsRepository(context) }
    val settingsState by settingsRepo.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    DisposableEffect(settingsRepo, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                settingsRepo.refresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            settingsRepo.release()
        }
    }

    val commandDraftState = remember { mutableStateOf(TextFieldValue("")) }
    var lastLineGenSeen by remember { mutableIntStateOf(-1) }
    var commandHistory by remember { mutableStateOf<List<String>>(emptyList()) }
    var historyCursor by remember { mutableIntStateOf(-1) }
    var draftBeforeHistory by remember { mutableStateOf("") }

    var showChipCustomizer by rememberSaveable { mutableStateOf(false) }
    var showDocsDialog by rememberSaveable { mutableStateOf(false) }
    var builtinKeyboardVisible by rememberSaveable { mutableStateOf(false) }
    var showExitConfirm by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }

    // Interactive GUEmap state
    var showMapPane by rememberSaveable { mutableStateOf(false) }
    var mapReloadSeq by remember { mutableIntStateOf(0) }
    var availableMaps by remember { mutableStateOf<List<LocalGameDoc>>(emptyList()) }
    var activeMapFile by remember { mutableStateOf<File?>(null) }
    var activeMapDoc by remember { mutableStateOf<GueMapDocument?>(null) }
    var loadedDiskDoc by remember { mutableStateOf<GueMapDocument?>(null) }
    var mapLoadError by remember { mutableStateOf<String?>(null) }
    var selectedRoomIndex by remember { mutableStateOf<Int?>(null) }
    var followState by remember { mutableStateOf(GueMapFollowState()) }
    var userSelectedMapManually by remember { mutableStateOf(false) }
    var crossMapSuggestion by remember { mutableStateOf<GueMapSessionStore.MatchedGmpMap?>(null) }
    var pendingTurnCommand by remember { mutableStateOf<PendingTurnCommand?>(null) }
    var autoWalkQueue by remember { mutableStateOf<List<GueMapPathfinder.RouteStep>>(emptyList()) }
    var editMode by remember { mutableStateOf(false) }
    var showNewMapDialog by remember { mutableStateOf(false) }
    var showSaveAsDialog by remember { mutableStateOf(false) }
    var pendingMapSwitchAfterSavePrompt by remember { mutableStateOf<LocalGameDoc?>(null) }
    var docUndoStack by remember { mutableStateOf<List<Pair<GueMapDocument, GueMapFollowState>>>(emptyList()) }
    var duplicateMergeSuggestion by remember { mutableStateOf<Triple<Int, Int, GueRoomCorner>?>(null) }
    var duplicateOriginRoom by remember { mutableStateOf<Int?>(null) }
    var sessionInitialized by remember { mutableStateOf(false) }
    var sessionFollowUndoStack by remember { mutableStateOf<List<GueMapFollowState>>(emptyList()) }
    var lastRestartEpoch by remember { mutableIntStateOf(uiState.mapperTelemetry.restartEpoch) }
    var lastRestoreEpoch by remember { mutableIntStateOf(uiState.mapperTelemetry.restoreEpoch) }
    var lastUndoEpoch by remember { mutableIntStateOf(uiState.mapperTelemetry.undoEpoch) }
    var lastSaveSeqProcessed by remember { mutableLongStateOf(uiState.lastSaveFileEvent?.sequenceId ?: 0L) }
    var pendingRestoreSavePath by remember { mutableStateOf<String?>(null) }
    var lastMaxClearGen by remember { mutableLongStateOf(0L) }
    var manualAnchorStateVersion by remember { mutableLongStateOf(-1L) }
    var lastFollowedStateVersion by remember { mutableLongStateOf(-1L) }
    val mapSaveMutex = remember { Mutex() }

    val spokenProgress = remember { mutableStateMapOf<Int, TextCursorState>() }

    val storyPath = uiState.gamePath.ifBlank { model.mGamePath ?: "" }
    val displayTitle = remember(uiState.gameName, model.mGamePath) {
        val name = uiState.gameName.ifBlank { File(model.mGamePath ?: "").nameWithoutExtension }
        name.ifBlank { "Fabularium" }
    }
    val effectiveIfid = remember(uiState.ifid, model.mIFID, storyPath) {
        uiState.ifid.ifBlank { model.mIFID ?: "" }
            .ifBlank { File(storyPath).nameWithoutExtension }
            .ifBlank { "default" }
    }

    val persistFollowState: (GueMapFollowState) -> Unit = { updated ->
        followState = updated
        scope.launch(Dispatchers.IO) {
            GueMapSessionStore.saveState(context, effectiveIfid, updated)
        }
    }

    val confirmExitAndResetMap: () -> Unit = {
        onStopTts()
        autoWalkQueue = emptyList()
        pendingTurnCommand = null
        pendingRestoreSavePath = null
        sessionFollowUndoStack = emptyList()
        val cleared = followState.clearSessionProgress()
        followState = cleared
        val appCtx = context.applicationContext
        val curIfid = effectiveIfid
        CoroutineScope(Dispatchers.IO).launch {
            GueMapSessionStore.saveState(appCtx, curIfid, cleared)
        }
        onConfirmExitGame()
    }

    val isProtectedOriginal = remember(activeMapFile, effectiveIfid, mapReloadSeq) {
        activeMapFile != null && !GueMapSessionStore.isUserCustomMapFile(context, effectiveIfid, activeMapFile)
    }
    val hasUnsavedOriginalEdits = remember(isProtectedOriginal, loadedDiskDoc, activeMapDoc) {
        isProtectedOriginal &&
            loadedDiskDoc != null &&
            activeMapDoc != null &&
            activeMapDoc != loadedDiskDoc
    }

    val saveActiveMapToDisk: (File, GueMapDocument) -> Unit = { file, docToSave ->
        scope.launch(Dispatchers.IO) {
            mapSaveMutex.withLock {
                runCatching { GueMapSessionStore.saveMapDocument(file, docToSave) }
                    .onFailure { err ->
                        withContext(Dispatchers.Main) {
                            mapLoadError = err.message ?: "Failed to save .gmp file"
                        }
                    }
            }
        }
    }

    val persistOrStageMapDoc: (File?, GueMapDocument) -> Unit = { targetFile, updatedDoc ->
        if (targetFile != null && GueMapSessionStore.isUserCustomMapFile(context, effectiveIfid, targetFile)) {
            loadedDiskDoc = updatedDoc
            saveActiveMapToDisk(targetFile, updatedDoc)
        }
    }

    val discardUnsavedMapEdits: () -> Unit = {
        val baseline = loadedDiskDoc
        if (baseline != null) {
            activeMapDoc = baseline
            docUndoStack = emptyList()
            duplicateMergeSuggestion = null
            duplicateOriginRoom = null
            mapLoadError = null
            val clampedCur = followState.currentRoomIndex?.takeIf { it in baseline.rooms.indices }
            val clampedVisited = followState.visitedRooms.filter { it in baseline.rooms.indices }.toSet()
            val clampedBindings = followState.roomKeyBindings.filterValues { it in baseline.rooms.indices }
            selectedRoomIndex = selectedRoomIndex?.takeIf { it in baseline.rooms.indices } ?: clampedCur
            if (clampedCur != followState.currentRoomIndex ||
                clampedVisited != followState.visitedRooms ||
                clampedBindings != followState.roomKeyBindings
            ) {
                persistFollowState(
                    followState.copy(
                        currentRoomIndex = clampedCur,
                        visitedRooms = clampedVisited,
                        roomKeyBindings = clampedBindings
                    )
                )
            }
        }
    }

    val applyMapMutation: (
        newDoc: GueMapDocument,
        nextSelectedRoom: Int?,
        nextCurrentRoom: Int?,
        nextVisitedRooms: Set<Int>?
    ) -> Unit = { newDoc, nextSelectedRoom, nextCurrentRoom, nextVisitedRooms ->
        val prevDoc = activeMapDoc
        val prevFollow = followState
        if (prevDoc != null) {
            docUndoStack = (docUndoStack + (prevDoc to prevFollow)).takeLast(30)
        }
        val normalizedDoc = GueMapEditor.normalizePositiveCoords(newDoc)
        activeMapDoc = normalizedDoc
        mapLoadError = null
        duplicateMergeSuggestion = null
        duplicateOriginRoom = null

        val nextSel = nextSelectedRoom?.takeIf { it in normalizedDoc.rooms.indices }
        selectedRoomIndex = nextSel

        val targetCur = (nextCurrentRoom ?: followState.currentRoomIndex)
            ?.takeIf { it in normalizedDoc.rooms.indices }
        val rawVisited = nextVisitedRooms ?: followState.visitedRooms
        val addedSelected = if (nextSel != null && (prevDoc == null || normalizedDoc.rooms.size > prevDoc.rooms.size)) {
            setOf(nextSel)
        } else {
            emptySet()
        }
        val cleanedVisited = rawVisited.filter { it in normalizedDoc.rooms.indices }.toSet() +
            addedSelected + setOfNotNull(targetCur)
        val roomsShrank = prevDoc != null && normalizedDoc.rooms.size < prevDoc.rooms.size
        val updatedBindings = if (roomsShrank) {
            emptyMap()
        } else {
            followState.roomKeyBindings.filterValues { it in normalizedDoc.rooms.indices }
        }
        if (targetCur != followState.currentRoomIndex ||
            cleanedVisited != followState.visitedRooms ||
            updatedBindings != followState.roomKeyBindings
        ) {
            persistFollowState(
                followState.copy(
                    currentRoomIndex = targetCur,
                    visitedRooms = cleanedVisited,
                    roomKeyBindings = updatedBindings
                )
            )
        }
        persistOrStageMapDoc(activeMapFile, normalizedDoc)
    }

    val undoLastMapEdit: () -> Unit = {
        val last = docUndoStack.lastOrNull()
        if (last != null) {
            val (prevDoc, prevState) = last
            docUndoStack = docUndoStack.dropLast(1)
            activeMapDoc = prevDoc
            mapLoadError = null
            duplicateMergeSuggestion = null
            duplicateOriginRoom = null
            selectedRoomIndex = prevState.currentRoomIndex?.takeIf { it in prevDoc.rooms.indices }
            persistFollowState(
                followState.copy(
                    currentRoomIndex = prevState.currentRoomIndex?.takeIf { it in prevDoc.rooms.indices },
                    visitedRooms = prevState.visitedRooms.filter { it in prevDoc.rooms.indices }.toSet()
                )
            )
            persistOrStageMapDoc(activeMapFile, prevDoc)
        }
    }

    val loadSelectedMapFile: (File, GueMapFollowState?) -> Unit = { file, explicitState ->
        activeMapFile = file
        mapLoadError = null
        crossMapSuggestion = null
        docUndoStack = emptyList()
        duplicateMergeSuggestion = null
        duplicateOriginRoom = null
        sessionFollowUndoStack = emptyList()
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching { file.inputStream().use { GueMapCodec.read(it) } }
            }
            val decoded = res.getOrNull()
            if (decoded == null) {
                activeMapDoc = null
                loadedDiskDoc = null
                editMode = false
                mapLoadError = res.exceptionOrNull()?.message ?: "Failed to read .gmp file"
            } else {
                activeMapDoc = decoded
                loadedDiskDoc = decoded
                val baseState = explicitState ?: followState
                val sameMap = baseState.activeMapPath == file.absolutePath
                val telemetry = uiState.mapperTelemetry
                val preservedBindings = if (sameMap) {
                    baseState.roomKeyBindings.filterValues { it in decoded.rooms.indices }
                } else {
                    emptyMap()
                }
                var validCur = baseState.currentRoomIndex?.takeIf { sameMap && it in decoded.rooms.indices }
                var validVisited = if (sameMap) {
                    baseState.visitedRooms.filter { it in decoded.rooms.indices }.toSet()
                } else {
                    emptySet()
                }
                var nextBindings = preservedBindings
                if (validCur == null) {
                    val statusLines = collectStatusLines(uiState.rootWindow)
                    val match = anchorRoomInDoc(decoded, statusLines, telemetry, preservedBindings)
                    if (match != null && (match.isExact || !match.isConnectorStub)) {
                        validCur = match.roomIndex
                        validVisited = validVisited + match.roomIndex
                        if (telemetry.hasRoomId) {
                            nextBindings = nextBindings + (telemetry.roomKey to match.roomIndex)
                        }
                    }
                } else if (telemetry.hasRoomId && !nextBindings.containsKey(telemetry.roomKey)) {
                    nextBindings = nextBindings + (telemetry.roomKey to validCur)
                }
                val nextState = baseState.copy(
                    activeMapPath = file.absolutePath,
                    currentRoomIndex = validCur,
                    visitedRooms = validVisited,
                    roomKeyBindings = nextBindings
                )
                selectedRoomIndex = validCur
                autoWalkQueue = emptyList()
                pendingTurnCommand = null
                lastFollowedStateVersion = uiState.stateVersion
                persistFollowState(nextState)
            }
        }
    }

    // Clear ephemeral map position when interpreter terminates (quit / exit / fatal error)
    LaunchedEffect(uiState.status) {
        if (uiState.status is GlkSessionStatus.Exited || uiState.status is GlkSessionStatus.Error) {
            autoWalkQueue = emptyList()
            pendingTurnCommand = null
            pendingRestoreSavePath = null
            sessionFollowUndoStack = emptyList()
            selectedRoomIndex = null
            val cleared = followState.clearSessionProgress()
            if (followState != cleared) {
                persistFollowState(cleared)
            }
        }
    }

    // Discover local/downloaded .gmp maps & initialize fresh session state (never retaining dead quit state)
    LaunchedEffect(effectiveIfid, storyPath, displayTitle, mapReloadSeq) {
        val statusLines = collectStatusLines(uiState.rootWindow)
        val telemetry = uiState.mapperTelemetry
        val isInitialLaunch = !sessionInitialized
        sessionInitialized = true
        val (maps, saved, statusMatched) = withContext(Dispatchers.IO) {
            val found = GueMapSessionStore.discoverMapsForGame(context, effectiveIfid, storyPath, displayTitle)
            val rawState = GueMapSessionStore.loadState(context, effectiveIfid)
            val state = if (isInitialLaunch && (rawState.currentRoomIndex != null || rawState.visitedRooms.isNotEmpty())) {
                rawState.clearSessionProgress().also {
                    GueMapSessionStore.saveState(context, effectiveIfid, it)
                }
            } else {
                rawState
            }
            val savedFile = state.activeMapPath.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.isFile }
            val matched = if (state.currentRoomIndex == null || savedFile == null) {
                GueMapSessionStore.findBestMapMatchForStatus(found, statusLines, telemetry = telemetry)
            } else {
                null
            }
            Triple(found, state, matched)
        }
        availableMaps = maps
        if (activeMapFile == null) {
            val savedFile = saved.activeMapPath.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.isFile }
            if (statusMatched != null && statusMatched.isExactMatch && (savedFile == null || saved.currentRoomIndex == null)) {
                val baseForMap = if (saved.activeMapPath == statusMatched.file.absolutePath) {
                    saved
                } else {
                    saved.copy(activeMapPath = statusMatched.file.absolutePath, roomKeyBindings = emptyMap())
                }
                val anchoredState = withRoomArrival(
                    state = baseForMap.clearSessionProgress(),
                    newRoomIndex = statusMatched.matchedRoomIndex,
                    telemetry = telemetry
                ).copy(activeMapPath = statusMatched.file.absolutePath)
                activeMapFile = statusMatched.file
                activeMapDoc = statusMatched.document
                loadedDiskDoc = statusMatched.document
                selectedRoomIndex = statusMatched.matchedRoomIndex
                persistFollowState(anchoredState)
            } else {
                val initialFile = savedFile ?: maps.firstOrNull()?.filePath?.let(::File)?.takeIf { it.isFile }
                if (initialFile != null) {
                    loadSelectedMapFile(initialFile, saved)
                } else {
                    followState = saved
                }
            }
        }
    }

    // Track native/Bebek VM lifecycle epochs (save, restore, restart, undo) to keep map state synchronized
    LaunchedEffect(uiState.lastSaveFileEvent, uiState.mapperTelemetry, uiState.stateVersion) {
        val saveEv = uiState.lastSaveFileEvent
        if (saveEv != null && saveEv.sequenceId != lastSaveSeqProcessed) {
            lastSaveSeqProcessed = saveEv.sequenceId
            if (!saveEv.isRestore) {
                val curMapPath = activeMapFile?.absolutePath ?: followState.activeMapPath
                if (curMapPath.isNotBlank()) {
                    val snap = GueMapSaveSlotSnapshot(
                        saveKey = GueMapSaveSlotsJson.normalizeSaveKey(saveEv.filePath),
                        mapPath = curMapPath,
                        currentRoomIndex = followState.currentRoomIndex,
                        visitedRooms = followState.visitedRooms,
                        roomKey = uiState.mapperTelemetry.roomKey
                    )
                    scope.launch(Dispatchers.IO) {
                        GueMapSessionStore.saveSlotSnapshot(context, effectiveIfid, saveEv.filePath, snap)
                    }
                }
            } else {
                pendingRestoreSavePath = saveEv.filePath
            }
        }

        val telemetry = uiState.mapperTelemetry
        if (telemetry.restoreEpoch > lastRestoreEpoch) {
            lastRestoreEpoch = telemetry.restoreEpoch
            autoWalkQueue = emptyList()
            pendingTurnCommand = null
            sessionFollowUndoStack = emptyList()
            val restorePath = pendingRestoreSavePath
            pendingRestoreSavePath = null
            val statusLines = collectStatusLines(uiState.rootWindow)
            val slot = if (!restorePath.isNullOrBlank()) {
                withContext(Dispatchers.IO) {
                    GueMapSessionStore.loadSlotSnapshot(context, effectiveIfid, restorePath)
                }
            } else {
                null
            }
            val slotFile = slot?.mapPath?.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.isFile }
            val telemetryMatchesSlot = !telemetry.hasRoomId ||
                slot == null ||
                slot.roomKey.isBlank() ||
                slot.roomKey == telemetry.roomKey
            if (slot != null && slotFile != null && telemetryMatchesSlot) {
                if (slotFile.absolutePath == activeMapFile?.absolutePath && activeMapDoc != null) {
                    val doc = activeMapDoc!!
                    val restoredCur = slot.currentRoomIndex?.takeIf { it in doc.rooms.indices }
                        ?: anchorRoomInDoc(doc, statusLines, telemetry, followState.roomKeyBindings)?.roomIndex
                    val restoredVisited = slot.visitedRooms.filter { it in doc.rooms.indices }.toSet() +
                        setOfNotNull(restoredCur)
                    selectedRoomIndex = restoredCur
                    val baseRestored = followState.copy(
                        currentRoomIndex = restoredCur,
                        visitedRooms = restoredVisited
                    )
                    val updated = if (restoredCur != null) {
                        withRoomArrival(baseRestored, restoredCur, telemetry)
                    } else {
                        baseRestored
                    }
                    persistFollowState(updated)
                } else {
                    loadSelectedMapFile(
                        slotFile,
                        followState.copy(
                            activeMapPath = slotFile.absolutePath,
                            currentRoomIndex = slot.currentRoomIndex,
                            visitedRooms = slot.visitedRooms,
                            roomKeyBindings = emptyMap()
                        )
                    )
                }
            } else {
                userSelectedMapManually = false
                val cleared = followState.clearSessionProgress()
                val doc = activeMapDoc
                val reAnchored = doc?.let { anchorRoomInDoc(it, statusLines, telemetry, cleared.roomKeyBindings) }
                if (reAnchored != null) {
                    selectedRoomIndex = reAnchored.roomIndex
                    persistFollowState(withRoomArrival(cleared, reAnchored.roomIndex, telemetry))
                } else {
                    selectedRoomIndex = null
                    persistFollowState(cleared)
                }
            }
        }

        val curClearSum = uiState.windowsById.values
            .filterIsInstance<GlkWindowNode.TextBuffer>()
            .filter { !it.isStatusBanner }
            .sumOf { it.clearGeneration }
        val pendingNorm = pendingTurnCommand?.command?.trim()?.lowercase()
        val heuristicRestart = !telemetry.hasEpochs &&
            curClearSum > lastMaxClearGen &&
            (pendingNorm == "restart" || pendingNorm == "restart game")
        lastMaxClearGen = curClearSum
        if (telemetry.restartEpoch > lastRestartEpoch || heuristicRestart) {
            lastRestartEpoch = telemetry.restartEpoch
            autoWalkQueue = emptyList()
            pendingTurnCommand = null
            pendingRestoreSavePath = null
            sessionFollowUndoStack = emptyList()
            userSelectedMapManually = false
            val statusLines = collectStatusLines(uiState.rootWindow)
            val cleared = followState.clearSessionProgress()
            val doc = activeMapDoc
            val startMatch = doc?.let { anchorRoomInDoc(it, statusLines, telemetry, cleared.roomKeyBindings) }
            if (startMatch != null) {
                selectedRoomIndex = startMatch.roomIndex
                persistFollowState(withRoomArrival(cleared, startMatch.roomIndex, telemetry))
            } else {
                selectedRoomIndex = null
                persistFollowState(cleared)
            }
        }

        if (telemetry.undoEpoch > lastUndoEpoch) {
            lastUndoEpoch = telemetry.undoEpoch
            autoWalkQueue = emptyList()
            pendingTurnCommand = null
            val doc = activeMapDoc
            val prevFollow = sessionFollowUndoStack.lastOrNull()
            if (prevFollow != null) {
                sessionFollowUndoStack = sessionFollowUndoStack.dropLast(1)
                val targetCur = if (telemetry.hasRoomId && doc != null) {
                    followState.roomKeyBindings[telemetry.roomKey]?.takeIf { it in doc.rooms.indices }
                        ?: prevFollow.currentRoomIndex
                } else {
                    prevFollow.currentRoomIndex
                }
                val targetVisited = if (doc != null) {
                    prevFollow.visitedRooms.filter { it in doc.rooms.indices }.toSet() + setOfNotNull(targetCur)
                } else {
                    prevFollow.visitedRooms
                }
                selectedRoomIndex = targetCur
                persistFollowState(
                    followState.copy(
                        currentRoomIndex = targetCur,
                        visitedRooms = targetVisited
                    )
                )
            } else if (doc != null) {
                val statusLines = collectStatusLines(uiState.rootWindow)
                val reAnchored = anchorRoomInDoc(doc, statusLines, telemetry, followState.roomKeyBindings)
                if (reAnchored != null) {
                    selectedRoomIndex = reAnchored.roomIndex
                    persistFollowState(withRoomArrival(followState, reAnchored.roomIndex, telemetry))
                }
            }
        }
    }

    // Re-evaluate status bar & VM telemetry match once story populates TextGrid/banner (or upon moving between zones)
    LaunchedEffect(
        uiState.stateVersion,
        uiState.mapperTelemetry,
        availableMaps,
        activeMapDoc,
        followState.currentRoomIndex,
        followState.autoFollowEnabled,
        userSelectedMapManually
    ) {
        if (availableMaps.isEmpty()) return@LaunchedEffect
        val telemetry = uiState.mapperTelemetry
        val statusLines = collectStatusLines(uiState.rootWindow)
        val curDoc = activeMapDoc
        val hasBoundCurrent = telemetry.hasRoomId &&
            curDoc != null &&
            followState.roomKeyBindings[telemetry.roomKey] in curDoc.rooms.indices
        val signals = GueMapAutoFollowEngine.buildStatusSignals(statusLines, telemetry)
        if (signals.isEmpty() && !hasBoundCurrent) return@LaunchedEffect

        val currentMatch = curDoc?.let { anchorRoomInDoc(it, statusLines, telemetry, followState.roomKeyBindings) }
        val curRoomIdx = followState.currentRoomIndex
        if (curRoomIdx == null && currentMatch != null && (currentMatch.isExact || !currentMatch.isConnectorStub)) {
            crossMapSuggestion = null
            selectedRoomIndex = currentMatch.roomIndex
            lastFollowedStateVersion = uiState.stateVersion
            persistFollowState(
                withRoomArrival(
                    state = followState,
                    newRoomIndex = currentMatch.roomIndex,
                    telemetry = telemetry
                )
            )
            return@LaunchedEffect
        }

        // Reconcile room changes triggered outside standard Line input (hyperlinks, Char menus, teleports,
        // or missed turn completions) without overriding explicit manual user "You Are Here" placement.
        if (curDoc != null &&
            curRoomIdx != null &&
            pendingTurnCommand == null &&
            followState.autoFollowEnabled &&
            !followState.autoMapEnabled &&
            uiState.activeInput is GlkInputRequest.Line &&
            uiState.stateVersion != manualAnchorStateVersion &&
            uiState.stateVersion != lastFollowedStateVersion
        ) {
            val contradictsExactStatus = currentMatch != null &&
                currentMatch.isExact &&
                !currentMatch.isConnectorStub
            val boundIdx = if (telemetry.hasRoomId) {
                followState.roomKeyBindings[telemetry.roomKey]?.takeIf {
                    it in curDoc.rooms.indices &&
                        it != curRoomIdx &&
                        (!contradictsExactStatus || currentMatch.roomIndex == it)
                }
            } else {
                null
            }
            val targetIdx = boundIdx ?: run {
                if (currentMatch != null && currentMatch.isExact && !currentMatch.isConnectorStub && currentMatch.roomIndex != curRoomIdx) {
                    val isAdjacent = GueMapPathfinder.outgoingExits(curDoc, curRoomIdx)
                        .count { it.toRoom == currentMatch.roomIndex } == 1
                    val candidateRoom = curDoc.rooms[currentMatch.roomIndex]
                    val candidateKey = (candidateRoom.titleLines.firstOrNull() ?: candidateRoom.singleLineTitle).trim()
                    val isUniqueRoom = candidateKey.isNotEmpty() && curDoc.rooms.count { r ->
                        !r.isCorner && (r.titleLines.firstOrNull() ?: r.singleLineTitle).trim().equals(candidateKey, ignoreCase = true)
                    } == 1
                    if (isAdjacent || isUniqueRoom) currentMatch.roomIndex else null
                } else {
                    null
                }
            }
            if (targetIdx != null) {
                crossMapSuggestion = null
                sessionFollowUndoStack = (sessionFollowUndoStack + followState).takeLast(16)
                if (selectedRoomIndex == curRoomIdx || selectedRoomIndex == null) {
                    selectedRoomIndex = targetIdx
                }
                lastFollowedStateVersion = uiState.stateVersion
                persistFollowState(
                    withRoomArrival(
                        state = followState,
                        newRoomIndex = targetIdx,
                        telemetry = telemetry,
                        previousRoomIndex = curRoomIdx
                    )
                )
                return@LaunchedEffect
            }
        }

        if (currentMatch == null && availableMaps.isNotEmpty()) {
            val otherMatch = withContext(Dispatchers.IO) {
                GueMapSessionStore.findBestMapMatchForStatus(
                    maps = availableMaps,
                    statusLines = statusLines,
                    excludePath = activeMapFile?.absolutePath,
                    telemetry = telemetry
                )
            }
            val matchedTitle = otherMatch?.document?.rooms?.getOrNull(otherMatch.matchedRoomIndex)
                ?.singleLineTitle?.trim()?.lowercase().orEmpty()
            val isConnectorStub = matchedTitle.startsWith("to ") || matchedTitle.startsWith("from ")
            val shouldAutoSwitch = otherMatch != null &&
                otherMatch.isExactMatch &&
                !isConnectorStub &&
                !userSelectedMapManually &&
                !hasUnsavedOriginalEdits &&
                !followState.autoMapEnabled &&
                (followState.currentRoomIndex == null || followState.autoFollowEnabled)
            if (otherMatch != null && shouldAutoSwitch) {
                crossMapSuggestion = null
                docUndoStack = emptyList()
                sessionFollowUndoStack = emptyList()
                duplicateMergeSuggestion = null
                duplicateOriginRoom = null
                activeMapFile = otherMatch.file
                activeMapDoc = otherMatch.document
                loadedDiskDoc = otherMatch.document
                selectedRoomIndex = otherMatch.matchedRoomIndex
                autoWalkQueue = emptyList()
                pendingTurnCommand = null
                val resetForNewMap = followState.copy(
                    activeMapPath = otherMatch.file.absolutePath,
                    roomKeyBindings = emptyMap()
                ).clearSessionProgress()
                persistFollowState(
                    withRoomArrival(
                        state = resetForNewMap,
                        newRoomIndex = otherMatch.matchedRoomIndex,
                        telemetry = telemetry
                    )
                )
            } else {
                crossMapSuggestion = otherMatch
            }
        } else {
            crossMapSuggestion = null
        }
    }

    val importGmpLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val imported = withContext(Dispatchers.IO) {
                runCatching { GueMapSessionStore.importGmpFromUri(context, effectiveIfid, uri) }
            }
            imported.onSuccess { destFile ->
                mapReloadSeq++
                loadSelectedMapFile(
                    destFile,
                    followState.copy(activeMapPath = destFile.absolutePath, currentRoomIndex = null, visitedRooms = emptySet())
                )
            }.onFailure { err ->
                mapLoadError = err.message ?: "Could not import .gmp file"
            }
        }
    }

    val exportGmpLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val doc = activeMapDoc ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching { GueMapSessionStore.exportGmpToUri(context, doc, uri) }
            }
            res.onFailure { err ->
                mapLoadError = err.message ?: "Could not export .gmp file"
            }
        }
    }

    val launchExportGmp: () -> Unit = {
        val doc = activeMapDoc
        if (doc != null) {
            val suggested = (activeMapFile?.nameWithoutExtension ?: doc.name.ifBlank { displayTitle })
                .replace(Regex("[^A-Za-z0-9._-]+"), "_")
                .trim('_')
                .ifBlank { "map" } + ".gmp"
            exportGmpLauncher.launch(suggested)
        }
    }

    val submitLineWithWin: (String, Int, Int?) -> Unit = { rawText, terminator, overrideWinId ->
        onStopTts()
        val req = uiState.activeInput as? GlkInputRequest.Line
        val targetWinId = overrideWinId ?: req?.windowId
        val baseline = captureBufferCursors(uiState.windowsById)
        val genBefore = req?.eventGeneration ?: -1
        val submitted = sessionRepository.submitLineInput(
            text = rawText,
            terminatorKeyCode = terminator,
            windowId = targetWinId
        )
        if (submitted) {
            commandHistory = CommandTranscriptInputHelper.recordHistory(commandHistory, rawText)
            historyCursor = -1
            commandDraftState.value = TextFieldValue("")
            if (activeMapDoc != null &&
                (followState.autoFollowEnabled || followState.autoMapEnabled || autoWalkQueue.isNotEmpty())
            ) {
                pendingTurnCommand = PendingTurnCommand(
                    command = rawText,
                    baselineCursors = baseline,
                    baselineLineGen = genBefore,
                    preTurnRoomKey = uiState.mapperTelemetry.roomKey
                )
            }
        } else {
            autoWalkQueue = emptyList()
        }
    }

    val submitLine: (String, Int) -> Unit = { rawText, terminator ->
        submitLineWithWin(rawText, terminator, null)
    }

    // Synchronize TextField initial text, run turn-by-turn map follow-along, and step safe auto-walk
    LaunchedEffect(uiState.activeInput, uiState.stateVersion) {
        val req = uiState.activeInput
        if (req !is GlkInputRequest.Line) {
            if (req !is GlkInputRequest.None) {
                autoWalkQueue = emptyList()
                // Preserve pendingTurnCommand across Char ("[More]") pauses so post-pager line return still updates the map
                if (uiState.status is GlkSessionStatus.Exited || uiState.status is GlkSessionStatus.Error) {
                    pendingTurnCommand = null
                }
            }
            return@LaunchedEffect
        }

        if (req.eventGeneration != lastLineGenSeen) {
            lastLineGenSeen = req.eventGeneration
            commandDraftState.value = TextFieldValue(
                text = req.initialText,
                selection = TextRange(req.initialText.length)
            )
            historyCursor = -1
        }

        val telemetry = uiState.mapperTelemetry
        if (telemetry.restartEpoch != lastRestartEpoch ||
            telemetry.restoreEpoch != lastRestoreEpoch ||
            telemetry.undoEpoch != lastUndoEpoch
        ) {
            return@LaunchedEffect
        }

        val pending = pendingTurnCommand
        if (pending != null && req.eventGeneration != pending.baselineLineGen) {
            pendingTurnCommand = null
            pendingRestoreSavePath = null
            val doc = activeMapDoc
            if (doc != null && (followState.autoFollowEnabled || followState.autoMapEnabled)) {
                val mutableCursors = pending.baselineCursors.toMutableMap()
                val deltaText = extractBufferDeltas(uiState.windowsById, mutableCursors).joinToString("\n")
                val deltaRuns = extractBufferDeltaRuns(uiState.windowsById, pending.baselineCursors)
                val statusLines = collectStatusLines(uiState.rootWindow)
                val advanceAutoWalk: (Int) -> Unit = { newRoomIdx ->
                    if (autoWalkQueue.isNotEmpty()) {
                        val nextStep = autoWalkQueue.first()
                        val nextCmd = nextStep.command
                        if (nextStep.fromRoom == newRoomIdx && nextCmd != null) {
                            autoWalkQueue = autoWalkQueue.drop(1)
                            submitLine(nextCmd, 0)
                        } else {
                            autoWalkQueue = emptyList()
                        }
                    }
                }

                if (followState.autoMapEnabled) {
                    duplicateMergeSuggestion = null
                    duplicateOriginRoom = null
                    var workingDoc = doc
                    var workingFollow = followState
                    var curRoom = workingFollow.currentRoomIndex
                    if (curRoom == null && workingDoc.rooms.isEmpty()) {
                        val isMoveCmd = GueRoomCorner.fromCommand(pending.command) != null
                        val seedTitle = if (isMoveCmd) {
                            "Start"
                        } else {
                            GueMapEditor.extractRoomTitle(statusLines, deltaRuns, telemetry) ?: "Start"
                        }
                        val (seededDoc, seedIdx) = GueMapEditor.addRoom(
                            doc = workingDoc,
                            col = 1,
                            row = 1,
                            name = seedTitle
                        )
                        workingDoc = seededDoc
                        curRoom = seedIdx
                        workingFollow = withRoomArrival(
                            state = workingFollow,
                            newRoomIndex = seedIdx,
                            telemetry = telemetry
                        )
                        activeMapDoc = seededDoc
                        selectedRoomIndex = seedIdx
                        persistFollowState(workingFollow)
                        persistOrStageMapDoc(activeMapFile, seededDoc)
                    }
                    if (curRoom != null) {
                        when (
                            val outcome = GueMapEditor.autoMapStep(
                                doc = workingDoc,
                                currentRoomIndex = curRoom,
                                command = pending.command,
                                transcriptDelta = deltaText,
                                deltaRuns = deltaRuns,
                                statusLines = statusLines,
                                telemetry = telemetry,
                                roomKeyToIndex = workingFollow.roomKeyBindings,
                                previousRoomKey = pending.preTurnRoomKey
                            )
                        ) {
                            is GueMapEditor.AutoMapOutcome.Blocked -> {
                                autoWalkQueue = emptyList()
                            }
                            is GueMapEditor.AutoMapOutcome.MovedExisting -> {
                                sessionFollowUndoStack = (sessionFollowUndoStack + workingFollow).takeLast(16)
                                val nextDoc = outcome.updatedDoc ?: workingDoc
                                if (outcome.updatedDoc != null) {
                                    docUndoStack = (docUndoStack + (workingDoc to workingFollow)).takeLast(30)
                                    activeMapDoc = nextDoc
                                    persistOrStageMapDoc(activeMapFile, nextDoc)
                                }
                                lastFollowedStateVersion = uiState.stateVersion
                                persistFollowState(
                                    withRoomArrival(
                                        state = workingFollow,
                                        newRoomIndex = outcome.newRoomIndex,
                                        telemetry = telemetry,
                                        previousRoomKey = pending.preTurnRoomKey,
                                        previousRoomIndex = curRoom
                                    )
                                )
                                if (selectedRoomIndex == curRoom || selectedRoomIndex == null) {
                                    selectedRoomIndex = outcome.newRoomIndex
                                }
                                advanceAutoWalk(outcome.newRoomIndex)
                            }
                            is GueMapEditor.AutoMapOutcome.CreatedRoom -> {
                                autoWalkQueue = emptyList()
                                sessionFollowUndoStack = (sessionFollowUndoStack + workingFollow).takeLast(16)
                                docUndoStack = (docUndoStack + (workingDoc to workingFollow)).takeLast(30)
                                activeMapDoc = outcome.updatedDoc
                                selectedRoomIndex = outcome.newRoomIndex
                                duplicateOriginRoom = curRoom
                                duplicateMergeSuggestion = outcome.duplicateExistingRoomIndex?.let { dupIdx ->
                                    Triple(outcome.newRoomIndex, dupIdx, outcome.direction)
                                }
                                lastFollowedStateVersion = uiState.stateVersion
                                persistFollowState(
                                    withRoomArrival(
                                        state = workingFollow,
                                        newRoomIndex = outcome.newRoomIndex,
                                        telemetry = telemetry,
                                        previousRoomKey = pending.preTurnRoomKey,
                                        previousRoomIndex = curRoom
                                    )
                                )
                                persistOrStageMapDoc(activeMapFile, outcome.updatedDoc)
                            }
                            is GueMapEditor.AutoMapOutcome.Ignored -> {
                                if (autoWalkQueue.isNotEmpty()) {
                                    autoWalkQueue = emptyList()
                                }
                            }
                        }
                    } else {
                        autoWalkQueue = emptyList()
                    }
                } else {
                    val curRoom = followState.currentRoomIndex
                    if (curRoom != null && followState.autoFollowEnabled) {
                        when (
                            val decision = GueMapAutoFollowEngine.evaluateTurn(
                                doc = doc,
                                currentRoomIndex = curRoom,
                                command = pending.command,
                                transcriptDelta = deltaText,
                                statusLines = statusLines,
                                deltaRuns = deltaRuns,
                                telemetry = telemetry,
                                roomKeyToIndex = followState.roomKeyBindings,
                                previousRoomKey = pending.preTurnRoomKey
                            )
                        ) {
                            is GueMapAutoFollowEngine.FollowDecision.Blocked -> {
                                autoWalkQueue = emptyList()
                            }
                            is GueMapAutoFollowEngine.FollowDecision.Moved -> {
                                sessionFollowUndoStack = (sessionFollowUndoStack + followState).takeLast(16)
                                lastFollowedStateVersion = uiState.stateVersion
                                val updated = withRoomArrival(
                                    state = followState,
                                    newRoomIndex = decision.newRoomIndex,
                                    telemetry = telemetry,
                                    previousRoomKey = pending.preTurnRoomKey,
                                    previousRoomIndex = curRoom
                                )
                                persistFollowState(updated)
                                if (selectedRoomIndex == curRoom || selectedRoomIndex == null) {
                                    selectedRoomIndex = decision.newRoomIndex
                                }
                                advanceAutoWalk(decision.newRoomIndex)
                            }
                            is GueMapAutoFollowEngine.FollowDecision.Ignored -> {
                                if (autoWalkQueue.isNotEmpty()) {
                                    autoWalkQueue = emptyList()
                                }
                            }
                        }
                    } else if (curRoom == null && followState.autoFollowEnabled) {
                        autoWalkQueue = emptyList()
                        val anchored = anchorRoomInDoc(doc, statusLines, telemetry, followState.roomKeyBindings)
                        if (anchored != null && (anchored.isExact || !anchored.isConnectorStub)) {
                            lastFollowedStateVersion = uiState.stateVersion
                            selectedRoomIndex = anchored.roomIndex
                            persistFollowState(
                                withRoomArrival(
                                    state = followState,
                                    newRoomIndex = anchored.roomIndex,
                                    telemetry = telemetry,
                                    previousRoomKey = pending.preTurnRoomKey
                                )
                            )
                        }
                    } else {
                        autoWalkQueue = emptyList()
                    }
                }
            } else {
                autoWalkQueue = emptyList()
            }
        }
    }

    // Read new story output via Android TTS when enabled in preferences
    LaunchedEffect(uiState.stateVersion, uiState.activeInput, model.mEnableTextToSpeech) {
        if (!model.mEnableTextToSpeech) return@LaunchedEffect
        val inputWaiting = uiState.activeInput != GlkInputRequest.None
        if (!inputWaiting) return@LaunchedEffect

        val utterances = extractBufferDeltas(uiState.windowsById, spokenProgress)
            .map { it.replace(Regex(">\\z"), "What now?") }
            .filter { it.isNotEmpty() }
        if (utterances.isNotEmpty()) {
            onSpeakText(utterances.joinToString(separator = "\n"))
        }
    }

    val plannedRoute = remember(
        activeMapDoc,
        followState.currentRoomIndex,
        selectedRoomIndex,
        followState.showFullMap,
        followState.visitedRooms
    ) {
        val doc = activeMapDoc ?: return@remember emptyList()
        val from = followState.currentRoomIndex ?: return@remember emptyList()
        val to = selectedRoomIndex ?: return@remember emptyList()
        val allowed = if (followState.showFullMap) {
            null
        } else {
            followState.visitedRooms + setOfNotNull(followState.currentRoomIndex)
        }
        if (from == to) emptyList() else GueMapPathfinder.findShortestPath(doc, from, to, allowedRooms = allowed)
    }

    val suggestedRoomIndex = remember(
        activeMapDoc,
        uiState.rootWindow,
        uiState.mapperTelemetry,
        followState.currentRoomIndex,
        followState.roomKeyBindings
    ) {
        val doc = activeMapDoc ?: return@remember null
        if (followState.currentRoomIndex != null) return@remember null
        anchorRoomInDoc(
            doc = doc,
            statusLines = collectStatusLines(uiState.rootWindow),
            telemetry = uiState.mapperTelemetry,
            roomKeyBindings = followState.roomKeyBindings
        )?.roomIndex
    }

    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    val resizeDividerDesc = stringResource(R.string.player_resize_split_cd)
    val builtInGameDict by produceState(
        initialValue = GameBuiltInDictionary(),
        key1 = storyPath
    ) {
        value = if (storyPath.isNotBlank()) {
            withContext(Dispatchers.IO) {
                StoryDictionaryExtractor.extractFromFile(storyPath)
            }
        } else {
            GameBuiltInDictionary()
        }
    }
    val dynamicStoryWords by produceState(
        initialValue = emptySet<String>(),
        key1 = uiState.stateVersion,
        key2 = activeMapDoc,
        key3 = commandHistory
    ) {
        value = withContext(Dispatchers.Default) {
            StoryVocabularyExtractor.extract(
                windowsById = uiState.windowsById,
                mapDoc = activeMapDoc,
                commandHistory = commandHistory
            )
        }
    }
    val commandBigrams by produceState(
        initialValue = emptyMap<String, Map<String, Int>>(),
        key1 = commandHistory
    ) {
        value = withContext(Dispatchers.Default) {
            StoryVocabularyExtractor.extractCommandBigrams(commandHistory)
        }
    }
    val vocabContext = remember(builtInGameDict, dynamicStoryWords, commandBigrams) {
        StoryVocabularyContext(
            builtInDict = builtInGameDict,
            liveScreenWords = dynamicStoryWords,
            commandBigrams = commandBigrams
        )
    }
    val onToggleKeyboardMode: () -> Unit = {
        val nextUseBuiltin = !settingsState.useBuiltinKeyboard
        settingsRepo.updateBoolean(PreferencesActivity.KEY_PREF_BUILTIN_KEYBOARD, nextUseBuiltin)
        if (nextUseBuiltin) {
            keyboardController?.hide()
            builtinKeyboardVisible = true
        } else {
            builtinKeyboardVisible = false
            keyboardController?.show()
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val postureSpec = ResponsivePostureSpec.classify(maxWidth, maxHeight)
        val supportedSplitModes = postureSpec.supportedPlayerSplitModes
        var splitMode by rememberSaveable(postureSpec.posture) { mutableStateOf(postureSpec.defaultPlayerSplitMode) }
        var horizontalSplitFraction by remember { mutableFloatStateOf(0.56f) }
        var verticalMapFraction by remember(postureSpec.posture) {
            mutableFloatStateOf(
                if (postureSpec.posture == DevicePosture.PHONE_PORTRAIT) 0.36f else 0.42f
            )
        }

        BackHandler {
            when {
                settingsState.useBuiltinKeyboard && builtinKeyboardVisible -> {
                    builtinKeyboardVisible = false
                    focusManager.clearFocus()
                }
                showMapPane && splitMode == PlayerMapSplitMode.NONE && postureSpec.isTabletClass -> {
                    splitMode = postureSpec.defaultPlayerSplitMode
                }
                showMapPane -> showMapPane = false
                else -> showExitConfirm = true
            }
        }

        val topBarActions: @Composable () -> Unit = {
            IconButton(
                onClick = { showMapPane = !showMapPane },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Place,
                    contentDescription = stringResource(R.string.player_interactive_map),
                    tint = if (showMapPane) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
            if (!postureSpec.isCompactWidth) {
                IconButton(
                    onClick = { showChipCustomizer = true },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.player_customize_chips))
                }
            }
            Box {
                IconButton(
                    onClick = { showOverflowMenu = true },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.player_session_menu))
                }
                DropdownMenu(
                    expanded = showOverflowMenu,
                    onDismissRequest = { showOverflowMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.player_interactive_map)) },
                        onClick = {
                            showOverflowMenu = false
                            showMapPane = true
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.player_docs_maps_hints)) },
                        onClick = {
                            showOverflowMenu = false
                            showDocsDialog = true
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.player_customize_chips)) },
                        onClick = {
                            showOverflowMenu = false
                            showChipCustomizer = true
                        }
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(
                                    if (settingsState.useBuiltinKeyboard) {
                                        R.string.player_use_system_keyboard
                                    } else {
                                        R.string.player_use_compact_keyboard
                                    }
                                )
                            )
                        },
                        onClick = {
                            showOverflowMenu = false
                            onToggleKeyboardMode()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.player_exit_story)) },
                        onClick = {
                            showOverflowMenu = false
                            showExitConfirm = true
                        }
                    )
                }
            }
        }

        Scaffold(
            contentWindowInsets = WindowInsets(0),
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            topBar = {
                if (postureSpec.isCompactHeight) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp)
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { showExitConfirm = true },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(R.string.player_exit_story)
                                )
                            }
                            Text(
                                text = displayTitle,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            topBarActions()
                        }
                    }
                } else {
                    TopAppBar(
                        windowInsets = WindowInsets(0),
                        title = {
                            Text(
                                text = displayTitle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                        navigationIcon = {
                            IconButton(
                                onClick = { showExitConfirm = true },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(R.string.player_exit_story)
                                )
                            }
                        },
                        actions = { topBarActions() }
                    )
                }
            }
        ) { innerPadding ->
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                val contentWidthPx = with(density) { maxWidth.toPx().coerceAtLeast(1f) }
                val contentHeightPx = with(density) { maxHeight.toPx().coerceAtLeast(1f) }
                val anySoftKeyboardOpen = imeVisible || (settingsState.useBuiltinKeyboard && builtinKeyboardVisible)
                val phonePeekPausedByIme = postureSpec.posture == DevicePosture.PHONE_PORTRAIT &&
                    splitMode == PlayerMapSplitMode.TOP_BOTTOM &&
                    anySoftKeyboardOpen
                val activeSplitMode = if (showMapPane && splitMode != PlayerMapSplitMode.NONE) {
                    if (phonePeekPausedByIme) PlayerMapSplitMode.NONE else splitMode
                } else {
                    PlayerMapSplitMode.NONE
                }

                val mapPanelContent: @Composable (Modifier) -> Unit = { panelMod ->
                    InGameGueMapPanel(
                        availableMaps = availableMaps,
                        activeMapFile = activeMapFile,
                        activeDoc = activeMapDoc,
                        loadError = mapLoadError,
                        selectedRoomIndex = selectedRoomIndex,
                        currentRoomIndex = followState.currentRoomIndex,
                        visitedRooms = followState.visitedRooms,
                        plannedRoute = plannedRoute,
                        suggestedRoomIndex = suggestedRoomIndex,
                        crossMapSuggestion = crossMapSuggestion,
                        onAcceptCrossMapSuggestion = {
                            val match = crossMapSuggestion ?: return@InGameGueMapPanel
                            userSelectedMapManually = false
                            crossMapSuggestion = null
                            docUndoStack = emptyList()
                            sessionFollowUndoStack = emptyList()
                            duplicateMergeSuggestion = null
                            duplicateOriginRoom = null
                            activeMapFile = match.file
                            activeMapDoc = match.document
                            loadedDiskDoc = match.document
                            mapLoadError = null
                            selectedRoomIndex = match.matchedRoomIndex
                            autoWalkQueue = emptyList()
                            pendingTurnCommand = null
                            val resetForNewMap = followState.copy(
                                activeMapPath = match.file.absolutePath,
                                roomKeyBindings = emptyMap()
                            ).clearSessionProgress()
                            persistFollowState(
                                withRoomArrival(
                                    state = resetForNewMap,
                                    newRoomIndex = match.matchedRoomIndex,
                                    telemetry = uiState.mapperTelemetry
                                )
                            )
                        },
                        duplicateMergeSuggestion = duplicateMergeSuggestion,
                        onAcceptDuplicateMerge = {
                            val doc = activeMapDoc ?: return@InGameGueMapPanel
                            val suggestion = duplicateMergeSuggestion ?: return@InGameGueMapPanel
                            val originIdx = duplicateOriginRoom ?: return@InGameGueMapPanel
                            val (createdIdx, existingIdx, dirFromPrev) = suggestion
                            docUndoStack = (docUndoStack + (doc to followState)).takeLast(30)
                            val relinked = GueMapEditor.relinkCreatedRoomToExisting(
                                doc = doc,
                                fromRoomIndex = originIdx,
                                createdRoomIndex = createdIdx,
                                existingTargetRoomIndex = existingIdx,
                                direction = dirFromPrev,
                                visitedRooms = followState.visitedRooms
                            )
                            activeMapDoc = relinked.document
                            selectedRoomIndex = relinked.currentRoomIndex
                            duplicateMergeSuggestion = null
                            duplicateOriginRoom = null
                            persistFollowState(
                                followState.copy(
                                    currentRoomIndex = relinked.currentRoomIndex,
                                    visitedRooms = relinked.visitedRooms
                                )
                            )
                            persistOrStageMapDoc(activeMapFile, relinked.document)
                        },
                        autoFollowEnabled = followState.autoFollowEnabled,
                        showFullMap = followState.showFullMap,
                        autoWalkActive = autoWalkQueue.isNotEmpty(),
                        editMode = editMode && activeMapDoc != null,
                        isProtectedOriginal = isProtectedOriginal,
                        hasUnsavedChanges = hasUnsavedOriginalEdits,
                        autoMapEnabled = followState.autoMapEnabled,
                        canUndoEdit = docUndoStack.isNotEmpty(),
                        onSelectMapFile = { mapDoc ->
                            if (hasUnsavedOriginalEdits && mapDoc.filePath != activeMapFile?.absolutePath) {
                                pendingMapSwitchAfterSavePrompt = mapDoc
                            } else {
                                userSelectedMapManually = true
                                loadSelectedMapFile(File(mapDoc.filePath), null)
                            }
                        },
                        onImportGmpClicked = {
                            importGmpLauncher.launch(arrayOf("*/*"))
                        },
                        onCreateNewMapClicked = {
                            showNewMapDialog = true
                        },
                        onExportGmpClicked = if (activeMapDoc != null) launchExportGmp else null,
                        onToggleAutoFollow = {
                            persistFollowState(followState.copy(autoFollowEnabled = !followState.autoFollowEnabled))
                        },
                        onToggleShowFullMap = {
                            persistFollowState(followState.copy(showFullMap = !followState.showFullMap))
                        },
                        onToggleEditMode = if (activeMapDoc != null) {
                            { editMode = !editMode }
                        } else {
                            null
                        },
                        onToggleAutoMap = {
                            val nextEnabled = !followState.autoMapEnabled
                            val curDoc = activeMapDoc
                            if (nextEnabled && curDoc != null && curDoc.rooms.isEmpty() && followState.currentRoomIndex == null) {
                                val detectedTitle = GueMapEditor.extractRoomTitle(
                                    statusLines = collectStatusLines(uiState.rootWindow),
                                    deltaRuns = collectRecentBufferRuns(uiState.windowsById),
                                    telemetry = uiState.mapperTelemetry
                                ) ?: "Start"
                                val (seededDoc, seedIdx) = GueMapEditor.addRoom(
                                    doc = curDoc,
                                    col = 1,
                                    row = 1,
                                    name = detectedTitle
                                )
                                docUndoStack = (docUndoStack + (curDoc to followState)).takeLast(30)
                                activeMapDoc = seededDoc
                                selectedRoomIndex = seedIdx
                                persistFollowState(
                                    withRoomArrival(
                                        state = followState.copy(
                                            autoMapEnabled = true,
                                            autoFollowEnabled = true
                                        ),
                                        newRoomIndex = seedIdx,
                                        telemetry = uiState.mapperTelemetry
                                    )
                                )
                                persistOrStageMapDoc(activeMapFile, seededDoc)
                            } else {
                                persistFollowState(
                                    followState.copy(
                                        autoMapEnabled = nextEnabled,
                                        autoFollowEnabled = if (nextEnabled) true else followState.autoFollowEnabled
                                    )
                                )
                            }
                        },
                        onUndoEdit = undoLastMapEdit,
                        onSaveAsClicked = if (activeMapDoc != null) {
                            { showSaveAsDialog = true }
                        } else {
                            null
                        },
                        onDiscardUnsavedClicked = if (hasUnsavedOriginalEdits) discardUnsavedMapEdits else null,
                        onMutateDocument = if (activeMapDoc != null) applyMapMutation else null,
                        defaultNewRoomTitle = remember(uiState.stateVersion, uiState.mapperTelemetry) {
                            GueMapEditor.extractRoomTitle(
                                statusLines = collectStatusLines(uiState.rootWindow),
                                deltaRuns = collectRecentBufferRuns(uiState.windowsById),
                                telemetry = uiState.mapperTelemetry
                            )
                        },
                        onSelectRoom = { selectedRoomIndex = it },
                        onSetCurrentRoom = { idx ->
                            autoWalkQueue = emptyList()
                            manualAnchorStateVersion = uiState.stateVersion
                            persistFollowState(
                                withRoomArrival(
                                    state = followState,
                                    newRoomIndex = idx,
                                    telemetry = uiState.mapperTelemetry
                                )
                            )
                        },
                        onStepCommand = { cmd ->
                            autoWalkQueue = emptyList()
                            submitLine(cmd, 0)
                        },
                        onAutoWalkRoute = { route ->
                            val firstCmd = route.firstOrNull()?.command
                            if (firstCmd != null && uiState.activeInput is GlkInputRequest.Line) {
                                autoWalkQueue = route.drop(1)
                                submitLine(firstCmd, 0)
                            }
                        },
                        onCancelAutoWalk = {
                            autoWalkQueue = emptyList()
                        },
                        currentSplitMode = splitMode,
                        supportedSplitModes = supportedSplitModes,
                        onSelectSplitMode = { mode -> splitMode = mode },
                        onClose = {
                            showMapPane = false
                        },
                        modifier = panelMod
                    )
                }

            val storyPane: @Composable (Modifier) -> Unit = { storyMod ->
                Column(modifier = storyMod) {
                    if (showMapPane && phonePeekPausedByIme) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    builtinKeyboardVisible = false
                                    focusManager.clearFocus()
                                    keyboardController?.hide()
                                }
                        ) {
                            Text(
                                text = "Map peek paused while keyboard is open — tap to restore map",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                    GlkScreenContent(
                        rootWindow = uiState.rootWindow,
                        screenBackgroundColor = uiState.screenBackgroundColor,
                        model = model,
                        tapWordToInsert = settingsState.tapWordToInsert,
                        textBufferFontSp = settingsState.textBufFontSizeSp,
                        textGridFontSp = settingsState.textGridFontSizeSp,
                        leadingMultiplier = settingsState.textBufLeadingMult,
                        hyperlinkColorArgb = model.mHyperlinkColor,
                        onViewportSizeChanged = { w, h ->
                            sessionRepository.updateViewportSize(w, h)
                            onViewportSizeChanged(w, h)
                        },
                        onHyperlinkClick = { winId, linkVal ->
                            sessionRepository.submitHyperlink(winId, linkVal)
                        },
                        onTadsLinkClick = { winId, tadsCmd ->
                            val currentText = commandDraftState.value.text
                            if (tadsCmd.noEnter) {
                                val nextText = if (tadsCmd.append) {
                                    CommandTranscriptInputHelper.appendWordToDraft(currentText, tadsCmd.command)
                                } else {
                                    tadsCmd.command
                                }
                                commandDraftState.value = TextFieldValue(nextText, selection = TextRange(nextText.length))
                            } else {
                                val fullCmd = if (tadsCmd.append) currentText + tadsCmd.command else tadsCmd.command
                                submitLineWithWin(fullCmd, 0, winId)
                            }
                        },
                        onMouseClick = { winId, x, y ->
                            sessionRepository.submitMouseClick(winId, x, y)
                        },
                        onWordTapped = { word ->
                            val updated = CommandTranscriptInputHelper.appendWordToDraft(commandDraftState.value.text, word)
                            commandDraftState.value = TextFieldValue(
                                text = updated,
                                selection = TextRange(updated.length)
                            )
                        },
                        onSurfaceTap = {
                            val active = uiState.activeInput
                            if (active is GlkInputRequest.Char) {
                                onStopTts()
                                sessionRepository.submitCharInput(' '.code, active.windowId)
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    )

                    GlkInputDock(
                        sessionStatus = uiState.status,
                        activeInput = uiState.activeInput,
                        commandDraftState = commandDraftState,
                        onCommandDraftChange = {
                            historyCursor = -1
                            commandDraftState.value = it
                        },
                        quickChips = settingsState.quickChips,
                        commandHistory = commandHistory,
                        showHistoryControls = settingsState.showCommandHistory,
                        useBuiltinKeyboard = settingsState.useBuiltinKeyboard,
                        glideTypingEnabled = settingsState.glideTypingEnabled,
                        vocabContext = vocabContext,
                        builtinKeyboardVisible = builtinKeyboardVisible,
                        onBuiltinKeyboardVisibilityChange = { builtinKeyboardVisible = it },
                        onToggleKeyboardMode = onToggleKeyboardMode,
                        onSubmitLine = submitLine,
                        onSubmitCharCode = { glkKey ->
                            onStopTts()
                            sessionRepository.submitCharInput(glkKey)
                        },
                        onCycleHistoryPrevious = {
                            if (commandHistory.isNotEmpty()) {
                                if (historyCursor == -1) {
                                    draftBeforeHistory = commandDraftState.value.text
                                }
                                val nextIdx = (historyCursor + 1).coerceAtMost(commandHistory.lastIndex)
                                historyCursor = nextIdx
                                val text = commandHistory[nextIdx]
                                commandDraftState.value = TextFieldValue(text, selection = TextRange(text.length))
                            }
                        },
                        onCycleHistoryNext = {
                            if (historyCursor > 0) {
                                historyCursor--
                                val text = commandHistory[historyCursor]
                                commandDraftState.value = TextFieldValue(text, selection = TextRange(text.length))
                            } else if (historyCursor == 0) {
                                historyCursor = -1
                                commandDraftState.value = TextFieldValue(
                                    draftBeforeHistory,
                                    selection = TextRange(draftBeforeHistory.length)
                                )
                            }
                        },
                        onCustomizeChipsClick = { showChipCustomizer = true },
                        onReturnToLibrary = confirmExitAndResetMap,
                        isCompactWidth = postureSpec.isCompactWidth,
                        isCompactHeight = postureSpec.isCompactHeight
                    )
                }
            }

            when (activeSplitMode) {
                PlayerMapSplitMode.LEFT_RIGHT -> {
                    Row(modifier = Modifier.fillMaxSize()) {
                        storyPane(Modifier.weight(horizontalSplitFraction).fillMaxHeight())
                        Box(
                            modifier = Modifier
                                .width(12.dp)
                                .fillMaxHeight()
                                .draggable(
                                    orientation = Orientation.Horizontal,
                                    state = rememberDraggableState { deltaPx ->
                                        horizontalSplitFraction =
                                            (horizontalSplitFraction + deltaPx / contentWidthPx).coerceIn(0.38f, 0.70f)
                                    }
                                )
                                .semantics { contentDescription = resizeDividerDesc },
                            contentAlignment = Alignment.Center
                        ) {
                            VerticalDivider()
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = MaterialTheme.colorScheme.outlineVariant,
                                modifier = Modifier
                                    .width(4.dp)
                                    .height(36.dp)
                            ) {}
                        }
                        mapPanelContent(
                            Modifier
                                .weight(1f - horizontalSplitFraction)
                                .fillMaxHeight()
                                .clipToBounds()
                        )
                    }
                }
                PlayerMapSplitMode.TOP_BOTTOM -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        mapPanelContent(
                            Modifier
                                .weight(verticalMapFraction)
                                .fillMaxWidth()
                                .clipToBounds()
                        )
                        Box(
                            modifier = Modifier
                                .height(14.dp)
                                .fillMaxWidth()
                                .draggable(
                                    orientation = Orientation.Vertical,
                                    state = rememberDraggableState { deltaPx ->
                                        verticalMapFraction =
                                            (verticalMapFraction + deltaPx / contentHeightPx).coerceIn(0.26f, 0.60f)
                                    }
                                )
                                .semantics { contentDescription = resizeDividerDesc },
                            contentAlignment = Alignment.Center
                        ) {
                            HorizontalDivider()
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = MaterialTheme.colorScheme.outlineVariant,
                                modifier = Modifier
                                    .width(36.dp)
                                    .height(4.dp)
                            ) {}
                        }
                        storyPane(Modifier.weight(1f - verticalMapFraction).fillMaxWidth())
                    }
                }
                PlayerMapSplitMode.NONE -> {
                    storyPane(Modifier.fillMaxSize())
                }
            }

            if (showMapPane && splitMode == PlayerMapSplitMode.NONE) {
                Dialog(
                    onDismissRequest = { showMapPane = false },
                    properties = DialogProperties(usePlatformDefaultWidth = false)
                ) {
                    Surface(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(if (postureSpec.isCompactHeight) 6.dp else 12.dp)
                            .clip(RoundedCornerShape(16.dp)),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        mapPanelContent(
                            Modifier
                                .fillMaxSize()
                                .clipToBounds()
                        )
                    }
                }
            }
        }
    }
    }

    uiState.filePrompt?.let { prompt ->
        GlkFilePromptDialog(
            prompt = prompt,
            onSelectPath = { path -> sessionRepository.resolveFilePrompt(path) },
            onCancel = { sessionRepository.cancelFilePrompt() },
            onRefreshFiles = { sessionRepository.refreshActiveFilePromptFiles() },
            onImportFromUri = { uri -> sessionRepository.importSaveUriForPrompt(context, uri) },
            onExportToUri = { src, destUri -> sessionRepository.exportStagedSaveToUri(context, src, destUri) }
        )
    }

    if (showChipCustomizer) {
        QuickChipEditorDialog(
            currentChips = settingsState.quickChips,
            onSave = { updated -> settingsRepo.setQuickChips(updated) },
            onDismiss = { showChipCustomizer = false }
        )
    }

    if (showNewMapDialog) {
        val detectedStart = GueMapEditor.extractRoomTitle(
            statusLines = collectStatusLines(uiState.rootWindow),
            deltaRuns = collectRecentBufferRuns(uiState.windowsById),
            telemetry = uiState.mapperTelemetry
        )
        GueMapNewMapDialog(
            defaultMapTitle = displayTitle,
            detectedStartRoom = detectedStart,
            onConfirm = { mapTitle, seedRoomTitle ->
                showNewMapDialog = false
                scope.launch {
                    val baseDoc = GueMapEditor.createEmpty(mapTitle)
                    val (initialDoc, seedIdx) = if (!seedRoomTitle.isNullOrBlank()) {
                        GueMapEditor.addRoom(baseDoc, col = 1, row = 1, name = seedRoomTitle.trim())
                    } else {
                        baseDoc to null
                    }
                    val created = withContext(Dispatchers.IO) {
                        runCatching {
                            GueMapSessionStore.createNewMapFile(
                                context = context,
                                ifid = effectiveIfid,
                                title = mapTitle,
                                initialDoc = initialDoc
                            )
                        }
                    }
                    created.onSuccess { (file, normalizedDoc) ->
                        userSelectedMapManually = true
                        editMode = true
                        docUndoStack = emptyList()
                        duplicateMergeSuggestion = null
                        duplicateOriginRoom = null
                        crossMapSuggestion = null
                        activeMapFile = file
                        activeMapDoc = normalizedDoc
                        loadedDiskDoc = normalizedDoc
                        mapLoadError = null
                        selectedRoomIndex = seedIdx
                        autoWalkQueue = emptyList()
                        pendingTurnCommand = null
                        sessionFollowUndoStack = emptyList()
                        val baseNewMap = followState.copy(
                            activeMapPath = file.absolutePath,
                            roomKeyBindings = emptyMap(),
                            autoFollowEnabled = true,
                            autoMapEnabled = true
                        ).clearSessionProgress()
                        persistFollowState(
                            if (seedIdx != null) {
                                withRoomArrival(
                                    state = baseNewMap,
                                    newRoomIndex = seedIdx,
                                    telemetry = uiState.mapperTelemetry
                                )
                            } else {
                                baseNewMap
                            }
                        )
                        mapReloadSeq++
                    }.onFailure { err ->
                        mapLoadError = err.message ?: "Could not create map"
                    }
                }
            },
            onDismiss = { showNewMapDialog = false }
        )
    }

    if (showSaveAsDialog) {
        val docToCopy = activeMapDoc
        if (docToCopy == null) {
            showSaveAsDialog = false
        } else {
            val baseName = docToCopy.name.trim().ifBlank { displayTitle }
            val defaultTitle = if (isProtectedOriginal && !baseName.endsWith("(Custom)", ignoreCase = true)) {
                "$baseName (Custom)"
            } else {
                baseName
            }
            val defaultFileName = GueMapSessionStore.suggestSaveAsFileName(activeMapFile, docToCopy, displayTitle)
            GueMapSaveAsDialog(
                initialTitle = defaultTitle,
                initialFileName = defaultFileName,
                onConfirmSaveCopy = { newTitle, newFileName ->
                    showSaveAsDialog = false
                    val pendingSwitch = pendingMapSwitchAfterSavePrompt
                    pendingMapSwitchAfterSavePrompt = null
                    scope.launch {
                        val saved = withContext(Dispatchers.IO) {
                            runCatching {
                                GueMapSessionStore.saveMapAsNewFile(
                                    context = context,
                                    ifid = effectiveIfid,
                                    mapTitle = newTitle,
                                    fileName = newFileName,
                                    doc = docToCopy
                                )
                            }
                        }
                        saved.onSuccess { (savedFile, savedDoc) ->
                            mapReloadSeq++
                            if (pendingSwitch != null) {
                                userSelectedMapManually = true
                                loadSelectedMapFile(File(pendingSwitch.filePath), null)
                            } else {
                                userSelectedMapManually = true
                                docUndoStack = emptyList()
                                duplicateMergeSuggestion = null
                                duplicateOriginRoom = null
                                activeMapFile = savedFile
                                activeMapDoc = savedDoc
                                loadedDiskDoc = savedDoc
                                mapLoadError = null
                                val curIdx = followState.currentRoomIndex?.takeIf { it in savedDoc.rooms.indices }
                                val visited = followState.visitedRooms.filter { it in savedDoc.rooms.indices }.toSet() +
                                    setOfNotNull(curIdx)
                                val bindings = followState.roomKeyBindings.filterValues { it in savedDoc.rooms.indices }
                                selectedRoomIndex = selectedRoomIndex?.takeIf { it in savedDoc.rooms.indices } ?: curIdx
                                persistFollowState(
                                    followState.copy(
                                        activeMapPath = savedFile.absolutePath,
                                        currentRoomIndex = curIdx,
                                        visitedRooms = visited,
                                        roomKeyBindings = bindings
                                    )
                                )
                            }
                        }.onFailure { err ->
                            mapLoadError = err.message ?: "Could not save map copy"
                        }
                    }
                },
                onExportExternal = launchExportGmp,
                onDismiss = { showSaveAsDialog = false }
            )
        }
    }

    val switchTarget = pendingMapSwitchAfterSavePrompt
    if (switchTarget != null && !showSaveAsDialog) {
        AlertDialog(
            onDismissRequest = { pendingMapSwitchAfterSavePrompt = null },
            title = { Text("Save changes to map?") },
            text = {
                Text("You edited a downloaded map. Save a copy before switching to \"${switchTarget.displayName}\", or discard your unsaved edits?")
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { pendingMapSwitchAfterSavePrompt = null }) {
                        Text("Cancel")
                    }
                    TextButton(
                        onClick = {
                            discardUnsavedMapEdits()
                            pendingMapSwitchAfterSavePrompt = null
                            userSelectedMapManually = true
                            loadSelectedMapFile(File(switchTarget.filePath), null)
                        }
                    ) {
                        Text("Discard")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSaveAsDialog = true }) {
                    Text("Save As…")
                }
            }
        )
    }

    if (showDocsDialog) {
        InGameDocsDialog(
            ifid = uiState.ifid.ifBlank { model.mIFID ?: "" },
            storyFilePath = storyPath,
            gameTitle = displayTitle,
            onDismiss = {
                showDocsDialog = false
                mapReloadSeq++
            }
        )
    }

    if (showExitConfirm && !showSaveAsDialog) {
        AlertDialog(
            onDismissRequest = { showExitConfirm = false },
            title = {
                Text(if (hasUnsavedOriginalEdits) "Save map edits before exiting?" else "Exit story?")
            },
            text = {
                Text(
                    if (hasUnsavedOriginalEdits) {
                        "You edited a read-only map and haven't saved a copy yet. Save As before exiting, or discard those map edits?"
                    } else {
                        "Force quitting ends the interpreter session cleanly. To save progress first, run 'save' or 'quit' in-game."
                    }
                )
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { showExitConfirm = false }) { Text("Keep playing") }
                    if (hasUnsavedOriginalEdits) {
                        TextButton(
                            onClick = {
                                showExitConfirm = false
                                discardUnsavedMapEdits()
                                confirmExitAndResetMap()
                            }
                        ) { Text("Discard & Exit") }
                    }
                }
            },
            confirmButton = {
                if (hasUnsavedOriginalEdits) {
                    TextButton(
                        onClick = {
                            showExitConfirm = false
                            pendingMapSwitchAfterSavePrompt = null
                            showSaveAsDialog = true
                        }
                    ) { Text("Save As…") }
                } else {
                    TextButton(
                        onClick = {
                            showExitConfirm = false
                            confirmExitAndResetMap()
                        }
                    ) { Text("Exit") }
                }
            }
        )
    }
}

/**
 * Clean Compose Material 3 WebView host for HTML-format interactive fiction games (`Twine`, `ChoiceScript`).
 */
@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HtmlStoryScreen(
    gamePath: String,
    enableJs: Boolean,
    enableDomStorage: Boolean,
    enableZoom: Boolean,
    displayZoom: Boolean,
    loadOverview: Boolean,
    useWideViewport: Boolean,
    onExit: () -> Unit
) {
    var showExitConfirm by remember { mutableStateOf(false) }

    BackHandler {
        showExitConfirm = true
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        topBar = {
            TopAppBar(
                title = { Text(File(gamePath).nameWithoutExtension, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = { showExitConfirm = true }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Exit")
                    }
                }
            )
        }
    ) { innerPadding ->
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = enableJs
                    settings.domStorageEnabled = enableDomStorage
                    settings.builtInZoomControls = enableZoom
                    settings.displayZoomControls = displayZoom
                    settings.loadWithOverviewMode = loadOverview
                    settings.useWideViewPort = useWideViewport
                    webViewClient = WebViewClient()
                    loadUrl("file:///$gamePath")
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        )
    }

    if (showExitConfirm) {
        AlertDialog(
            onDismissRequest = { showExitConfirm = false },
            title = { Text("Exit story?") },
            text = { Text("Close this HTML story and return to the library?") },
            dismissButton = {
                TextButton(onClick = { showExitConfirm = false }) { Text("Cancel") }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showExitConfirm = false
                        onExit()
                    }
                ) { Text("Exit") }
            }
        )
    }
}
