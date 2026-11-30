package com.luxlunae.glk.compose

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import com.luxlunae.fabularium.R
import com.luxlunae.fabularium.prefs.CommandTranscriptInputHelper
import com.luxlunae.glk.GLKConstants
import com.luxlunae.glk.model.GLKModel
import com.luxlunae.glk.repository.GlkGridPoint
import com.luxlunae.glk.repository.GlkStyledRun
import com.luxlunae.glk.repository.GlkTextAlignment
import com.luxlunae.glk.repository.GlkWindowNode
import com.luxlunae.glk.repository.TadsLinkCommand
import kotlin.math.roundToInt

private data class TranscriptBlock(
    val id: String,
    val annotatedText: AnnotatedString,
    val inlineImages: Map<String, InlineTextContent>,
    val hasHorizontalRule: Boolean
)

/**
 * Renders the immutable Glk 0.7.5 window tree ([GlkWindowNode]) in Compose while tracking exact
 * viewport pixel bounds above the docked input bar.
 */
@Composable
fun GlkScreenContent(
    rootWindow: GlkWindowNode?,
    screenBackgroundColor: Int,
    model: GLKModel?,
    tapWordToInsert: Boolean,
    textBufferFontSp: Int,
    textGridFontSp: Int,
    leadingMultiplier: Float,
    hyperlinkColorArgb: Int,
    onViewportSizeChanged: (widthPx: Int, heightPx: Int) -> Unit,
    onHyperlinkClick: (windowId: Int, linkValue: Int) -> Unit,
    onTadsLinkClick: (windowId: Int, link: TadsLinkCommand) -> Unit,
    onMouseClick: (windowId: Int, x: Int, y: Int) -> Unit,
    onWordTapped: (String) -> Unit,
    onSurfaceTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = remember(screenBackgroundColor) {
        if (screenBackgroundColor != 0) Color(screenBackgroundColor) else Color.White
    }
    var lastSentSize by remember { mutableStateOf(IntSize.Zero) }
    var pendingSize by remember { mutableStateOf<IntSize?>(null) }

    LaunchedEffect(pendingSize) {
        val target = pendingSize ?: return@LaunchedEffect
        delay(140L)
        if (target != lastSentSize) {
            lastSentSize = target
            onViewportSizeChanged(target.width, target.height)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgColor)
            .onSizeChanged { size ->
                if (size.width > 0 && size.height > 0) {
                    if (lastSentSize == IntSize.Zero) {
                        lastSentSize = size
                        onViewportSizeChanged(size.width, size.height)
                    } else if (size != lastSentSize) {
                        pendingSize = size
                    }
                }
            }
    ) {
        if (rootWindow != null) {
            GlkWindowTree(
                node = rootWindow,
                model = model,
                tapWordToInsert = tapWordToInsert,
                textBufferFontSp = textBufferFontSp,
                textGridFontSp = textGridFontSp,
                leadingMultiplier = leadingMultiplier,
                hyperlinkColorArgb = hyperlinkColorArgb,
                onHyperlinkClick = onHyperlinkClick,
                onTadsLinkClick = onTadsLinkClick,
                onMouseClick = onMouseClick,
                onWordTapped = onWordTapped,
                onSurfaceTap = onSurfaceTap,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun GlkWindowTree(
    node: GlkWindowNode,
    model: GLKModel?,
    tapWordToInsert: Boolean,
    textBufferFontSp: Int,
    textGridFontSp: Int,
    leadingMultiplier: Float,
    hyperlinkColorArgb: Int,
    onHyperlinkClick: (windowId: Int, linkValue: Int) -> Unit,
    onTadsLinkClick: (windowId: Int, link: TadsLinkCommand) -> Unit,
    onMouseClick: (windowId: Int, x: Int, y: Int) -> Unit,
    onWordTapped: (String) -> Unit,
    onSurfaceTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    when (node) {
        is GlkWindowNode.Pair -> {
            GlkPairPane(
                pair = node,
                model = model,
                tapWordToInsert = tapWordToInsert,
                textBufferFontSp = textBufferFontSp,
                textGridFontSp = textGridFontSp,
                leadingMultiplier = leadingMultiplier,
                hyperlinkColorArgb = hyperlinkColorArgb,
                onHyperlinkClick = onHyperlinkClick,
                onTadsLinkClick = onTadsLinkClick,
                onMouseClick = onMouseClick,
                onWordTapped = onWordTapped,
                onSurfaceTap = onSurfaceTap,
                modifier = modifier
            )
        }
        is GlkWindowNode.TextBuffer -> {
            GlkTextBufferPane(
                node = node,
                model = model,
                tapWordToInsert = tapWordToInsert,
                baseFontSp = textBufferFontSp,
                leadingMultiplier = leadingMultiplier,
                hyperlinkColorArgb = hyperlinkColorArgb,
                onHyperlinkClick = onHyperlinkClick,
                onTadsLinkClick = onTadsLinkClick,
                onWordTapped = onWordTapped,
                onSurfaceTap = onSurfaceTap,
                modifier = modifier
            )
        }
        is GlkWindowNode.TextGrid -> {
            GlkTextGridPane(
                node = node,
                baseFontSp = textGridFontSp,
                hyperlinkColorArgb = hyperlinkColorArgb,
                onHyperlinkClick = onHyperlinkClick,
                onMouseClick = onMouseClick,
                onSurfaceTap = onSurfaceTap,
                modifier = modifier
            )
        }
        is GlkWindowNode.Graphics -> {
            GlkGraphicsPane(
                node = node,
                onMouseClick = onMouseClick,
                onSurfaceTap = onSurfaceTap,
                modifier = modifier
            )
        }
    }
}

@Composable
private fun GlkPairPane(
    pair: GlkWindowNode.Pair,
    model: GLKModel?,
    tapWordToInsert: Boolean,
    textBufferFontSp: Int,
    textGridFontSp: Int,
    leadingMultiplier: Float,
    hyperlinkColorArgb: Int,
    onHyperlinkClick: (windowId: Int, linkValue: Int) -> Unit,
    onTadsLinkClick: (windowId: Int, link: TadsLinkCommand) -> Unit,
    onMouseClick: (windowId: Int, x: Int, y: Int) -> Unit,
    onWordTapped: (String) -> Unit,
    onSurfaceTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val first = pair.first
    val second = pair.second
    if (first == null && second == null) return

    val density = LocalDensity.current
    val isProportional = (pair.splitType and GLKConstants.winmethod_DivisionMask) == GLKConstants.winmethod_Proportional
    val constrainedIsFirst = pair.constrainedChildPos == 0
    val borderColor = if (pair.borderColor != 0) Color(pair.borderColor) else Color(0xFF7A7D85)

    val renderChild: @Composable (GlkWindowNode, Modifier) -> Unit = { child, childModifier ->
        GlkWindowTree(
            node = child,
            model = model,
            tapWordToInsert = tapWordToInsert,
            textBufferFontSp = textBufferFontSp,
            textGridFontSp = textGridFontSp,
            leadingMultiplier = leadingMultiplier,
            hyperlinkColorArgb = hyperlinkColorArgb,
            onHyperlinkClick = onHyperlinkClick,
            onTadsLinkClick = onTadsLinkClick,
            onMouseClick = onMouseClick,
            onWordTapped = onWordTapped,
            onSurfaceTap = onSurfaceTap,
            modifier = childModifier
        )
    }

    val isVertical = pair.orientation == com.luxlunae.glk.repository.GlkSplitOrientation.VERTICAL

    val firstWeight: Float?
    val secondWeight: Float?
    val firstFixedPx: Int?
    val secondFixedPx: Int?

    if (first == null || second == null) {
        val only = first ?: second!!
        Box(modifier = modifier.fillMaxSize()) {
            renderChild(only, Modifier.fillMaxSize())
        }
        return
    } else if (isProportional) {
        val ratio = (pair.splitSize / 100f).coerceIn(0.01f, 0.99f)
        firstWeight = if (constrainedIsFirst) ratio else 1f - ratio
        secondWeight = (1f - firstWeight).coerceAtLeast(0.01f)
        firstFixedPx = null
        secondFixedPx = null
    } else if (constrainedIsFirst) {
        // winmethod_Fixed — honor GLKPairM's measured constrained child dimension in px
        firstWeight = null
        secondWeight = 1f
        firstFixedPx = (if (isVertical) first.heightPx else first.widthPx).coerceAtLeast(1)
        secondFixedPx = null
    } else {
        firstWeight = 1f
        secondWeight = null
        firstFixedPx = null
        secondFixedPx = (if (isVertical) second.heightPx else second.widthPx).coerceAtLeast(1)
    }

    if (isVertical) {
        Column(modifier = modifier.fillMaxSize()) {
            val firstMod = Modifier.fillMaxWidth().let { m ->
                when {
                    firstWeight != null -> m.weight(firstWeight)
                    first is GlkWindowNode.TextGrid && first.rows > 0 ->
                        m.heightIn(min = with(density) { firstFixedPx!!.toDp() })
                    else -> m.height(with(density) { firstFixedPx!!.toDp() })
                }
            }
            val secondMod = Modifier.fillMaxWidth().let { m ->
                when {
                    secondWeight != null -> m.weight(secondWeight)
                    second is GlkWindowNode.TextGrid && second.rows > 0 ->
                        m.heightIn(min = with(density) { secondFixedPx!!.toDp() })
                    else -> m.height(with(density) { secondFixedPx!!.toDp() })
                }
            }
            renderChild(first, firstMod)
            if (pair.showBorder) {
                HorizontalDivider(thickness = 1.dp, color = borderColor)
            }
            renderChild(second, secondMod)
        }
    } else {
        Row(modifier = modifier.fillMaxSize()) {
            val firstMod = Modifier.fillMaxHeight().let { m ->
                firstWeight?.let { m.weight(it) } ?: m.width(with(density) { firstFixedPx!!.toDp() })
            }
            val secondMod = Modifier.fillMaxHeight().let { m ->
                secondWeight?.let { m.weight(it) } ?: m.width(with(density) { secondFixedPx!!.toDp() })
            }
            renderChild(first, firstMod)
            if (pair.showBorder) {
                VerticalDivider(thickness = 1.dp, color = borderColor)
            }
            renderChild(second, secondMod)
        }
    }
}

@Composable
private fun GlkTextBufferPane(
    node: GlkWindowNode.TextBuffer,
    model: GLKModel?,
    tapWordToInsert: Boolean,
    baseFontSp: Int,
    leadingMultiplier: Float,
    hyperlinkColorArgb: Int,
    onHyperlinkClick: (windowId: Int, linkValue: Int) -> Unit,
    onTadsLinkClick: (windowId: Int, link: TadsLinkCommand) -> Unit,
    onWordTapped: (String) -> Unit,
    onSurfaceTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val bgColor = remember(node.backgroundColor) {
        if (node.backgroundColor != 0) Color(node.backgroundColor) else Color.White
    }
    val linkColor = remember(hyperlinkColorArgb) { Color(hyperlinkColorArgb) }
    val scrollScope = rememberCoroutineScope()

    val transcriptState = remember(node.clearGeneration, baseFontSp, hyperlinkColorArgb, node.backgroundColor, model) {
        IncrementalTranscriptBuilder(
            model = model,
            density = density,
            fallbackBgArgb = node.backgroundColor,
            hyperlinkColor = linkColor,
            baseFontSp = baseFontSp
        )
    }
    val latestHyperlinkRequested by rememberUpdatedState(node.hyperlinkRequested)
    val latestOnHyperlinkClick by rememberUpdatedState(onHyperlinkClick)
    val latestOnTadsLinkClick by rememberUpdatedState(onTadsLinkClick)
    val dispatchGlkLink = remember(node.windowId) {
        { linkVal: Int ->
            if (latestHyperlinkRequested) {
                latestOnHyperlinkClick(node.windowId, linkVal)
            }
        }
    }
    val dispatchTadsLink = remember(node.windowId) {
        { cmd: TadsLinkCommand ->
            latestOnTadsLinkClick(node.windowId, cmd)
        }
    }
    val blocks = remember(node.runs, node.clearGeneration, node.revision, baseFontSp, hyperlinkColorArgb, node.backgroundColor) {
        transcriptState.update(
            runs = node.runs,
            onActivateGlkLink = dispatchGlkLink,
            onActivateTadsLink = dispatchTadsLink
        )
    }

    val listState = rememberLazyListState()
    val leadingSpacerCount = if (!node.hasShownHtml) 1 else 0
    val anchorIndex = leadingSpacerCount + blocks.size
    val latestAnchorIndex by rememberUpdatedState(anchorIndex)

    var keepPinnedToBottom by remember(node.clearGeneration) { mutableStateOf(true) }
    var activeAutoScrollCount by remember(node.clearGeneration) { mutableIntStateOf(0) }
    var lastViewportHeight by remember(node.clearGeneration) { mutableIntStateOf(0) }
    val showJumpToLatest by remember(node.clearGeneration) {
        derivedStateOf { !keepPinnedToBottom && listState.canScrollForward }
    }

    LaunchedEffect(listState, node.clearGeneration) {
        snapshotFlow {
            Triple(
                listState.isScrollInProgress,
                listState.canScrollForward,
                listState.layoutInfo.viewportSize.height
            )
        }.collect { (scrolling, canForward, vpHeight) ->
            if (activeAutoScrollCount == 0) {
                if (scrolling) {
                    keepPinnedToBottom = !canForward
                } else if (!canForward) {
                    keepPinnedToBottom = true
                }
            }
            if (vpHeight > 0 && vpHeight != lastViewportHeight) {
                val hadHeight = lastViewportHeight > 0
                lastViewportHeight = vpHeight
                if (hadHeight && keepPinnedToBottom && blocks.isNotEmpty()) {
                    activeAutoScrollCount++
                    try {
                        withFrameNanos { }
                        listState.scrollToItem(latestAnchorIndex)
                    } finally {
                        activeAutoScrollCount--
                    }
                }
            }
        }
    }

    LaunchedEffect(node.clearGeneration, node.revision, blocks.size) {
        if (keepPinnedToBottom && blocks.isNotEmpty()) {
            activeAutoScrollCount++
            try {
                withFrameNanos { }
                val target = latestAnchorIndex
                listState.animateScrollToItem(target)
                withFrameNanos { }
                if (keepPinnedToBottom && listState.canScrollForward) {
                    listState.scrollToItem(latestAnchorIndex)
                }
            } finally {
                activeAutoScrollCount--
            }
        }
    }

    val padLeft = with(density) { node.padding.leftPx.coerceAtLeast(8).toDp() }
    val padTop = with(density) { node.padding.topPx.coerceAtLeast(6).toDp() }
    val padRight = with(density) { node.padding.rightPx.coerceAtLeast(8).toDp() }
    val padBottom = with(density) { node.padding.bottomPx.coerceAtLeast(6).toDp() }
    val lineEndTapTolerancePx = with(density) { 12.dp.toPx() }
    val liveAnnouncementText = remember(blocks, node.lineRequested, node.charRequested, model?.mEnableTextToSpeech) {
        if (model?.mEnableTextToSpeech == true || (!node.lineRequested && !node.charRequested)) {
            ""
        } else {
            blocks.lastOrNull()?.annotatedText?.text?.trim().orEmpty()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgColor)
    ) {
        if (liveAnnouncementText.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .size(1.dp)
                    .alpha(0f)
                    .semantics {
                        liveRegion = LiveRegionMode.Polite
                        contentDescription = liveAnnouncementText
                    }
            )
        }
        SelectionContainer(
            modifier = Modifier.fillMaxSize()
        ) {
            LazyColumn(
                state = listState,
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = padLeft, top = padTop, end = padRight, bottom = padBottom)
            ) {
                if (!node.hasShownHtml) {
                    // GLK convention: push initial short output cleanly toward bottom until viewport fills
                    item(key = "spacer_${node.clearGeneration}", contentType = "spacer") {
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                }
                items(
                    items = blocks,
                    key = { "${node.clearGeneration}_${it.id}" },
                    contentType = { if (it.inlineImages.isNotEmpty()) "media" else "text" }
                ) { block ->
                    val proseBlockWidthMod = Modifier
                        .widthIn(max = 680.dp)
                        .fillMaxWidth()
                    if (block.hasHorizontalRule) {
                        HorizontalDivider(
                            modifier = proseBlockWidthMod.padding(vertical = 8.dp),
                            color = MaterialTheme.colorScheme.outlineVariant
                        )
                    }
                    if (block.annotatedText.isNotEmpty()) {
                        var layoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
                        Text(
                            text = block.annotatedText,
                            inlineContent = block.inlineImages,
                            style = TextStyle(
                                fontSize = baseFontSp.sp,
                                lineHeight = (baseFontSp * leadingMultiplier).sp
                            ),
                            onTextLayout = { layoutResult = it },
                            modifier = proseBlockWidthMod
                                .pointerInput(
                                    block.annotatedText,
                                    node.hyperlinkRequested,
                                    tapWordToInsert,
                                    node.lineRequested
                                ) {
                                    detectTapGestures { offset ->
                                        val layout = layoutResult ?: run {
                                            onSurfaceTap()
                                            return@detectTapGestures
                                        }
                                        if (block.annotatedText.isEmpty() || layout.lineCount == 0) {
                                            onSurfaceTap()
                                            return@detectTapGestures
                                        }
                                        val charOffset = layout.getOffsetForPosition(offset)
                                            .coerceIn(0, block.annotatedText.length - 1)
                                        val lineIdx = layout.getLineForOffset(charOffset)
                                            .coerceIn(0, layout.lineCount - 1)
                                        val isBeyondLineBounds = offset.x < layout.getLineLeft(lineIdx) - lineEndTapTolerancePx ||
                                            offset.x > layout.getLineRight(lineIdx) + lineEndTapTolerancePx ||
                                            offset.y < layout.getLineTop(lineIdx) - lineEndTapTolerancePx ||
                                            offset.y > layout.getLineBottom(lineIdx) + lineEndTapTolerancePx
                                        if (isBeyondLineBounds) {
                                            onSurfaceTap()
                                            return@detectTapGestures
                                        }

                                        val hitLinks = block.annotatedText.getLinkAnnotations(charOffset, charOffset)
                                        val hasActiveLink = hitLinks.any { range ->
                                            val tag = (range.item as? LinkAnnotation.Clickable)?.tag.orEmpty()
                                            tag.startsWith("tads:") || (tag.startsWith("glk:") && node.hyperlinkRequested)
                                        }
                                        if (hasActiveLink) {
                                            // LinkAnnotation.Clickable dispatches link activation cleanly.
                                            return@detectTapGestures
                                        }

                                        if (tapWordToInsert && node.lineRequested) {
                                            val word = CommandTranscriptInputHelper.extractWordAtOffset(
                                                block.annotatedText,
                                                charOffset
                                            )
                                            if (word != null) {
                                                onWordTapped(word)
                                                return@detectTapGestures
                                            }
                                        }
                                        onSurfaceTap()
                                    }
                                }
                        )
                    }
                }
                item(key = "bottom_anchor_${node.clearGeneration}", contentType = "anchor") {
                    Spacer(modifier = Modifier.height(2.dp))
                }
            }
        }

        if (showJumpToLatest) {
            FilledTonalButton(
                onClick = {
                    keepPinnedToBottom = true
                    scrollScope.launch {
                        listState.animateScrollToItem(latestAnchorIndex)
                    }
                },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(12.dp)
            ) {
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.player_jump_to_latest))
            }
        }
    }
}

@Suppress("DEPRECATION")
@Composable
private fun GlkTextGridPane(
    node: GlkWindowNode.TextGrid,
    baseFontSp: Int,
    hyperlinkColorArgb: Int,
    onHyperlinkClick: (windowId: Int, linkValue: Int) -> Unit,
    onMouseClick: (windowId: Int, x: Int, y: Int) -> Unit,
    onSurfaceTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val bgColor = remember(node.backgroundColor) {
        if (node.backgroundColor != 0) Color(node.backgroundColor) else Color.White
    }
    val linkColor = remember(hyperlinkColorArgb) { Color(hyperlinkColorArgb) }

    val padLeftDp = with(density) { node.padding.leftPx.toDp() }
    val padTopDp = with(density) { node.padding.topPx.toDp() }
    val padRightDp = with(density) { node.padding.rightPx.toDp() }
    val padBottomDp = with(density) { node.padding.bottomPx.toDp() }
    val latestHyperlinkRequested by rememberUpdatedState(node.hyperlinkRequested)
    val latestOnHyperlinkClick by rememberUpdatedState(onHyperlinkClick)
    val gridSummaryText = remember(node.lines) {
        node.lines.joinToString("\n") { it.plainText.trimEnd() }.trim()
    }
    val gridLinkActions = remember(node.lines, node.hyperlinkRequested, node.windowId) {
        if (!node.hyperlinkRequested) {
            emptyList()
        } else {
            val seen = HashSet<Int>()
            buildList {
                node.lines.forEach { line ->
                    line.runs.forEach { run ->
                        val linkVal = run.hyperlinkValue
                        val label = run.text.trim()
                        if (linkVal != null && seen.add(linkVal)) {
                            add(
                                CustomAccessibilityAction("Activate ${label.ifEmpty { "link $linkVal" }}") {
                                    latestOnHyperlinkClick(node.windowId, linkVal)
                                    true
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .background(bgColor)
            .padding(start = padLeftDp, top = padTopDp, end = padRightDp, bottom = padBottomDp)
            .semantics {
                if (gridSummaryText.isNotEmpty()) {
                    contentDescription = gridSummaryText
                }
                if (gridLinkActions.isNotEmpty()) {
                    customActions = gridLinkActions
                }
            }
            .pointerInput(node.windowId, node.mouseRequested, node.hyperlinkRequested, node.cols, node.rows, node.hyperlinks) {
                detectTapGestures { offset ->
                    val w = size.width
                    val h = size.height
                    if (w > 0 && h > 0 && node.cols > 0 && node.rows > 0) {
                        val col = ((offset.x / w) * node.cols).toInt().coerceIn(0, node.cols - 1)
                        val row = ((offset.y / h) * node.rows).toInt().coerceIn(0, node.rows - 1)
                        val linkVal = node.hyperlinks[GlkGridPoint(row, col)]
                        if (linkVal != null && node.hyperlinkRequested) {
                            onHyperlinkClick(node.windowId, linkVal)
                            return@detectTapGestures
                        }
                        if (node.mouseRequested) {
                            onMouseClick(node.windowId, col, row)
                            return@detectTapGestures
                        }
                    }
                    onSurfaceTap()
                }
            }
    ) {
        // BoxWithConstraints already measures inside the padding applied above.
        val availWidthPx = constraints.maxWidth.coerceAtLeast(1)
        val targetCols = maxOf(
            node.cols,
            node.lines.maxOfOrNull { it.plainText.length } ?: 0
        ).coerceAtLeast(1)

        // Ensure all grid columns fit horizontally without truncating right-aligned Score/Moves text
        val fittedFontSp = remember(targetCols, availWidthPx, baseFontSp) {
            val probe = "M".repeat(targetCols)
            val measuredW = textMeasurer.measure(
                text = probe,
                style = TextStyle(
                    fontSize = baseFontSp.sp,
                    fontFamily = FontFamily.Monospace
                ),
                maxLines = 1,
                softWrap = false
            ).size.width
            if (measuredW > availWidthPx && measuredW > 0) {
                (baseFontSp * (availWidthPx.toFloat() / measuredW.toFloat()) * 0.99f).coerceAtLeast(7f)
            } else {
                baseFontSp.toFloat()
            }
        }

        val gridTextStyle = remember(fittedFontSp) {
            TextStyle(
                fontSize = fittedFontSp.sp,
                fontFamily = FontFamily.Monospace,
                lineHeight = (fittedFontSp * 1.18f).sp,
                platformStyle = PlatformTextStyle(includeFontPadding = false),
                lineHeightStyle = LineHeightStyle(
                    alignment = LineHeightStyle.Alignment.Center,
                    trim = LineHeightStyle.Trim.None
                )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            val defaultGridBgArgb = if (node.backgroundColor != 0) node.backgroundColor else AndroidColor.WHITE
            node.lines.forEach { line ->
                val rowBgColor = remember(line, defaultGridBgArgb, bgColor) {
                    val first = line.runs.firstOrNull()
                    if (first != null && line.runs.all { it.isReverse == first.isReverse && it.backgroundColor == first.backgroundColor && it.textColor == first.textColor }) {
                        val rawBg = if (first.backgroundColor != 0) first.backgroundColor else defaultGridBgArgb
                        val rawFg = if (first.textColor != 0) first.textColor else contrastSafeFallbackInk(rawBg, AndroidColor.BLACK)
                        Color(if (first.isReverse) rawFg else rawBg)
                    } else {
                        bgColor
                    }
                }
                val annotatedLine = remember(line, defaultGridBgArgb, linkColor, node.windowId) {
                    buildAnnotatedString {
                        for (run in line.runs) {
                            val rawBg = if (run.backgroundColor != 0) run.backgroundColor else defaultGridBgArgb
                            val rawFg = if (run.textColor != 0) run.textColor else contrastSafeFallbackInk(rawBg, AndroidColor.BLACK)
                            val fg = if (run.isReverse) rawBg else rawFg
                            val bg = if (run.isReverse) rawFg else rawBg
                            val linkVal = run.hyperlinkValue
                            val hasLink = linkVal != null
                            if (linkVal != null) {
                                pushLink(
                                    LinkAnnotation.Clickable("grid_glk_$linkVal") {
                                        if (latestHyperlinkRequested) {
                                            latestOnHyperlinkClick(node.windowId, linkVal)
                                        }
                                    }
                                )
                            }
                            pushStyle(
                                SpanStyle(
                                    color = if (hasLink) linkColor else Color(fg),
                                    background = Color(bg),
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = if (run.isBold) FontWeight.Bold else FontWeight.Normal,
                                    fontStyle = if (run.isItalic) FontStyle.Italic else FontStyle.Normal,
                                    textDecoration = if (hasLink) TextDecoration.Underline else null
                                )
                            )
                            append(run.text)
                            pop()
                            if (linkVal != null) {
                                pop()
                            }
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(rowBgColor)
                ) {
                    Text(
                        text = annotatedLine,
                        style = gridTextStyle,
                        softWrap = false,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun GlkGraphicsPane(
    node: GlkWindowNode.Graphics,
    onMouseClick: (windowId: Int, x: Int, y: Int) -> Unit,
    onSurfaceTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = remember(node.backgroundColor) {
        if (node.backgroundColor != 0) Color(node.backgroundColor) else Color.White
    }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    val imageBitmap = remember(node.bitmap, node.revision) {
        node.bitmap?.takeIf { !it.isRecycled }?.asImageBitmap()
    }
    val graphicsSummary = remember(node.widthGlk, node.heightGlk, node.mouseRequested) {
        if (node.mouseRequested) {
            "Interactive story graphics canvas (${node.widthGlk} by ${node.heightGlk})"
        } else {
            "Story illustration canvas (${node.widthGlk} by ${node.heightGlk})"
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgColor)
            .onSizeChanged { boxSize = it }
            .semantics {
                contentDescription = graphicsSummary
                onClick(label = if (node.mouseRequested) "Tap graphics center" else "Continue") {
                    if (node.mouseRequested) {
                        val gx = (node.widthGlk / 2).coerceAtLeast(0)
                        val gy = (node.heightGlk / 2).coerceAtLeast(0)
                        onMouseClick(node.windowId, gx, gy)
                    } else {
                        onSurfaceTap()
                    }
                    true
                }
            }
            .pointerInput(node.windowId, node.mouseRequested, node.widthGlk, node.heightGlk) {
                detectTapGestures { offset ->
                    if (node.mouseRequested && boxSize.width > 0 && boxSize.height > 0) {
                        val glkX = if (node.widthGlk > 0) {
                            ((offset.x / boxSize.width) * node.widthGlk).roundToInt()
                        } else {
                            offset.x.roundToInt()
                        }
                        val glkY = if (node.heightGlk > 0) {
                            ((offset.y / boxSize.height) * node.heightGlk).roundToInt()
                        } else {
                            offset.y.roundToInt()
                        }
                        onMouseClick(node.windowId, glkX, glkY)
                    } else {
                        onSurfaceTap()
                    }
                }
            }
    ) {
        if (imageBitmap != null) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawImage(
                    image = imageBitmap,
                    dstOffset = IntOffset.Zero,
                    dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt())
                )
            }
        }
    }
}

/**
 * Splits transcript [GlkStyledRun] items into compact paragraph/line blocks so
 * [androidx.compose.foundation.lazy.LazyColumn] recycles smoothly and auto-scrolls reliably
 * to show new game responses above the input dock.
 */
internal object GlkTranscriptChunker {
    private const val MAX_LINES_PER_CHUNK = 4
    private const val MAX_CHARS_BEFORE_FLUSH = 180

    fun chunkRuns(runs: List<GlkStyledRun>): List<List<GlkStyledRun>> {
        if (runs.isEmpty()) return emptyList()
        val rawChunks = chunkFragmentsRaw(splitToFragments(runs))
        return finalizeRawChunks(rawChunks)
    }

    internal fun splitToFragments(runs: List<GlkStyledRun>): List<GlkStyledRun> {
        if (runs.isEmpty()) return emptyList()
        val fragments = ArrayList<GlkStyledRun>(runs.size)
        for (run in runs) {
            if (run.inlineImageId != null || run.text.isEmpty() || !run.text.contains('\n')) {
                fragments.add(run)
                continue
            }
            val text = run.text
            var start = 0
            var firstSeg = true
            while (start < text.length) {
                val nlIdx = text.indexOf('\n', start)
                val end = if (nlIdx >= 0) nlIdx + 1 else text.length
                val slice = text.substring(start, end)
                fragments.add(
                    run.copy(
                        text = slice,
                        isHorizontalRule = if (firstSeg) run.isHorizontalRule else false
                    )
                )
                firstSeg = false
                start = end
            }
        }
        return fragments
    }

    internal fun chunkFragmentsRaw(fragments: List<GlkStyledRun>): List<MutableList<GlkStyledRun>> {
        if (fragments.isEmpty()) return emptyList()
        val chunks = mutableListOf<MutableList<GlkStyledRun>>()
        var current = mutableListOf<GlkStyledRun>()
        var lineCount = 0
        var charCount = 0
        var hasNonNewlineTextOrMedia = false

        fun flushCurrent() {
            if (current.isNotEmpty()) {
                chunks.add(current)
                current = mutableListOf()
                lineCount = 0
                charCount = 0
                hasNonNewlineTextOrMedia = false
            }
        }

        for (frag in fragments) {
            current.add(frag)
            charCount += frag.text.length
            if (frag.inlineImageId != null || frag.isHorizontalRule || frag.text.any { it != '\n' }) {
                hasNonNewlineTextOrMedia = true
            }
            if (frag.text.endsWith('\n')) {
                lineCount++
                val isBlankLineBreak = frag.text == "\n" && hasNonNewlineTextOrMedia
                val readyForFlush = lineCount >= 2 || hasNonNewlineTextOrMedia
                if (readyForFlush && (lineCount >= MAX_LINES_PER_CHUNK || charCount >= MAX_CHARS_BEFORE_FLUSH || isBlankLineBreak)) {
                    flushCurrent()
                }
            }
        }
        flushCurrent()
        return chunks
    }

    private fun finalizeRawChunks(rawChunks: List<MutableList<GlkStyledRun>>): List<List<GlkStyledRun>> {
        if (rawChunks.size <= 1) return rawChunks

        // Strip 1 trailing '\n' on non-final chunks because each LazyColumn item already
        // renders on its own row below the previous item.
        return rawChunks.mapIndexed { idx, chunk ->
            if (idx < rawChunks.lastIndex) {
                stripOneTrailingNewline(chunk)
            } else {
                chunk
            }
        }.filter { it.isNotEmpty() }
    }

    internal fun stripOneTrailingNewline(chunk: MutableList<GlkStyledRun>): List<GlkStyledRun> {
        for (i in chunk.indices.reversed()) {
            val r = chunk[i]
            if (r.text.isEmpty() && r.inlineImageId == null) continue
            if (r.text.endsWith('\n')) {
                val stripped = r.text.dropLast(1)
                if (stripped.isEmpty() && r.inlineImageId == null && !r.isHorizontalRule) {
                    chunk.removeAt(i)
                } else {
                    chunk[i] = r.copy(text = stripped)
                }
            }
            break
        }
        return chunk
    }

    /**
     * Incrementally chunks append-only [GlkStyledRun] sequences in O(delta) time per turn,
     * preserving already-finalized chunks while updating only newly appended fragments and the
     * trailing open chunk.
     */
    internal class IncrementalChunker {
        private var processedRunCount = 0
        private var tailRawFragments: List<GlkStyledRun> = emptyList()
        private val finalized = mutableListOf<List<GlkStyledRun>>()

        fun advance(runs: List<GlkStyledRun>): Pair<Int, List<List<GlkStyledRun>>> {
            if (runs.isEmpty()) {
                val hadData = processedRunCount > 0 || finalized.isNotEmpty() || tailRawFragments.isNotEmpty()
                processedRunCount = 0
                tailRawFragments = emptyList()
                finalized.clear()
                return (if (hadData) 0 else 0) to emptyList()
            }

            if (runs.size < processedRunCount) {
                processedRunCount = 0
                tailRawFragments = emptyList()
                finalized.clear()
            }

            val firstNewIndex = processedRunCount
            if (firstNewIndex == runs.size && (finalized.isNotEmpty() || tailRawFragments.isNotEmpty())) {
                return finalized.size to if (tailRawFragments.isEmpty()) finalized.toList() else (finalized + listOf(tailRawFragments))
            }

            val previousFinalizedCount = finalized.size
            val newRuns = runs.subList(firstNewIndex, runs.size)
            val newFragments = splitToFragments(newRuns)
            processedRunCount = runs.size

            if (newFragments.isEmpty()) {
                return previousFinalizedCount to if (tailRawFragments.isEmpty()) finalized.toList() else (finalized + listOf(tailRawFragments))
            }

            val combined = ArrayList<GlkStyledRun>(tailRawFragments.size + newFragments.size).apply {
                addAll(tailRawFragments)
                addAll(newFragments)
            }
            val rawChunks = chunkFragmentsRaw(combined)
            if (rawChunks.isEmpty()) {
                tailRawFragments = emptyList()
                return previousFinalizedCount to finalized.toList()
            }

            for (i in 0 until rawChunks.lastIndex) {
                val stripped = stripOneTrailingNewline(rawChunks[i])
                if (stripped.isNotEmpty()) {
                    finalized.add(stripped)
                }
            }
            tailRawFragments = rawChunks.last()
            val all = ArrayList<List<GlkStyledRun>>(finalized.size + 1).apply {
                addAll(finalized)
                add(tailRawFragments)
            }
            return previousFinalizedCount to all
        }
    }
}

private class IncrementalTranscriptBuilder(
    private val model: GLKModel?,
    private val density: androidx.compose.ui.unit.Density,
    private val fallbackBgArgb: Int,
    private val hyperlinkColor: Color,
    private val baseFontSp: Int
) {
    private val chunker = GlkTranscriptChunker.IncrementalChunker()
    private val imageCache = HashMap<String, ImageBitmap>()
    private val finalizedBlocks = mutableListOf<TranscriptBlock>()
    private var openTailBlock: TranscriptBlock? = null
    private var lastRunCount = -1
    private var lastSnapshot: List<TranscriptBlock> = emptyList()

    fun update(
        runs: List<GlkStyledRun>,
        onActivateGlkLink: (Int) -> Unit,
        onActivateTadsLink: (TadsLinkCommand) -> Unit
    ): List<TranscriptBlock> {
        if (runs.isEmpty()) {
            chunker.advance(emptyList())
            finalizedBlocks.clear()
            openTailBlock = null
            lastRunCount = 0
            lastSnapshot = emptyList()
            return emptyList()
        }
        if (runs.size < lastRunCount) {
            finalizedBlocks.clear()
            openTailBlock = null
        } else if (runs.size == lastRunCount && lastSnapshot.isNotEmpty()) {
            return lastSnapshot
        }
        lastRunCount = runs.size

        val (prevFinalizedCount, allChunks) = chunker.advance(runs)
        if (allChunks.isEmpty()) {
            finalizedBlocks.clear()
            openTailBlock = null
            lastSnapshot = emptyList()
            return emptyList()
        }

        val newFinalizedCount = allChunks.size - 1
        for (idx in prevFinalizedCount until newFinalizedCount) {
            finalizedBlocks.add(
                buildSingleTranscriptBlock(
                    chunkIndex = idx,
                    chunkRuns = allChunks[idx],
                    model = model,
                    density = density,
                    fallbackBgArgb = fallbackBgArgb,
                    hyperlinkColor = hyperlinkColor,
                    baseFontSp = baseFontSp,
                    imageCache = imageCache,
                    onActivateGlkLink = onActivateGlkLink,
                    onActivateTadsLink = onActivateTadsLink
                )
            )
        }
        openTailBlock = buildSingleTranscriptBlock(
            chunkIndex = newFinalizedCount,
            chunkRuns = allChunks.last(),
            model = model,
            density = density,
            fallbackBgArgb = fallbackBgArgb,
            hyperlinkColor = hyperlinkColor,
            baseFontSp = baseFontSp,
            imageCache = imageCache,
            onActivateGlkLink = onActivateGlkLink,
            onActivateTadsLink = onActivateTadsLink
        )

        val snapshot = ArrayList<TranscriptBlock>(finalizedBlocks.size + 1).apply {
            addAll(finalizedBlocks)
            openTailBlock?.let { add(it) }
        }
        lastSnapshot = snapshot
        return snapshot
    }
}

private fun buildSingleTranscriptBlock(
    chunkIndex: Int,
    chunkRuns: List<GlkStyledRun>,
    model: GLKModel?,
    density: androidx.compose.ui.unit.Density,
    fallbackBgArgb: Int,
    hyperlinkColor: Color,
    baseFontSp: Int,
    imageCache: MutableMap<String, ImageBitmap>,
    onActivateGlkLink: (Int) -> Unit,
    onActivateTadsLink: (TadsLinkCommand) -> Unit
): TranscriptBlock {
    val inlineImages = mutableMapOf<String, InlineTextContent>()
    var hasHr = false

    val annotated = buildAnnotatedString {
        var idx = 0
        var atLineStart = true
        var paragraphOpen = false
        for (run in chunkRuns) {
            if (run.isHorizontalRule) {
                hasHr = true
            }
            val imgId = run.inlineImageId
            if (imgId != null && model != null) {
                val cachedBitmap = imageCache[imgId] ?: runCatching {
                    model.mResourceMgr.getImage(imgId, 0, 0, true)?.bitmap?.asImageBitmap()
                }.getOrNull()?.also { imageCache[imgId] = it }
                if (cachedBitmap != null) {
                    val inlineKey = "img_${chunkIndex}_$idx"
                    val wSp = with(density) { cachedBitmap.width.coerceAtLeast(16).toSp() }
                    val hSp = with(density) { cachedBitmap.height.coerceAtLeast(16).toSp() }
                    inlineImages[inlineKey] = InlineTextContent(
                        Placeholder(
                            width = wSp,
                            height = hSp,
                            placeholderVerticalAlign = PlaceholderVerticalAlign.TextBottom
                        )
                    ) {
                        Image(
                            bitmap = cachedBitmap,
                            contentDescription = "Story illustration $imgId",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    appendInlineContent(inlineKey, "[image]")
                    atLineStart = false
                    idx++
                    continue
                }
            }

            val textContent = run.text
            if (textContent.isEmpty()) {
                idx++
                continue
            }

            val effectiveBgArgb = if (run.backgroundColor != 0) run.backgroundColor else fallbackBgArgb
            val rawFg = if (run.textColor != 0) {
                run.textColor
            } else {
                contrastSafeFallbackInk(effectiveBgArgb)
            }
            val rawBg = when {
                run.backgroundColor != 0 -> run.backgroundColor
                run.isReverse -> if (fallbackBgArgb != 0) fallbackBgArgb else AndroidColor.WHITE
                else -> 0
            }
            val fgColor = if (run.isReverse && rawBg != 0) Color(rawBg) else Color(rawFg)
            val bgColor = when {
                run.isReverse -> Color(rawFg)
                rawBg != 0 -> Color(rawBg)
                else -> Color.Unspecified
            }

            val isLink = run.hyperlinkValue != null || run.tadsLink != null
            val fontSize = if (run.textSizePx > 0f) {
                with(density) { run.textSizePx.toSp() }
            } else {
                baseFontSp.sp
            }

            val align = when (run.alignment) {
                GlkTextAlignment.CENTER -> TextAlign.Center
                GlkTextAlignment.OPPOSITE -> TextAlign.End
                GlkTextAlignment.NORMAL -> TextAlign.Start
            }
            val needsParagraphStyle = run.alignment != GlkTextAlignment.NORMAL ||
                run.firstLineMarginPx != 0 ||
                run.restLineMarginPx != 0

            if (atLineStart && needsParagraphStyle) {
                val firstSp = with(density) { (run.firstLineMarginPx + run.restLineMarginPx).coerceAtLeast(0).toSp() }
                val restSp = with(density) { run.restLineMarginPx.coerceAtLeast(0).toSp() }
                pushStyle(
                    ParagraphStyle(
                        textAlign = align,
                        textIndent = TextIndent(firstLine = firstSp, restLine = restSp)
                    )
                )
                paragraphOpen = true
            }

            run.hyperlinkValue?.let { v ->
                pushLink(
                    LinkAnnotation.Clickable("glk:$v") {
                        onActivateGlkLink(v)
                    }
                )
            }
            run.tadsLink?.let { cmd ->
                pushLink(
                    LinkAnnotation.Clickable("tads:${chunkIndex}_$idx") {
                        onActivateTadsLink(cmd)
                    }
                )
            }

            pushStyle(
                SpanStyle(
                    color = if (isLink) hyperlinkColor else fgColor,
                    background = bgColor,
                    fontSize = fontSize,
                    fontFamily = if (run.isMonospace) FontFamily.Monospace else FontFamily.Serif,
                    fontWeight = if (run.isBold) FontWeight.Bold else FontWeight.Normal,
                    fontStyle = if (run.isItalic) FontStyle.Italic else FontStyle.Normal,
                    textDecoration = if (isLink) TextDecoration.Underline else null
                )
            )
            append(textContent)
            pop()

            if (run.tadsLink != null) pop()
            if (run.hyperlinkValue != null) pop()

            val endsLine = textContent.endsWith('\n')
            if (endsLine && paragraphOpen) {
                pop()
                paragraphOpen = false
            }
            atLineStart = endsLine
            idx++
        }
        if (paragraphOpen) {
            pop()
        }
    }

    return TranscriptBlock(
        id = "blk_$chunkIndex",
        annotatedText = annotated,
        inlineImages = inlineImages,
        hasHorizontalRule = hasHr
    )
}

private fun contrastSafeFallbackInk(
    bgArgb: Int,
    lightInkDefault: Int = GLKConstants.GLK_DEFAULT_TEXT_COLOUR
): Int {
    if (bgArgb != 0 && ColorUtils.calculateLuminance(bgArgb) < 0.25) {
        return 0xFFE8E6E1.toInt()
    }
    return lightInkDefault
}
