package com.luxlunae.glk.repository

import android.graphics.Bitmap
import com.luxlunae.glk.GLKConstants
import com.luxlunae.fabularium.storage.StagedSaveFile

enum class GlkSplitOrientation {
    HORIZONTAL,
    VERTICAL
}

enum class GlkTextAlignment {
    NORMAL,
    CENTER,
    OPPOSITE
}

sealed interface GlkSessionStatus {
    data object Initializing : GlkSessionStatus
    data object Running : GlkSessionStatus
    data object WaitingForInput : GlkSessionStatus
    data object PromptingFile : GlkSessionStatus
    data class Exited(val exitCode: Int) : GlkSessionStatus
    data class Error(val message: String) : GlkSessionStatus
}

data class GlkPadding(
    val leftPx: Int = 0,
    val topPx: Int = 0,
    val rightPx: Int = 0,
    val bottomPx: Int = 0
)

data class GlkGridPoint(
    val row: Int,
    val col: Int
)

data class TadsLinkCommand(
    val command: String,
    val append: Boolean,
    val noEnter: Boolean
)

/**
 * Immutable passive VM telemetry forwarded on turn boundaries when supported by the active terp.
 */
data class GlkMapperTelemetry(
    val capabilities: Int = 0,
    val restartEpoch: Int = 0,
    val restoreEpoch: Int = 0,
    val undoEpoch: Int = 0,
    val roomId: Int = -1,
    val roomKey: String = "",
    val roomName: String = "",
    val exitsHint: String = ""
) {
    val hasRoomId: Boolean
        get() = (capabilities and CAP_ROOM_ID) != 0 && roomKey.isNotEmpty()

    val hasRoomName: Boolean
        get() = (capabilities and CAP_ROOM_NAME) != 0 && roomName.isNotEmpty()

    val hasExits: Boolean
        get() = (capabilities and CAP_EXITS) != 0 && exitsHint.isNotEmpty()

    val hasEpochs: Boolean
        get() = (capabilities and CAP_EPOCH_COUNTS) != 0

    companion object {
        const val CAP_ROOM_ID = 1 shl 0
        const val CAP_ROOM_NAME = 1 shl 1
        const val CAP_EXITS = 1 shl 2
        const val CAP_EPOCH_COUNTS = 1 shl 3
    }
}

data class GlkSavedGamePromptResult(
    val sequenceId: Long,
    val isRestore: Boolean,
    val filePath: String
)

/**
 * Immutable styled text/media run inside a Glk TextBuffer window.
 */
data class GlkStyledRun(
    val text: String,
    val styleId: Int = GLKConstants.style_Normal,
    val textColor: Int = GLKConstants.GLK_DEFAULT_TEXT_COLOUR,
    val backgroundColor: Int = 0,
    val textSizePx: Float = 0f,
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val isMonospace: Boolean = false,
    val isReverse: Boolean = false,
    val alignment: GlkTextAlignment = GlkTextAlignment.NORMAL,
    val firstLineMarginPx: Int = 0,
    val restLineMarginPx: Int = 0,
    val hyperlinkValue: Int? = null,
    val tadsLink: TadsLinkCommand? = null,
    val inlineImageId: String? = null,
    val isHorizontalRule: Boolean = false
)

/**
 * Immutable contiguous run within a TextGrid row sharing style and hyperlink metadata.
 */
data class GlkGridRun(
    val text: String,
    val textColor: Int,
    val backgroundColor: Int,
    val isBold: Boolean,
    val isItalic: Boolean,
    val isReverse: Boolean,
    val hyperlinkValue: Int? = null
)

data class GlkGridLine(
    val rowIndex: Int,
    val runs: List<GlkGridRun>
) {
    val plainText: String
        get() = runs.joinToString(separator = "") { it.text }
}

sealed interface GlkWindowNode {
    val windowId: Int
    val widthPx: Int
    val heightPx: Int

    data class Pair(
        override val windowId: Int,
        override val widthPx: Int,
        override val heightPx: Int,
        val orientation: GlkSplitOrientation,
        val showBorder: Boolean,
        val borderColor: Int,
        val splitType: Int,
        val splitDirection: Int,
        val splitSize: Int,
        val constrainedChildPos: Int,
        val isFixedSizePx: Boolean,
        val first: GlkWindowNode?,
        val second: GlkWindowNode?
    ) : GlkWindowNode

    data class TextBuffer(
        override val windowId: Int,
        override val widthPx: Int,
        override val heightPx: Int,
        val colsGlk: Int,
        val rowsGlk: Int,
        val backgroundColor: Int,
        val padding: GlkPadding,
        val runs: List<GlkStyledRun>,
        val hasShownHtml: Boolean,
        val isInHtmlMode: Boolean,
        val isStatusBanner: Boolean = false,
        val showCompletedInput: Boolean,
        val lineRequested: Boolean,
        val charRequested: Boolean,
        val hyperlinkRequested: Boolean,
        val lineEventGeneration: Int,
        val pendingInitialLine: String,
        val isUnicodeInput: Boolean,
        val customLineTerminators: List<Int>,
        val clearGeneration: Long,
        val revision: Long
    ) : GlkWindowNode

