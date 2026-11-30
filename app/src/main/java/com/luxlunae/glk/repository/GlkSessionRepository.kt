package com.luxlunae.glk.repository

import android.content.Context
import android.graphics.Point
import android.net.Uri
import com.luxlunae.fabularium.storage.FabulariumStorageManager
import com.luxlunae.glk.GLKConstants
import com.luxlunae.glk.GLKLogger
import com.luxlunae.glk.GLKUtils
import com.luxlunae.glk.controller.GLKController
import com.luxlunae.glk.controller.GLKEvent
import com.luxlunae.glk.model.GLKModel
import com.luxlunae.glk.model.stream.window.GLKGraphicsM
import com.luxlunae.glk.model.stream.window.GLKTextBufferM
import com.luxlunae.glk.model.stream.window.GLKTextGridM
import com.luxlunae.glk.model.stream.window.GLKTextWindowM
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import java.io.File
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicLong

/**
 * Clean Kotlin repository/controller layer over the existing JNI Glk bridge ([GLKController]
 * and [GLKModel]). Emits immutable UI state snapshots via [StateFlow] while preserving strict
 * Glk 0.7.5 event, window, style, and stream semantics.
 */
class GlkSessionRepository {

    private val snapshotter = GlkStateSnapshotter()
    private val _uiState = MutableStateFlow(GlkUiState.INITIAL)
    val uiState: StateFlow<GlkUiState> = _uiState.asStateFlow()

    @Volatile
    private var modelRef: WeakReference<GLKModel>? = null

    private val promptLock = Any()
    private val promptRequestSeq = AtomicLong(0L)
    private val saveFileEventSeq = AtomicLong(0L)
    private var pendingFilePromptDeferred: CompletableDeferred<String?>? = null

    fun bindModel(model: GLKModel) {
        modelRef = WeakReference(model)
        _uiState.update { current ->
            current.copy(
                status = GlkSessionStatus.Initializing,
                gameName = model.mGameName ?: "",
                gamePath = model.mGamePath ?: "",
                gameFormat = model.mGameFormat ?: "",
                ifid = model.mIFID ?: "",
                screenBackgroundColor = model.mBackgroundColor,
                focusedWindowId = model.mWinFocusID
            )
        }
    }

    fun onSessionStarted(model: GLKModel) {
        modelRef = WeakReference(model)
        _uiState.update { current ->
            if (current.status is GlkSessionStatus.Initializing) {
                current.copy(status = GlkSessionStatus.Running)
            } else {
                current
            }
        }
    }

    /**
     * Captures the latest immutable Glk state snapshot from [model].
     *
     * When [clearModelPending] is `false` (legacy `GLKScreen` Views are attached), pending
     * view buffers and modifier flags remain intact for `GLKScreen.postUpdate`. When `true`
     * (headless or Jetpack Compose UI), this method finalizes active text styles and clears
     * consumed model pending state directly.
     */
    fun onModelUpdated(model: GLKModel, clearModelPending: Boolean) {
        modelRef = WeakReference(model)
        _uiState.update { prev ->
            snapshotter.captureSnapshot(model, prev, clearModelPending)
        }
    }

    /**
     * Records a completed user line into the immutable transcript snapshot when line input is
     * completed by legacy UI views or via [submitLineInput].
     */
    fun recordCompletedLineInput(windowId: Int, inputText: String) {
        val model = modelRef?.get() ?: return
        val win = model.mStreamMgr.getTextWindow(windowId) ?: return
        val shouldShow = (win as? GLKTextBufferM)?.showCompletedInput() ?: true
        if (shouldShow) {
            snapshotter.appendCompletedLineInput(
                windowId = windowId,
                text = inputText,
                inputStyle = win.mWindowStyles[GLKConstants.style_Input]
            )
            val hasScreen = model.hasAttachedScreen()
            if (!hasScreen) {
                onModelUpdated(model, clearModelPending = false)
            }
        }
    }

    fun setFilePromptActive(active: Boolean) {
        _uiState.update { prev ->
            val nextStatus = when {
                active -> GlkSessionStatus.PromptingFile
                prev.status is GlkSessionStatus.PromptingFile -> {
                    if (prev.activeInput != GlkInputRequest.None) {
                        GlkSessionStatus.WaitingForInput
                    } else {
                        GlkSessionStatus.Running
                    }
                }
                else -> prev.status
            }
            prev.copy(status = nextStatus)
        }
    }

