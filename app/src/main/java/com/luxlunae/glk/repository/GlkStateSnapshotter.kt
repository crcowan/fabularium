package com.luxlunae.glk.repository

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Point
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Typeface
import android.text.Layout
import android.text.Spanned
import android.text.style.ImageSpan
import android.text.style.StyleSpan
import com.luxlunae.glk.GLKConstants
import com.luxlunae.glk.model.GLKDrawable
import com.luxlunae.glk.model.GLKModel
import com.luxlunae.glk.model.stream.window.GLKGraphicsM
import com.luxlunae.glk.model.stream.window.GLKPairM
import com.luxlunae.glk.model.stream.window.GLKTextBufferM
import com.luxlunae.glk.model.stream.window.GLKTextGridM
import com.luxlunae.glk.model.stream.window.GLKWindowM
import com.luxlunae.glk.model.style.GLKHyperlinkSpan
import com.luxlunae.glk.model.style.GLKStyleSpan

/**
 * Produces immutable [GlkWindowNode] and [GlkUiState] snapshots from mutable VM-side
 * `GLKModel` / `GLKWindowM` objects without modifying interpreter behavior or legacy View rendering.
 */
internal class GlkStateSnapshotter {

    private class BufferTranscriptState {
        val runs = mutableListOf<GlkStyledRun>()
        var cachedImmutableRuns: List<GlkStyledRun> = emptyList()
        var clearGeneration: Long = 0L
        var revision: Long = 0L
    }

    private class GridCacheState(
        var revision: Long = 0L,
        var cachedLines: List<GlkGridLine> = emptyList()
    )

    private class GraphicsCacheState(
        var lastSourceRevision: Long = -1L,
        var snapshotRevision: Long = 0L,
        val slots: Array<GLKGraphicsM.SnapshotBuffer> = arrayOf(
            GLKGraphicsM.SnapshotBuffer(),
            GLKGraphicsM.SnapshotBuffer()
        ),
        var activeSlot: Int = 0,
        var cachedBitmap: Bitmap? = null
    )