    data class TextGrid(
        override val windowId: Int,
        override val widthPx: Int,
        override val heightPx: Int,
        val cols: Int,
        val rows: Int,
        val cursorCol: Int,
        val cursorRow: Int,
        val backgroundColor: Int,
        val padding: GlkPadding,
        val lines: List<GlkGridLine>,
        val hyperlinks: Map<GlkGridPoint, Int>,
        val lineRequested: Boolean,
        val charRequested: Boolean,
        val mouseRequested: Boolean,
        val hyperlinkRequested: Boolean,
        val isUnicodeInput: Boolean,
        val lineEventGeneration: Int,
        val pendingInitialLine: String,
        val revision: Long
    ) : GlkWindowNode

    data class Graphics(
        override val windowId: Int,
        override val widthPx: Int,
        override val heightPx: Int,
        val widthGlk: Int,
        val heightGlk: Int,
        val backgroundColor: Int,
        val bitmap: Bitmap?,
        val mouseRequested: Boolean,
        val charRequested: Boolean,
        val hyperlinkRequested: Boolean,
        val revision: Long
    ) : GlkWindowNode
}

sealed interface GlkInputRequest {
    data object None : GlkInputRequest

    data class Line(
        val windowId: Int,
        val initialText: String,
        val isUnicode: Boolean,
        val showCompletedInput: Boolean,
        val eventGeneration: Int,
        val customTerminators: List<Int>
    ) : GlkInputRequest

    data class Char(
        val windowId: Int,
        val isUnicode: Boolean
    ) : GlkInputRequest
}

data class GlkFilePromptRequest(
    val requestId: Long,
    val fileType: Int,
    val fileMode: Int,
    val gameDataDirPath: String,
    val extension: String,
    val suggestedNewFileName: String,
    val existingFiles: List<StagedSaveFile>
)

data class GlkUiState(
    val status: GlkSessionStatus = GlkSessionStatus.Initializing,
    val gameName: String = "",
    val gamePath: String = "",
    val gameFormat: String = "",
    val ifid: String = "",
    val screenBackgroundColor: Int = GLKConstants.EMPTY_SCREEN_COLOR,
    val focusedWindowId: Int = GLKConstants.NULL,
    val rootWindow: GlkWindowNode? = null,
    val windowsById: Map<Int, GlkWindowNode> = emptyMap(),
    val activeInput: GlkInputRequest = GlkInputRequest.None,
    val filePrompt: GlkFilePromptRequest? = null,
    val mapperTelemetry: GlkMapperTelemetry = GlkMapperTelemetry(),
    val lastSaveFileEvent: GlkSavedGamePromptResult? = null,
    val stateVersion: Long = 0L
) {
    companion object {
        @JvmField
        val INITIAL = GlkUiState()

        /**
         * Derives the active Glk input request from the focused window, or falls back
         * to any leaf window currently awaiting line or character input.
         */
        fun resolveActiveInput(
            focusedWindowId: Int,
            windowsById: Map<Int, GlkWindowNode>
        ): GlkInputRequest {
            val focused = windowsById[focusedWindowId]
            extractInputFromWindow(focused)?.let { return it }
            for (win in windowsById.values) {
                extractInputFromWindow(win)?.let { return it }
            }
            return GlkInputRequest.None
        }

        private fun extractInputFromWindow(node: GlkWindowNode?): GlkInputRequest? {
            return when (node) {
                is GlkWindowNode.TextBuffer -> when {
                    node.lineRequested -> GlkInputRequest.Line(
                        windowId = node.windowId,
                        initialText = node.pendingInitialLine,
                        isUnicode = node.isUnicodeInput,
                        showCompletedInput = node.showCompletedInput,
                        eventGeneration = node.lineEventGeneration,
                        customTerminators = node.customLineTerminators
                    )
                    node.charRequested -> GlkInputRequest.Char(
                        windowId = node.windowId,
                        isUnicode = true
                    )
                    else -> null
                }
                is GlkWindowNode.TextGrid -> when {
                    node.lineRequested -> GlkInputRequest.Line(
                        windowId = node.windowId,
                        initialText = node.pendingInitialLine,
                        isUnicode = node.isUnicodeInput,
                        showCompletedInput = true,
                        eventGeneration = node.lineEventGeneration,
                        customTerminators = emptyList()
                    )
                    node.charRequested -> GlkInputRequest.Char(
                        windowId = node.windowId,
                        isUnicode = true
                    )
                    else -> null
                }
                is GlkWindowNode.Graphics -> when {
                    node.charRequested -> GlkInputRequest.Char(
                        windowId = node.windowId,
                        isUnicode = true
                    )
                    else -> null
                }
                is GlkWindowNode.Pair, null -> null
            }
        }
    }
}