    /**
     * Suspends the calling Glk worker thread inside `glk_fileref_create_by_prompt` until the
     * UI resolves or cancels [GlkUiState.filePrompt] via [resolveFilePrompt] / [cancelFilePrompt].
     */
    @Throws(InterruptedException::class)
    fun awaitFilePromptBlocking(model: GLKModel, fmode: Int, fileType: Int): String {
        val dataDir = model.mGameDataPath ?: return ""
        val dirFile = File(dataDir)
        if (!dirFile.exists()) {
            dirFile.mkdirs()
        }
        val ext = FabulariumStorageManager.fileTypeToExtension(fileType)
        if (ext.isEmpty()) {
            return ""
        }

        val deferred = CompletableDeferred<String?>()
        val reqId = promptRequestSeq.incrementAndGet()
        synchronized(promptLock) {
            pendingFilePromptDeferred?.cancel()
            pendingFilePromptDeferred = deferred
        }

        val request = GlkFilePromptRequest(
            requestId = reqId,
            fileType = fileType,
            fileMode = fmode,
            gameDataDirPath = FabulariumStorageManager.ensureTrailingSlash(dirFile.absolutePath),
            extension = ext,
            suggestedNewFileName = FabulariumStorageManager.findNextFreeSaveSlot(dirFile, ext),
            existingFiles = FabulariumStorageManager.listStagedFiles(dirFile, fileType)
        )

        _uiState.update { prev ->
            prev.copy(
                status = GlkSessionStatus.PromptingFile,
                filePrompt = request
            )
        }

        var resolvedPath = ""
        return try {
            resolvedPath = runBlocking { deferred.await() } ?: ""
            resolvedPath
        } catch (e: InterruptedException) {
            deferred.cancel()
            throw e
        } finally {
            synchronized(promptLock) {
                if (pendingFilePromptDeferred === deferred) {
                    pendingFilePromptDeferred = null
                }
            }
            val savedEvent = if (fileType == GLKConstants.fileusage_SavedGame && resolvedPath.isNotBlank()) {
                GlkSavedGamePromptResult(
                    sequenceId = saveFileEventSeq.incrementAndGet(),
                    isRestore = (fmode == GLKConstants.filemode_Read),
                    filePath = resolvedPath
                )
            } else {
                null
            }
            _uiState.update { prev ->
                prev.copy(
                    filePrompt = null,
                    lastSaveFileEvent = savedEvent ?: prev.lastSaveFileEvent,
                    status = if (prev.activeInput != GlkInputRequest.None) {
                        GlkSessionStatus.WaitingForInput
                    } else {
                        GlkSessionStatus.Running
                    }
                )
            }
        }
    }

    fun resolveFilePrompt(selectedFilePath: String?) {
        val deferred = synchronized(promptLock) {
            pendingFilePromptDeferred.also { pendingFilePromptDeferred = null }
        }
        deferred?.complete(selectedFilePath?.takeIf { it.isNotBlank() })
    }

    fun cancelFilePrompt() {
        resolveFilePrompt(null)
    }

    fun refreshActiveFilePromptFiles() {
        _uiState.update { prev ->
            val prompt = prev.filePrompt ?: return@update prev
            val updatedFiles = FabulariumStorageManager.listStagedFiles(prompt.gameDataDirPath, prompt.fileType)
            prev.copy(
                filePrompt = prompt.copy(
                    existingFiles = updatedFiles,
                    suggestedNewFileName = FabulariumStorageManager.findNextFreeSaveSlot(
                        File(prompt.gameDataDirPath),
                        prompt.extension
                    )
                )
            )
        }
    }

    suspend fun importSaveUriForPrompt(context: Context, uri: Uri, customName: String? = null): File? {
        val prompt = _uiState.value.filePrompt ?: return null
        val staged = FabulariumStorageManager.stageSaveFromUri(
            context = context,
            targetDir = File(prompt.gameDataDirPath),
            fileType = prompt.fileType,
            uri = uri,
            customBaseName = customName
        )
        refreshActiveFilePromptFiles()
        return staged
    }

    suspend fun exportStagedSaveToUri(context: Context, sourceFile: File, destinationUri: Uri) {
        FabulariumStorageManager.exportFileToUri(context, sourceFile, destinationUri)
    }

    fun onSessionExited(exitCode: Int) {
        cancelFilePrompt()
        _uiState.update { prev ->
            prev.copy(
                status = GlkSessionStatus.Exited(exitCode),
                activeInput = GlkInputRequest.None,
                filePrompt = null
            )
        }
    }

    fun onSessionError(message: String) {
        cancelFilePrompt()
        _uiState.update { prev ->
            prev.copy(
                status = GlkSessionStatus.Error(message),
                activeInput = GlkInputRequest.None,
                filePrompt = null
            )
        }
    }

    fun onSessionShutdown() {
        cancelFilePrompt()
        snapshotter.clear()
    }