    private val textBuffers = mutableMapOf<Int, BufferTranscriptState>()
    private val textGrids = mutableMapOf<Int, GridCacheState>()
    private val graphicsWindows = mutableMapOf<Int, GraphicsCacheState>()
    private val snapshotCopyPaint: Paint by lazy(LazyThreadSafetyMode.NONE) {
        Paint().apply {
            isFilterBitmap = false
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC)
        }
    }
    private var stateVersionCounter = 0L

    @Synchronized
    fun appendCompletedLineInput(windowId: Int, text: String, inputStyle: GLKStyleSpan?) {
        val bufferState = textBuffers.getOrPut(windowId) { BufferTranscriptState() }
        val lineText = "$text\n"
        bufferState.runs.add(
            styleSpanToRun(
                text = lineText,
                style = inputStyle,
                hyperlink = null,
                inlineImageId = null,
                isHorizontalRule = false
            )
        )
        bufferState.cachedImmutableRuns = bufferState.runs.toList()
        bufferState.revision++
    }

    @Synchronized
    fun captureSnapshot(
        model: GLKModel,
        previousState: GlkUiState,
        clearModelPending: Boolean
    ): GlkUiState {
        val streamMgr = model.mStreamMgr
        val activeIds = mutableSetOf<Int>()
        val windowsById = linkedMapOf<Int, GlkWindowNode>()

        var win = streamMgr.getNextWindow(null)
        while (win != null) {
            activeIds.add(win.streamId)
            win = streamMgr.getNextWindow(win)
        }

        // Prune closed windows from retained caches
        textBuffers.keys.retainAll(activeIds)
        textGrids.keys.retainAll(activeIds)
        graphicsWindows.keys.retainAll(activeIds)

        val rootWin = if (model.mRootWinID != GLKConstants.NULL) {
            streamMgr.getWindow(model.mRootWinID)
        } else {
            null
        }
        val rootNode = rootWin?.let { snapshotSubtree(model, it, windowsById, clearModelPending) }

        // Ensure any floating/orphan active windows not attached to root are still indexed
        var iterWin = streamMgr.getNextWindow(null)
        while (iterWin != null) {
            if (!windowsById.containsKey(iterWin.streamId)) {
                snapshotSubtree(model, iterWin, windowsById, clearModelPending)
            }
            iterWin = streamMgr.getNextWindow(iterWin)
        }

        val activeInput = GlkUiState.resolveActiveInput(model.mWinFocusID, windowsById)
        val status = when {
            previousState.status is GlkSessionStatus.Exited ||
                previousState.status is GlkSessionStatus.Error -> previousState.status
            previousState.filePrompt != null -> GlkSessionStatus.PromptingFile
            activeInput != GlkInputRequest.None -> GlkSessionStatus.WaitingForInput
            else -> GlkSessionStatus.Running
        }
        val nextGameName = model.mGameName ?: previousState.gameName
        val nextGamePath = model.mGamePath ?: previousState.gamePath
        val nextGameFormat = model.mGameFormat ?: previousState.gameFormat
        val nextIfid = model.mIFID ?: previousState.ifid
        val nextBgColor = resolveEffectiveScreenBg(model, rootNode, previousState.screenBackgroundColor)
        val nextFocusedWindowId = model.mWinFocusID
        val immutableWindows = windowsById.toMap()
        val nextTelemetry = GlkMapperTelemetry(
            capabilities = model.mTelemetryCaps,
            restartEpoch = model.mTelemetryRestartEpoch,
            restoreEpoch = model.mTelemetryRestoreEpoch,
            undoEpoch = model.mTelemetryUndoEpoch,
            roomId = model.mTelemetryRoomId,
            roomKey = model.mTelemetryRoomKey,
            roomName = model.mTelemetryRoomName,
            exitsHint = model.mTelemetryExitsHint
        )

        if (status == previousState.status &&
            nextGameName == previousState.gameName &&
            nextGamePath == previousState.gamePath &&
            nextGameFormat == previousState.gameFormat &&
            nextIfid == previousState.ifid &&
            nextBgColor == previousState.screenBackgroundColor &&
            nextFocusedWindowId == previousState.focusedWindowId &&
            rootNode == previousState.rootWindow &&
            immutableWindows == previousState.windowsById &&
            activeInput == previousState.activeInput &&
            nextTelemetry == previousState.mapperTelemetry
        ) {
            return previousState
        }

        stateVersionCounter++
        return previousState.copy(
            status = status,
            gameName = nextGameName,
            gamePath = nextGamePath,
            gameFormat = nextGameFormat,
            ifid = nextIfid,
            screenBackgroundColor = nextBgColor,
            focusedWindowId = nextFocusedWindowId,
            rootWindow = rootNode,
            windowsById = immutableWindows,
            activeInput = activeInput,
            mapperTelemetry = nextTelemetry,
            stateVersion = stateVersionCounter
        )
    }

    @Synchronized
    fun clear() {
        textBuffers.clear()
        textGrids.clear()
        graphicsWindows.clear()
    }

    private fun snapshotSubtree(
        model: GLKModel,
        win: GLKWindowM,
        outMap: MutableMap<Int, GlkWindowNode>,
        clearModelPending: Boolean
    ): GlkWindowNode {
        val node: GlkWindowNode = when (win) {
            is GLKPairM -> {
                val c1 = win.child1?.let { snapshotSubtree(model, it, outMap, clearModelPending) }
                val c2 = win.child2?.let { snapshotSubtree(model, it, outMap, clearModelPending) }
                if (clearModelPending) {
                    clearCommonFlags(win)
                }
                GlkWindowNode.Pair(
                    windowId = win.streamId,
                    widthPx = win.width,
                    heightPx = win.height,
                    orientation = if (win.orientation == android.widget.LinearLayout.HORIZONTAL) {
                        GlkSplitOrientation.HORIZONTAL
                    } else {
                        GlkSplitOrientation.VERTICAL
                    },
                    showBorder = win.showingBorder(),
                    borderColor = model.mBorderColor,
                    splitType = win.splitType,
                    splitDirection = win.splitDirection,
                    splitSize = win.splitSize,
                    constrainedChildPos = win.constrainedChildPos,
                    isFixedSizePx = win.isFixedSizePx,
                    first = c1,
                    second = c2
                )
            }
            is GLKTextBufferM -> snapshotTextBuffer(win, clearModelPending)
            is GLKTextGridM -> snapshotTextGrid(win, clearModelPending)
            is GLKGraphicsM -> snapshotGraphics(win, clearModelPending)
            else -> throw IllegalStateException("Unsupported GLKWindowM subtype: ${win.javaClass.name}")
        }
        outMap[node.windowId] = node
        return node
    }

    private fun snapshotTextBuffer(win: GLKTextBufferM, clearModelPending: Boolean): GlkWindowNode.TextBuffer {
        val state = textBuffers.getOrPut(win.streamId) { BufferTranscriptState() }
        var runsChanged = false

        if (win.isFlagSet(GLKWindowM.ModifierFlag.FLAG_CLEARED)) {
            state.runs.clear()
            state.clearGeneration++
            state.revision++
            runsChanged = true
            if (clearModelPending) {
                win.clearFlag(GLKWindowM.ModifierFlag.FLAG_CLEARED)
            }
        }

        val pendingBuffer = win.buffer
        if (pendingBuffer.isNotEmpty()) {
            if (clearModelPending) {
                win.endCurrentStyle()
                val newRuns = extractRunsFromSpanned(pendingBuffer, win.currentStyle)
                state.runs.addAll(newRuns)
                pendingBuffer.clear()
                win.startNewStyle()
            } else {
                val newRuns = extractRunsFromSpanned(pendingBuffer, win.currentStyle)
                state.runs.addAll(newRuns)
            }
            state.revision++
            runsChanged = true
        }

        if (runsChanged || (state.cachedImmutableRuns.isEmpty() && state.runs.isNotEmpty())) {
            state.cachedImmutableRuns = state.runs.toList()
        }

        if (clearModelPending) {
            clearCommonFlags(win)
        }

        val glkSize = win.glkSize
        val pad = win.padding
        return GlkWindowNode.TextBuffer(
            windowId = win.streamId,
            widthPx = win.width,
            heightPx = win.height,
            colsGlk = glkSize.x,
            rowsGlk = glkSize.y,
            backgroundColor = win.bgColor,
            padding = GlkPadding(pad.left, pad.top, pad.right, pad.bottom),
            runs = state.cachedImmutableRuns,
            hasShownHtml = win.hasShownHTML(),
            isInHtmlMode = win.isInHTMLMode,
            isStatusBanner = win.mIsStatusBanner,
            showCompletedInput = win.showCompletedInput(),
            lineRequested = win.lineRequested(),
            charRequested = win.charRequested(),
            hyperlinkRequested = win.hyperlinkRequested(),
            lineEventGeneration = win.mLineEventCount,
            pendingInitialLine = win.mInput.toString(),
            isUnicodeInput = win.mIs32Bit,
            customLineTerminators = win.terminators?.toList() ?: emptyList(),
            clearGeneration = state.clearGeneration,
            revision = state.revision
        )
    }

    private fun snapshotTextGrid(win: GLKTextGridM, clearModelPending: Boolean): GlkWindowNode.TextGrid {
        val cache = textGrids.getOrPut(win.streamId) { GridCacheState() }
        val changed = win.isFlagSet(GLKWindowM.ModifierFlag.FLAG_CONTENT_CHANGED) ||
            win.isFlagSet(GLKWindowM.ModifierFlag.FLAG_CLEARED) ||
            win.isFlagSet(GLKWindowM.ModifierFlag.FLAG_BG_COLOR_CHANGED) ||
            win.isFlagSet(GLKWindowM.ModifierFlag.FLAG_LAYOUT_CHANGED)
        if (changed) {
            cache.revision++
        }

        val pad = win.padding
        val rawLinks = win.hyperlinks
        val linkMap = mutableMapOf<GlkGridPoint, Int>()
        rawLinks?.forEach { (pt, value) ->
            linkMap[GlkGridPoint(pt.x, pt.y)] = value
        }

        val rowsCount = win.gridRows.coerceAtLeast(0)
        val colsCount = win.gridCols.coerceAtLeast(0)
        val winBg = win.bgColor
        if (changed || (cache.cachedLines.isEmpty() && rowsCount > 0 && colsCount > 0)) {
            val chars = win.snapshotChars
            val styles = win.snapshotStyles
            val normalStyle = win.normalStyle
            cache.cachedLines = buildGridLines(rowsCount, colsCount, chars, styles, normalStyle, winBg, rawLinks)
        }
        if (clearModelPending) {
            clearCommonFlags(win)
        }

        return GlkWindowNode.TextGrid(
            windowId = win.streamId,
            widthPx = win.width,
            heightPx = win.height,
            cols = colsCount,
            rows = rowsCount,
            cursorCol = win.cursorCol,
            cursorRow = win.cursorRow,
            backgroundColor = winBg,
            padding = GlkPadding(pad.left, pad.top, pad.right, pad.bottom),
            lines = cache.cachedLines,
            hyperlinks = linkMap.toMap(),
            lineRequested = win.lineRequested(),
            charRequested = win.charRequested(),
            mouseRequested = win.mouseRequested(),
            hyperlinkRequested = win.hyperlinkRequested(),
            isUnicodeInput = win.mIs32Bit,
            lineEventGeneration = win.mLineEventCount,
            pendingInitialLine = win.mInput.toString(),
            revision = cache.revision
        )
    }

    private fun snapshotGraphics(win: GLKGraphicsM, clearModelPending: Boolean): GlkWindowNode.Graphics {
        val cache = graphicsWindows.getOrPut(win.streamId) { GraphicsCacheState() }
        val sourceRev = win.contentRevision
        if (sourceRev != cache.lastSourceRevision || cache.cachedBitmap == null) {
            cache.lastSourceRevision = sourceRev
            cache.snapshotRevision++
            val nextSlot = cache.activeSlot xor 1
            val targetBuf = cache.slots[nextSlot]
            if (win.copySnapshotInto(targetBuf, snapshotCopyPaint)) {
                cache.activeSlot = nextSlot
                cache.cachedBitmap = targetBuf.bitmap
            } else {
                cache.cachedBitmap = null
            }
        }

        if (clearModelPending) {
            clearCommonFlags(win)
        }

        val glkSize = win.glkSize
        return GlkWindowNode.Graphics(
            windowId = win.streamId,
            widthPx = win.width,
            heightPx = win.height,
            widthGlk = glkSize.x,
            heightGlk = glkSize.y,
            backgroundColor = win.bgColor,
            bitmap = cache.cachedBitmap,
            mouseRequested = win.mouseRequested(),
            charRequested = win.charRequested(),
            hyperlinkRequested = win.hyperlinkRequested(),
            revision = cache.snapshotRevision
        )
    }

    private fun resolveEffectiveScreenBg(
        model: GLKModel,
        rootNode: GlkWindowNode?,
        fallback: Int
    ): Int {
        if (!model.mSyncScreenBG || rootNode == null) {
            return model.mBackgroundColor
        }
        return when (rootNode) {
            is GlkWindowNode.TextBuffer -> rootNode.backgroundColor
            is GlkWindowNode.Pair -> {
                if (rootNode.orientation == GlkSplitOrientation.VERTICAL &&
                    rootNode.second is GlkWindowNode.TextBuffer
                ) {
                    rootNode.second.backgroundColor
                } else {
                    model.mBackgroundColor
                }
            }
            else -> if (model.mBackgroundColor != 0) model.mBackgroundColor else fallback
        }
    }

    private fun clearCommonFlags(win: GLKWindowM) {
        win.clearFlag(GLKWindowM.ModifierFlag.FLAG_CONTENT_CHANGED)
        win.clearFlag(GLKWindowM.ModifierFlag.FLAG_CLEARED)
        win.clearFlag(GLKWindowM.ModifierFlag.FLAG_BG_COLOR_CHANGED)
        win.clearFlag(GLKWindowM.ModifierFlag.FLAG_BG_IMAGE_CHANGED)
        win.clearFlag(GLKWindowM.ModifierFlag.FLAG_PARENT_CHANGED)
        win.clearFlag(GLKWindowM.ModifierFlag.FLAG_SIBLING_CHANGED)
        win.clearFlag(GLKWindowM.ModifierFlag.FLAG_LAYOUT_CHANGED)
    }

    companion object {
        private fun extractRunsFromSpanned(
            spanned: Spanned,
            trailingStyle: GLKStyleSpan?
        ): List<GlkStyledRun> {
            val length = spanned.length
            if (length == 0) {
                return emptyList()
            }

            // Collect all span boundaries so each slice has uniform span attributes
            val boundaries = sortedSetOf(0, length)
            val allSpans = spanned.getSpans(0, length, Any::class.java)
            for (span in allSpans) {
                val start = spanned.getSpanStart(span).coerceIn(0, length)
                val end = spanned.getSpanEnd(span).coerceIn(0, length)
                boundaries.add(start)
                if (end > start) {
                    boundaries.add(end)
                }
            }

            // Locate an open StyleMarker (if output buffer has active unclosed trailing style)
            var activeMarkerStart = -1
            if (trailingStyle != null) {
                for (span in allSpans) {
                    if (span.javaClass.simpleName == "StyleMarker") {
                        activeMarkerStart = maxOf(activeMarkerStart, spanned.getSpanStart(span))
                    }
                }
            }

            val result = mutableListOf<GlkStyledRun>()
            val points = boundaries.toList()
            for (idx in 0 until points.size - 1) {
                val s = points[idx]
                val e = points[idx + 1]
                if (e <= s) continue

                val sliceText = spanned.subSequence(s, e).toString()
                val sliceSpans = spanned.getSpans(s, e, Any::class.java)

                val styleSpan = sliceSpans.filterIsInstance<GLKStyleSpan>().lastOrNull()
                    ?: if (activeMarkerStart in 0..s) trailingStyle else null
                val linkSpan = sliceSpans.filterIsInstance<GLKHyperlinkSpan>().lastOrNull()
                val imgSpan = sliceSpans.filterIsInstance<ImageSpan>().lastOrNull()
                val styleSpans = sliceSpans.filterIsInstance<StyleSpan>()
                val hasHtmlBold = styleSpans.any { it.style == Typeface.BOLD || it.style == Typeface.BOLD_ITALIC }
                val hasHtmlItalic = styleSpans.any { it.style == Typeface.ITALIC || it.style == Typeface.BOLD_ITALIC }
                val isHr = sliceSpans.any { it.javaClass.simpleName == "HRuleSpan" }

                val inlineImageId = (imgSpan?.drawable as? GLKDrawable)?.mImgID

                result.add(
                    styleSpanToRun(
                        text = sliceText,
                        style = styleSpan,
                        hyperlink = linkSpan,
                        inlineImageId = inlineImageId,
                        isHorizontalRule = isHr,
                        extraBold = hasHtmlBold,
                        extraItalic = hasHtmlItalic
                    )
                )
            }
            return result
        }

        private fun styleSpanToRun(
            text: String,
            style: GLKStyleSpan?,
            hyperlink: GLKHyperlinkSpan?,
            inlineImageId: String?,
            isHorizontalRule: Boolean,
            extraBold: Boolean = false,
            extraItalic: Boolean = false
        ): GlkStyledRun {
            val fg = style?.mTextColor ?: GLKConstants.GLK_DEFAULT_TEXT_COLOUR
            val bg = style?.mBackColor ?: Color.TRANSPARENT
            val align = when (style?.alignment) {
                Layout.Alignment.ALIGN_CENTER -> GlkTextAlignment.CENTER
                Layout.Alignment.ALIGN_OPPOSITE -> GlkTextAlignment.OPPOSITE
                else -> GlkTextAlignment.NORMAL
            }
            val glkLink = hyperlink?.valOrNull()
            val tadsLink = hyperlink?.let { link ->
                if (glkLink == null && link.url.isNotEmpty()) {
                    TadsLinkCommand(
                        command = link.url,
                        append = link.mAppend,
                        noEnter = link.mNoEnter
                    )
                } else {
                    null
                }
            }

            return GlkStyledRun(
                text = text,
                styleId = style?.mStyleID ?: GLKConstants.style_Normal,
                textColor = fg,
                backgroundColor = bg,
                textSizePx = style?.textSizePx ?: 0f,
                isBold = (style?.isBold ?: false) || extraBold,
                isItalic = (style?.isItalic ?: false) || extraItalic,
                isMonospace = style?.mIsMono ?: false,
                isReverse = style?.mReverse ?: false,
                alignment = align,
                firstLineMarginPx = style?.firstMarginPx ?: 0,
                restLineMarginPx = style?.baseMarginPx ?: 0,
                hyperlinkValue = glkLink,
                tadsLink = tadsLink,
                inlineImageId = inlineImageId,
                isHorizontalRule = isHorizontalRule
            )
        }

        private fun GLKHyperlinkSpan.valOrNull(): Int? {
            val v = getVal()
            return if (v != GLKConstants.NULL) v else null
        }

        private fun buildGridLines(
            rows: Int,
            cols: Int,
            chars: Array<CharArray>?,
            styles: Array<Array<GLKStyleSpan?>>?,
            normalStyle: GLKStyleSpan,
            winBg: Int,
            hyperlinks: Map<Point, Int>?
        ): List<GlkGridLine> {
            if (rows <= 0 || cols <= 0 || chars == null) {
                return emptyList()
            }
            val result = ArrayList<GlkGridLine>(rows)
            val rowCount = minOf(rows, chars.size)
            for (r in 0 until rowCount) {
                val rowChars = chars[r]
                val rowStyles = styles?.getOrNull(r)
                val colCount = minOf(cols, rowChars.size)
                val runs = mutableListOf<GlkGridRun>()

                var curBuilder = StringBuilder()
                var curFg = 0
                var curBg = 0
                var curBold = false
                var curItalic = false
                var curReverse = false
                var curLink: Int? = null
                var hasCurrent = false

                for (c in 0 until colCount) {
                    val ch = rowChars[c].let { if (it == '\u0000') ' ' else it }
                    val sty = rowStyles?.getOrNull(c) ?: normalStyle
                    val fg = sty.mTextColor
                    val bg = if (sty.mBackColor != Color.TRANSPARENT) sty.mBackColor else winBg
                    val bold = sty.isBold
                    val italic = sty.isItalic
                    val reverse = sty.mReverse
                    val link = hyperlinks?.get(Point(r, c))?.takeIf { it != GLKConstants.NULL }

                    if (hasCurrent &&
                        curFg == fg &&
                        curBg == bg &&
                        curBold == bold &&
                        curItalic == italic &&
                        curReverse == reverse &&
                        curLink == link
                    ) {
                        curBuilder.append(ch)
                    } else {
                        if (hasCurrent && curBuilder.isNotEmpty()) {
                            runs.add(
                                GlkGridRun(
                                    text = curBuilder.toString(),
                                    textColor = curFg,
                                    backgroundColor = curBg,
                                    isBold = curBold,
                                    isItalic = curItalic,
                                    isReverse = curReverse,
                                    hyperlinkValue = curLink
                                )
                            )
                            curBuilder = StringBuilder()
                        }
                        curFg = fg
                        curBg = bg
                        curBold = bold
                        curItalic = italic
                        curReverse = reverse
                        curLink = link
                        hasCurrent = true
                        curBuilder.append(ch)
                    }
                }
                if (hasCurrent && curBuilder.isNotEmpty()) {
                    runs.add(
                        GlkGridRun(
                            text = curBuilder.toString(),
                            textColor = curFg,
                            backgroundColor = curBg,
                            isBold = curBold,
                            isItalic = curItalic,
                            isReverse = curReverse,
                            hyperlinkValue = curLink
                        )
                    )
                }
                result.add(GlkGridLine(rowIndex = r, runs = runs))
            }
            return result
        }
    }
}