    /**
     * Submits a complete line command for [GlkInputRequest.Line], writing Latin-1/Unicode
     * bytes into the Glk input buffer, echoing to any attached echo stream, and posting an
     * `evtype_LineInput` event to [GLKController].
     */
    fun submitLineInput(
        text: String,
        terminatorKeyCode: Int = 0,
        windowId: Int? = null
    ): Boolean {
        val model = modelRef?.get() ?: return false
        val targetWin = resolveTargetLineWindow(model, windowId) ?: return false

        val winId = targetWin.streamId
        val inputBuf = targetWin.mInputBB
        val len = if (inputBuf != null) {
            model.mCharsetMgr?.putGLKString(text, inputBuf, targetWin.mIs32Bit, false) ?: 0
        } else {
            text.length
        }

        targetWin.mInput.setLength(0)
        targetWin.echoString(text)
        val shouldShow = (targetWin as? GLKTextBufferM)?.showCompletedInput() ?: true
        if (shouldShow) {
            targetWin.echoString("\n")
            snapshotter.appendCompletedLineInput(
                windowId = winId,
                text = text,
                inputStyle = targetWin.mWindowStyles[GLKConstants.style_Input]
            )
        }

        val event = GLKEvent()
        val glkTerminator = if (terminatorKeyCode == GLKConstants.keycode_Return) 0 else terminatorKeyCode
        event.lineEvent(winId, len, glkTerminator)
        GLKController.postEvent(event)
        return true
    }

    /**
     * Submits a raw Glk character/special keycode for [GlkInputRequest.Char].
     */
    fun submitCharInput(glkKeyCode: Int, windowId: Int? = null): Boolean {
        val model = modelRef?.get() ?: return false
        val targetId = windowId ?: (uiState.value.activeInput as? GlkInputRequest.Char)?.windowId
            ?: model.mWinFocusID
        val targetWin = model.mStreamMgr.getNonPairWindow(targetId) ?: return false
        if (!targetWin.charRequested()) {
            GLKLogger.warn("GlkSessionRepository: char input ignored; window $targetId has no pending char request")
            return false
        }

        val event = GLKEvent()
        event.charEvent(targetId, glkKeyCode)
        GLKController.postEvent(event)
        return true
    }

    /**
     * Translates a Unicode code point (e.g. `\n`, `\b`, printable text) into its Glk
     * keycode and dispatches `evtype_CharInput`.
     */
    fun submitUnicodeChar(codePoint: Int, windowId: Int? = null): Boolean {
        val glkCode = GLKUtils.translateKeyToGLKCode(codePoint)
        if (glkCode == 0) {
            return false
        }
        return submitCharInput(glkCode, windowId)
    }

    /**
     * Dispatches `evtype_MouseInput` for TextGrid cell `(x = col, y = row)` or
     * Graphics window coordinates `(x, y)` in Glk units.
     */
    fun submitMouseClick(windowId: Int, x: Int, y: Int): Boolean {
        val model = modelRef?.get() ?: return false
        val win = model.mStreamMgr.getNonPairWindow(windowId) ?: return false
        val requested = when (win) {
            is GLKTextGridM -> win.mouseRequested()
            is GLKGraphicsM -> win.mouseRequested()
            else -> false
        }
        if (!requested) {
            return false
        }
        val event = GLKEvent()
        event.mouseEvent(windowId, x, y)
        GLKController.postEvent(event)
        return true
    }

    /**
     * Dispatches `evtype_Hyperlink` when the target window has an active hyperlink request.
     */
    fun submitHyperlink(windowId: Int, linkValue: Int): Boolean {
        val model = modelRef?.get() ?: return false
        val win = model.mStreamMgr.getNonPairWindow(windowId) ?: return false
        if (!win.hyperlinkRequested() || linkValue == GLKConstants.NULL) {
            return false
        }
        val event = GLKEvent()
        event.hyperlinkEvent(windowId, linkValue)
        GLKController.postEvent(event)
        return true
    }

    fun updateViewportSize(widthPx: Int, heightPx: Int) {
        if (widthPx <= 0 || heightPx <= 0) {
            return
        }
        val model = modelRef?.get() ?: return
        model.setScreenSize(Point(widthPx, heightPx))
    }

    fun requestStop(controllerThread: Thread?) {
        cancelFilePrompt()
        controllerThread?.interrupt()
    }

    private fun resolveTargetLineWindow(model: GLKModel, requestedWinId: Int?): GLKTextWindowM? {
        val id = requestedWinId ?: (uiState.value.activeInput as? GlkInputRequest.Line)?.windowId
            ?: model.mWinFocusID
        val focused = model.mStreamMgr.getTextWindow(id)
        if (focused != null && focused.lineRequested()) {
            return focused
        }
        var iter = model.mStreamMgr.getNextWindow(null)
        while (iter != null) {
            if (iter is GLKTextWindowM && iter.lineRequested()) {
                return iter
            }
            iter = model.mStreamMgr.getNextWindow(iter)
        }
        return null
    }
}
