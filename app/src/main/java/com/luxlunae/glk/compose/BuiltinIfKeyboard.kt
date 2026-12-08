package com.luxlunae.glk.compose

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

internal data class GlideWordSuggestion(
    val wordRange: TextRange,
    val selectedWord: String,
    val candidates: List<String>
)

/**
 * Pure cursor-aware text editing helpers backing [BuiltinIfKeyboard] so character insertion and
 * backspace work accurately regardless of where the cursor or selection range sits in the draft.
 */
internal object BuiltinKeyboardTextOps {

    fun insertText(current: TextFieldValue, insertion: String): TextFieldValue {
        val text = current.text
        val start = current.selection.min.coerceIn(0, text.length)
        val end = current.selection.max.coerceIn(start, text.length)
        val updated = buildString(text.length - (end - start) + insertion.length) {
            append(text, 0, start)
            append(insertion)
            append(text, end, text.length)
        }
        val nextCursor = start + insertion.length
        return TextFieldValue(text = updated, selection = TextRange(nextCursor))
    }

    fun backspace(current: TextFieldValue): TextFieldValue {
        val text = current.text
        if (text.isEmpty()) return current
        val start = current.selection.min.coerceIn(0, text.length)
        val end = current.selection.max.coerceIn(start, text.length)
        if (end > start) {
            val updated = text.removeRange(start, end)
            return TextFieldValue(text = updated, selection = TextRange(start))
        }
        if (start == 0) return current
        val prevCount = Character.charCount(Character.codePointBefore(text, start))
        val removeFrom = (start - prevCount).coerceAtLeast(0)
        val updated = text.removeRange(removeFrom, start)
        return TextFieldValue(text = updated, selection = TextRange(removeFrom))
    }

    /**
     * Inserts a glide-decoded [word] at the cursor/selection, automatically prepending a single
     * space when preceded by an alphanumeric or closing token so multi-word IF commands chain cleanly.
     * Returns both the updated [TextFieldValue] and the exact [TextRange] of the inserted word.
     */
    fun insertGlidedWord(current: TextFieldValue, word: String): Pair<TextFieldValue, TextRange> {
        if (word.isEmpty()) return current to TextRange(current.selection.min)
        val text = current.text
        val start = current.selection.min.coerceIn(0, text.length)
        val end = current.selection.max.coerceIn(start, text.length)
        val needsLeadingSpace = start > 0 && text[start - 1].let { prev ->
            !prev.isWhitespace() && prev != '(' && prev != '"' && prev != '\'' && prev != '/' && prev != '-'
        }
        val prefix = if (needsLeadingSpace) " " else ""
        val updated = buildString(text.length - (end - start) + prefix.length + word.length) {
            append(text, 0, start)
            append(prefix)
            append(word)
            append(text, end, text.length)
        }
        val wordStart = start + prefix.length
        val wordEnd = wordStart + word.length
        return TextFieldValue(text = updated, selection = TextRange(wordEnd)) to TextRange(wordStart, wordEnd)
    }

    /**
     * Replaces a previously committed glide word [range] with an alternate [replacement] candidate,
     * returning the updated [TextFieldValue] and adjusted [TextRange].
     */
    fun replaceRange(
        current: TextFieldValue,
        range: TextRange,
        replacement: String
    ): Pair<TextFieldValue, TextRange> {
        val text = current.text
        val safeStart = range.min.coerceIn(0, text.length)
        val safeEnd = range.max.coerceIn(safeStart, text.length)
        val updated = buildString(text.length - (safeEnd - safeStart) + replacement.length) {
            append(text, 0, safeStart)
            append(replacement)
            append(text, safeEnd, text.length)
        }
        val nextEnd = safeStart + replacement.length
        return TextFieldValue(text = updated, selection = TextRange(nextEnd)) to TextRange(safeStart, nextEnd)
    }

    /**
     * Extracts the lowercase alphabetic word immediately preceding [cursor] (after any spaces),
     * or returns `""` at sentence/clause boundaries (`""`, `.`, `,`, `;`, `!`, `?`).
     */
    fun extractPrecedingWord(text: String, cursor: Int): String {
        if (text.isEmpty()) return ""
        var i = cursor.coerceIn(0, text.length) - 1
        while (i >= 0 && text[i].isWhitespace()) {
            i--
        }
        if (i < 0) return ""
        val end = i + 1
        while (i >= 0 && text[i].isLetter()) {
            i--
        }
        val start = i + 1
        return if (end > start) text.substring(start, end).lowercase(Locale.US) else ""
    }

    /**
     * Returns the `(range, prefix)` of the in-progress alphabetic word immediately before
     * [cursor] when [cursor] is at a non-letter boundary and the prefix is at least 2 characters,
     * or `null` otherwise.
     */
    fun extractCurrentWordPrefix(text: String, cursor: Int): Pair<TextRange, String>? {
        if (text.isEmpty()) return null
        val safeCursor = cursor.coerceIn(0, text.length)
        if (safeCursor < text.length && text[safeCursor].isLetter()) return null
        var start = safeCursor
        while (start > 0 && text[start - 1].isLetter()) {
            start--
        }
        val len = safeCursor - start
        if (len < 2) return null
        return TextRange(start, safeCursor) to text.substring(start, safeCursor)
    }
}

private enum class BuiltinKeyLayer {
    LETTERS,
    SYMBOLS
}

private enum class BuiltinShiftState {
    OFF,
    ONCE,
    LOCKED
}

private data class ActiveLetterTouch(
    val downChar: Char,
    val startPos: Offset,
    val rawPoints: MutableList<TimedTrailPoint>,
    var isGliding: Boolean = false,
    var currentChar: Char? = downChar
)

private data class TimedTrailPoint(
    val pos: Offset,
    val timeMs: Long
)

private data class NormalizedGridBounds(
    val leftPx: Float,
    val topPx: Float,
    val widthPx: Float,
    val heightPx: Float
) {
    fun toNormalized(sample: TimedTrailPoint): GlidePoint = GlidePoint(
        x = ((sample.pos.x - leftPx) / widthPx) * 10f,
        y = ((sample.pos.y - topPx) / heightPx) * 3f,
        timestampMs = sample.timeMs
    )
}

private fun applyPrefixCasePattern(word: String, typedPrefix: String): String = when {
    typedPrefix.length >= 2 && typedPrefix.all { it.isUpperCase() } -> word.uppercase(Locale.US)
    typedPrefix.firstOrNull()?.isUpperCase() == true -> word.replaceFirstChar { it.uppercaseChar() }
    else -> word
}

private fun applyShiftToWord(word: String, shiftState: BuiltinShiftState): String = when (shiftState) {
    BuiltinShiftState.OFF -> word
    BuiltinShiftState.ONCE -> word.replaceFirstChar { it.uppercaseChar() }
    BuiltinShiftState.LOCKED -> word.uppercase()
}

private const val TRAIL_WINDOW_MS = 320L
private const val LIVE_PREVIEW_INTERVAL_MS = 75L

private val LETTER_ROW_1 = listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p")
private val LETTER_ROW_2 = listOf("a", "s", "d", "f", "g", "h", "j", "k", "l")
private val LETTER_ROW_3 = listOf("z", "x", "c", "v", "b", "n", "m")

private val SYMBOL_ROW_1 = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
private val SYMBOL_ROW_2 = listOf("-", "/", ":", ";", "(", ")", "\"", "_", "&", "@")
private val SYMBOL_ROW_3 = listOf("?", "!", "#", "$", "%", "*", "+", "=")

/**
 * Compact, pure-text Interactive Fiction on-screen keyboard with zero emoji, GIF, sticker,
 * microphone, or external IME toolbar clutter. Includes an inline alternative-words strip right
 * above the letter keys powered by both English/IF lexicon and built-in game parser vocabulary.
 */
@Composable
internal fun BuiltinIfKeyboard(
    onInsertText: (String) -> Unit,
    onBackspace: () -> Unit,
    onSubmit: () -> Unit,
    isCompactHeight: Boolean,
    glideEnabled: Boolean = true,
    isCharMode: Boolean = false,
    vocabContext: StoryVocabularyContext = StoryVocabularyContext(),
    activeSuggestion: GlideWordSuggestion? = null,
    activeWordPrefix: String? = null,
    tapVocabContext: StoryVocabularyContext = vocabContext,
    onCommitGlide: ((word: String, candidates: List<String>) -> Unit)? = null,
    onSelectAlternative: ((String) -> Unit)? = null,
    onSelectTapCompletion: ((String) -> Unit)? = null,
    onInsertHintWord: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var layer by remember { mutableStateOf(BuiltinKeyLayer.LETTERS) }
    var shiftState by remember { mutableStateOf(BuiltinShiftState.OFF) }
    var lastShiftTapMs by remember { mutableLongStateOf(0L) }

    val rowHeight: Dp = if (isCompactHeight) 35.dp else 43.dp
    val shiftActive = shiftState != BuiltinShiftState.OFF

    val density = LocalDensity.current
    val viewConfig = LocalViewConfiguration.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val glideThresholdPx = remember(density, viewConfig) {
        maxOf(viewConfig.touchSlop * 1.35f, with(density) { 16.dp.toPx() })
    }

    LaunchedEffect(glideEnabled) {
        if (glideEnabled) {
            withContext(Dispatchers.Default) {
                BuiltinGlideDecoder.warmUp()
            }
        }
    }

    var gridCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val keyCoordsMap = remember { mutableStateMapOf<Char, LayoutCoordinates>() }
    val activeTouches = remember { mutableStateMapOf<PointerId, ActiveLetterTouch>() }
    val trailSamplesState = remember { mutableStateOf<List<TimedTrailPoint>>(emptyList()) }
    var livePreviewCandidates by remember { mutableStateOf<List<String>>(emptyList()) }
    var isGlidingNow by remember { mutableStateOf(false) }
    var decodeSeq by remember { mutableLongStateOf(0L) }
    var previewJob by remember { mutableStateOf<Job?>(null) }
    var lastPreviewMs by remember { mutableLongStateOf(0L) }

    val currentGlideEnabled by rememberUpdatedState(glideEnabled)
    val currentIsCharMode by rememberUpdatedState(isCharMode)
    val currentVocabContext by rememberUpdatedState(vocabContext)
    val currentShiftState by rememberUpdatedState(shiftState)
    val currentOnInsertText by rememberUpdatedState(onInsertText)
    val currentOnCommitGlide by rememberUpdatedState(onCommitGlide)

    fun consumeOnceShift() {
        if (shiftState == BuiltinShiftState.ONCE) {
            shiftState = BuiltinShiftState.OFF
        }
    }

    fun hitLetterAt(pos: Offset): Char? {
        val grid = gridCoords ?: return null
        if (!grid.isAttached) return null
        for ((ch, kc) in keyCoordsMap) {
            if (!kc.isAttached) continue
            val rect = grid.localBoundingBoxOf(kc, clipBounds = false)
            if (rect.contains(pos)) return ch
        }
        return null
    }

    fun measureGridBounds(): NormalizedGridBounds? {
        val grid = gridCoords ?: return null
        val qKc = keyCoordsMap['q']
        val pKc = keyCoordsMap['p']
        val mKc = keyCoordsMap['m']
        if (!grid.isAttached || qKc == null || pKc == null || mKc == null ||
            !qKc.isAttached || !pKc.isAttached || !mKc.isAttached
        ) {
            return null
        }
        val qRect = grid.localBoundingBoxOf(qKc, clipBounds = false)
        val pRect = grid.localBoundingBoxOf(pKc, clipBounds = false)
        val mRect = grid.localBoundingBoxOf(mKc, clipBounds = false)
        return NormalizedGridBounds(
            leftPx = qRect.left,
            topPx = qRect.top,
            widthPx = (pRect.right - qRect.left).coerceAtLeast(1f),
            heightPx = (mRect.bottom - qRect.top).coerceAtLeast(1f)
        )
    }

    val activeHighlightedChars: Set<Char> = activeTouches.values.mapNotNullTo(HashSet()) { it.currentChar }

    val tapCompletions = remember(activeWordPrefix, tapVocabContext, activeSuggestion, isGlidingNow, glideEnabled, isCharMode) {
        if (!isCharMode &&
            glideEnabled &&
            !isGlidingNow &&
            activeSuggestion == null &&
            !activeWordPrefix.isNullOrEmpty() &&
            onSelectTapCompletion != null
        ) {
            BuiltinGlideDecoder.suggestPrefixCompletions(
                prefix = activeWordPrefix,
                vocabContext = tapVocabContext,
                maxResults = 5
            ).map { applyPrefixCasePattern(it, activeWordPrefix) }
        } else {
            emptyList()
        }
    }

    val idleHintWords = remember(vocabContext, activeSuggestion, tapCompletions, livePreviewCandidates, isGlidingNow) {
        if (!isGlidingNow && livePreviewCandidates.isEmpty() && activeSuggestion == null && tapCompletions.isEmpty()) {
            BuiltinGlideDecoder.buildContextualHints(vocabContext, maxHints = 6)
        } else {
            emptyList()
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = if (isCompactHeight) 2.dp else 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            if (!isCharMode && glideEnabled) {
                GlideAlternativeWordsBar(
                    isCompactHeight = isCompactHeight,
                    isGliding = isGlidingNow,
                    livePreviewCandidates = livePreviewCandidates,
                    activeSuggestion = activeSuggestion,
                    tapPrefix = activeWordPrefix,
                    tapCompletions = tapCompletions,
                    idleHints = idleHintWords,
                    vocabContext = vocabContext,
                    onSelectAlternative = { alt ->
                        onSelectAlternative?.invoke(alt)
                    },
                    onSelectTapCompletion = { completion ->
                        onSelectTapCompletion?.invoke(completion)
                        consumeOnceShift()
                    },
                    onInsertHint = { hint ->
                        val out = applyShiftToWord(hint, shiftState)
                        onInsertHintWord?.invoke(out)
                        consumeOnceShift()
                    }
                )
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                )
            }

            when (layer) {
                BuiltinKeyLayer.LETTERS -> {
                    val trailPrimary = MaterialTheme.colorScheme.primary
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onGloballyPositioned { gridCoords = it }
                            .pointerInput(Unit) {
                                awaitPointerEventScope {
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Main)
                                        val nowMs = System.currentTimeMillis()
                                        for (change in event.changes) {
                                            if (change.changedToDown() && !change.isConsumed) {
                                                val hit = hitLetterAt(change.position)
                                                if (hit != null) {
                                                    change.consume()
                                                    decodeSeq++
                                                    previewJob?.cancel()
                                                    previewJob = null
                                                    livePreviewCandidates = emptyList()
                                                    isGlidingNow = false
                                                    haptics.performHapticFeedback(HapticFeedbackType.KeyboardTap)
                                                    activeTouches[change.id] = ActiveLetterTouch(
                                                        downChar = hit,
                                                        startPos = change.position,
                                                        rawPoints = mutableListOf(TimedTrailPoint(change.position, nowMs)),
                                                        isGliding = false,
                                                        currentChar = hit
                                                    )
                                                }
                                            } else if (change.pressed && activeTouches.containsKey(change.id)) {
                                                val track = activeTouches[change.id] ?: continue
                                                val pos = change.position
                                                val lastRaw = track.rawPoints.lastOrNull()
                                                if (lastRaw == null ||
                                                    (pos - lastRaw.pos).getDistance() >= 3f ||
                                                    nowMs - lastRaw.timeMs >= 45L
                                                ) {
                                                    track.rawPoints.add(TimedTrailPoint(pos, nowMs))
                                                }
                                                if (!track.isGliding &&
                                                    currentGlideEnabled &&
                                                    !currentIsCharMode &&
                                                    currentOnCommitGlide != null &&
                                                    activeTouches.size == 1 &&
                                                    (pos - track.startPos).getDistance() > glideThresholdPx
                                                ) {
                                                    track.isGliding = true
                                                    isGlidingNow = true
                                                    // Seed trail with captured early path so there is no blank gap.
                                                    trailSamplesState.value = track.rawPoints.map { pt ->
                                                        pt.copy(timeMs = nowMs)
                                                    }
                                                }
                                                if (track.isGliding) {
                                                    change.consume()
                                                    track.currentChar = hitLetterAt(pos) ?: track.currentChar
                                                    val cutoff = nowMs - TRAIL_WINDOW_MS
                                                    val updatedTrail = buildList {
                                                        for (s in trailSamplesState.value) {
                                                            if (s.timeMs >= cutoff) add(s)
                                                        }
                                                        add(TimedTrailPoint(pos, nowMs))
                                                    }
                                                    trailSamplesState.value = updatedTrail

                                                    if (track.rawPoints.size >= 4 &&
                                                        nowMs - lastPreviewMs >= LIVE_PREVIEW_INTERVAL_MS
                                                    ) {
                                                        lastPreviewMs = nowMs
                                                        val bounds = measureGridBounds()
                                                        if (bounds != null) {
                                                            val ptsCopy = track.rawPoints.map(bounds::toNormalized)
                                                            val vocabSnapshot = currentVocabContext
                                                            val shiftSnapshot = currentShiftState
                                                            val previewSeq = decodeSeq
                                                            previewJob?.cancel()
                                                            previewJob = scope.launch(Dispatchers.Default) {
                                                                val preview = BuiltinGlideDecoder.decode(
                                                                    points = ptsCopy,
                                                                    vocabContext = vocabSnapshot,
                                                                    maxResults = 5
                                                                ).map { applyShiftToWord(it, shiftSnapshot) }
                                                                withContext(Dispatchers.Main.immediate) {
                                                                    if (decodeSeq == previewSeq && isGlidingNow) {
                                                                        livePreviewCandidates = preview
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                } else {
                                                    track.currentChar = hitLetterAt(pos)
                                                }
                                            } else if (change.changedToUp() && activeTouches.containsKey(change.id)) {
                                                val track = activeTouches.remove(change.id) ?: continue
                                                change.consume()
                                                previewJob?.cancel()
                                                previewJob = null
                                                if (track.isGliding) {
                                                    // Always append lift timestamp so stationary dwell on the final
                                                    // key is preserved for double-letter scoring (e.g. "off" vs "of").
                                                    track.rawPoints.add(TimedTrailPoint(change.position, nowMs))
                                                    trailSamplesState.value = emptyList()
                                                    isGlidingNow = false
                                                    val bounds = measureGridBounds()
                                                    val commitCb = currentOnCommitGlide
                                                    if (bounds != null && commitCb != null && track.rawPoints.size >= 2) {
                                                        val normPts = track.rawPoints.map(bounds::toNormalized)
                                                        val vocabSnapshot = currentVocabContext
                                                        val shiftSnapshot = currentShiftState
                                                        val seq = ++decodeSeq
                                                        scope.launch(Dispatchers.Default) {
                                                            val candidates = BuiltinGlideDecoder.decode(
                                                                points = normPts,
                                                                vocabContext = vocabSnapshot,
                                                                maxResults = 5
                                                            )
                                                            withContext(Dispatchers.Main.immediate) {
                                                                livePreviewCandidates = emptyList()
                                                                if (seq == decodeSeq) {
                                                                    val best = candidates.firstOrNull()
                                                                    if (best != null) {
                                                                        val shiftedBest = applyShiftToWord(best, shiftSnapshot)
                                                                        val shiftedAll = candidates.map {
                                                                            applyShiftToWord(it, shiftSnapshot)
                                                                        }
                                                                        commitCb(shiftedBest, shiftedAll)
                                                                        consumeOnceShift()
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    } else {
                                                        livePreviewCandidates = emptyList()
                                                    }
                                                } else {
                                                    trailSamplesState.value = emptyList()
                                                    isGlidingNow = false
                                                    livePreviewCandidates = emptyList()
                                                    decodeSeq++
                                                    val finalChar = track.currentChar ?: track.downChar
                                                    val out = if (currentShiftState != BuiltinShiftState.OFF) {
                                                        finalChar.uppercase()
                                                    } else {
                                                        finalChar.toString()
                                                    }
                                                    currentOnInsertText(out)
                                                    consumeOnceShift()
                                                }
                                            } else if (!change.pressed && activeTouches.containsKey(change.id)) {
                                                val track = activeTouches.remove(change.id)
                                                if (track?.isGliding == true) {
                                                    previewJob?.cancel()
                                                    previewJob = null
                                                    trailSamplesState.value = emptyList()
                                                    isGlidingNow = false
                                                    livePreviewCandidates = emptyList()
                                                    decodeSeq++
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(modifier = Modifier.fillMaxWidth()) {
                                LETTER_ROW_1.forEach { raw ->
                                    val ch = raw[0]
                                    val out = if (shiftActive) raw.uppercase() else raw
                                    PassiveLetterKeyCap(
                                        label = out,
                                        rowHeight = rowHeight,
                                        weight = 1f,
                                        isPressed = activeHighlightedChars.contains(ch),
                                        onPositioned = { keyCoordsMap[ch] = it },
                                        onAccessibilityClick = {
                                            onInsertText(out)
                                            consumeOnceShift()
                                        }
                                    )
                                }
                            }

                            Row(modifier = Modifier.fillMaxWidth()) {
                                Spacer(modifier = Modifier.weight(0.5f))
                                LETTER_ROW_2.forEach { raw ->
                                    val ch = raw[0]
                                    val out = if (shiftActive) raw.uppercase() else raw
                                    PassiveLetterKeyCap(
                                        label = out,
                                        rowHeight = rowHeight,
                                        weight = 1f,
                                        isPressed = activeHighlightedChars.contains(ch),
                                        onPositioned = { keyCoordsMap[ch] = it },
                                        onAccessibilityClick = {
                                            onInsertText(out)
                                            consumeOnceShift()
                                        }
                                    )
                                }
                                Spacer(modifier = Modifier.weight(0.5f))
                            }

                            Row(modifier = Modifier.fillMaxWidth()) {
                                KeyboardActionKey(
                                    rowHeight = rowHeight,
                                    weight = 1.45f,
                                    contentDescription = when (shiftState) {
                                        BuiltinShiftState.OFF -> "Shift"
                                        BuiltinShiftState.ONCE -> "Shift active"
                                        BuiltinShiftState.LOCKED -> "Caps lock active"
                                    },
                                    highlighted = shiftState != BuiltinShiftState.OFF,
                                    onPress = {
                                        val now = System.currentTimeMillis()
                                        shiftState = when {
                                            shiftState == BuiltinShiftState.LOCKED -> BuiltinShiftState.OFF
                                            now - lastShiftTapMs <= 340L -> BuiltinShiftState.LOCKED
                                            shiftState == BuiltinShiftState.ONCE -> BuiltinShiftState.OFF
                                            else -> BuiltinShiftState.ONCE
                                        }
                                        lastShiftTapMs = now
                                    }
                                ) { tint ->
                                    ShiftGlyph(state = shiftState, tint = tint)
                                }

                                LETTER_ROW_3.forEach { raw ->
                                    val ch = raw[0]
                                    val out = if (shiftActive) raw.uppercase() else raw
                                    PassiveLetterKeyCap(
                                        label = out,
                                        rowHeight = rowHeight,
                                        weight = 1f,
                                        isPressed = activeHighlightedChars.contains(ch),
                                        onPositioned = { keyCoordsMap[ch] = it },
                                        onAccessibilityClick = {
                                            onInsertText(out)
                                            consumeOnceShift()
                                        }
                                    )
                                }

                                KeyboardActionKey(
                                    rowHeight = rowHeight,
                                    weight = 1.45f,
                                    contentDescription = "Backspace",
                                    repeatable = true,
                                    onPress = onBackspace
                                ) { tint ->
                                    BackspaceGlyph(tint = tint)
                                }
                            }
                        }

                        // Isolated trail overlay reads state inside its draw/compose scope only, preventing
                        // key caps from recomposing on every move event.
                        GlideTrailOverlay(
                            samplesProvider = { trailSamplesState.value },
                            primaryColor = trailPrimary,
                            modifier = Modifier.matchParentSize()
                        )
                    }
                }

                BuiltinKeyLayer.SYMBOLS -> {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        SYMBOL_ROW_1.forEach { ch ->
                            KeyboardCharKey(
                                label = ch,
                                rowHeight = rowHeight,
                                weight = 1f,
                                onPress = { onInsertText(ch) }
                            )
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth()) {
                        SYMBOL_ROW_2.forEach { ch ->
                            KeyboardCharKey(
                                label = ch,
                                rowHeight = rowHeight,
                                weight = 1f,
                                onPress = { onInsertText(ch) }
                            )
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth()) {
                        SYMBOL_ROW_3.forEach { ch ->
                            KeyboardCharKey(
                                label = ch,
                                rowHeight = rowHeight,
                                weight = 1f,
                                onPress = { onInsertText(ch) }
                            )
                        }
                        KeyboardActionKey(
                            rowHeight = rowHeight,
                            weight = 1.8f,
                            contentDescription = "Backspace",
                            repeatable = true,
                            onPress = onBackspace
                        ) { tint ->
                            BackspaceGlyph(tint = tint)
                        }
                    }
                }
            }

            // Bottom utility row: numbers toggle, essential IF punctuation (, '), space, period, submit
            Row(modifier = Modifier.fillMaxWidth()) {
                val switchingToLetters = layer == BuiltinKeyLayer.SYMBOLS
                KeyboardActionKey(
                    rowHeight = rowHeight,
                    weight = 1.45f,
                    contentDescription = if (switchingToLetters) "Switch to letters" else "Switch to numbers and symbols",
                    highlighted = switchingToLetters,
                    onPress = {
                        layer = if (switchingToLetters) {
                            BuiltinKeyLayer.LETTERS
                        } else {
                            BuiltinKeyLayer.SYMBOLS
                        }
                    }
                ) { tint ->
                    Text(
                        text = if (switchingToLetters) "ABC" else "123",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = tint
                    )
                }

                KeyboardCharKey(
                    label = ",",
                    rowHeight = rowHeight,
                    weight = 0.9f,
                    onPress = { onInsertText(",") }
                )
                KeyboardCharKey(
                    label = "'",
                    rowHeight = rowHeight,
                    weight = 0.9f,
                    onPress = { onInsertText("'") }
                )

                KeyboardSpaceKey(
                    rowHeight = rowHeight,
                    weight = 3.85f,
                    onPress = { onInsertText(" ") }
                )

                KeyboardCharKey(
                    label = ".",
                    rowHeight = rowHeight,
                    weight = 0.9f,
                    onPress = { onInsertText(".") }
                )

                KeyboardActionKey(
                    rowHeight = rowHeight,
                    weight = 1.6f,
                    contentDescription = "Enter",
                    primaryAction = true,
                    onPress = onSubmit
                ) { tint ->
                    ReturnGlyph(tint = tint)
                }
            }
        }
    }
}

@Composable
private fun GlideAlternativeWordsBar(
    isCompactHeight: Boolean,
    isGliding: Boolean,
    livePreviewCandidates: List<String>,
    activeSuggestion: GlideWordSuggestion?,
    tapPrefix: String?,
    tapCompletions: List<String>,
    idleHints: List<String>,
    vocabContext: StoryVocabularyContext,
    onSelectAlternative: (String) -> Unit,
    onSelectTapCompletion: (String) -> Unit,
    onInsertHint: (String) -> Unit
) {
    val barHeight = if (isCompactHeight) 28.dp else 34.dp
    val isTapMode = !isGliding && activeSuggestion == null && !tapPrefix.isNullOrEmpty() && tapCompletions.isNotEmpty()
    val candidates = when {
        isGliding && livePreviewCandidates.isNotEmpty() -> livePreviewCandidates
        activeSuggestion != null -> activeSuggestion.candidates
        isTapMode -> tapCompletions
        else -> emptyList()
    }
    val selectedWord = when {
        isGliding && livePreviewCandidates.isNotEmpty() -> livePreviewCandidates.firstOrNull()
        activeSuggestion != null -> activeSuggestion.selectedWord
        isTapMode -> tapCompletions.firstOrNull { it.equals(tapPrefix, ignoreCase = true) }
        else -> null
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(barHeight)
            .padding(horizontal = 2.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        when {
            candidates.isNotEmpty() -> {
                LazyRow(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items(candidates, key = { "_cand_$it" }) { word ->
                        val isSelected = word == selectedWord
                        val lower = word.lowercase(Locale.US)
                        val inGameDict = vocabContext.builtInDict.matchesWord(lower)
                        val inScreen = vocabContext.liveScreenWords.contains(lower)
                        val canClick = when {
                            isGliding -> false
                            isTapMode -> !isSelected
                            else -> !isSelected
                        }
                        AlternativeWordPill(
                            word = word,
                            isSelected = isSelected,
                            isGameVocab = inGameDict || inScreen,
                            clickable = canClick,
                            onClick = {
                                if (isTapMode) {
                                    onSelectTapCompletion(word)
                                } else {
                                    onSelectAlternative(word)
                                }
                            }
                        )
                    }
                }
            }
            isGliding -> {
                Text(
                    text = "Swiping...",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            }
            idleHints.isNotEmpty() -> {
                LazyRow(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items(idleHints, key = { "_hint_$it" }) { hint ->
                        val lower = hint.lowercase(Locale.US)
                        val inGameVocab = vocabContext.builtInDict.matchesWord(lower) ||
                            vocabContext.liveScreenWords.contains(lower)
                        AlternativeWordPill(
                            word = hint,
                            isSelected = false,
                            isGameVocab = inGameVocab,
                            subtle = true,
                            clickable = true,
                            onClick = { onInsertHint(hint) }
                        )
                    }
                }
            }
            else -> {
                val dictCount = vocabContext.builtInDict.words.size
                val hintLabel = if (dictCount > 0) {
                    "Swipe letters to type • $dictCount game words active"
                } else {
                    "Swipe letters to type"
                }
                Text(
                    text = hintLabel,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun AlternativeWordPill(
    word: String,
    isSelected: Boolean,
    isGameVocab: Boolean,
    subtle: Boolean = false,
    clickable: Boolean,
    onClick: () -> Unit
) {
    val containerColor = when {
        isSelected -> MaterialTheme.colorScheme.primaryContainer
        subtle -> MaterialTheme.colorScheme.surfaceContainerLow
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val textColor = when {
        isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
        subtle -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onSurface
    }
    val borderColor = if (isSelected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (subtle) 0.35f else 0.55f)
    }

    Surface(
        color = containerColor,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(0.6.dp, borderColor),
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .then(
                if (clickable) {
                    Modifier.clickable(
                        role = Role.Button,
                        onClickLabel = "Replace with $word",
                        onClick = onClick
                    )
                } else {
                    Modifier
                }
            )
            .padding(vertical = 1.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (isGameVocab) {
                Surface(
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.tertiary
                    },
                    shape = CircleShape,
                    modifier = Modifier.size(5.dp)
                ) {}
            }
            Text(
                text = word,
                fontSize = 13.sp,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                color = textColor,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun GlideTrailOverlay(
    samplesProvider: () -> List<TimedTrailPoint>,
    primaryColor: Color,
    modifier: Modifier = Modifier
) {
    val samples = samplesProvider()
    if (samples.size < 2) return
    Canvas(modifier = modifier) {
        val nowMs = System.currentTimeMillis()
        val count = samples.size
        val outerWidth = 10.dp.toPx()
        val innerWidth = 4.2.dp.toPx()

        for (i in 1 until count) {
            val prev = samples[i - 1]
            val cur = samples[i]
            val progressAlpha = (i.toFloat() / count.toFloat()).coerceIn(0.15f, 1f)
            val ageAlpha = (1f - ((nowMs - cur.timeMs).toFloat() / TRAIL_WINDOW_MS.toFloat()))
                .coerceIn(0.20f, 1f)
            val weightFactor = progressAlpha * ageAlpha

            drawLine(
                color = primaryColor.copy(alpha = 0.22f * weightFactor),
                start = prev.pos,
                end = cur.pos,
                strokeWidth = outerWidth * (0.45f + 0.55f * progressAlpha),
                cap = StrokeCap.Round
            )
            drawLine(
                color = primaryColor.copy(alpha = 0.62f * weightFactor),
                start = prev.pos,
                end = cur.pos,
                strokeWidth = innerWidth * (0.40f + 0.60f * progressAlpha),
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun RowScope.PassiveLetterKeyCap(
    label: String,
    rowHeight: Dp,
    weight: Float,
    isPressed: Boolean,
    onPositioned: (LayoutCoordinates) -> Unit,
    onAccessibilityClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .weight(weight)
            .height(rowHeight)
            .onGloballyPositioned(onPositioned)
            .semantics {
                this.role = Role.Button
                this.contentDescription = label
                onClick(label = label) {
                    onAccessibilityClick()
                    true
                }
            }
            .padding(horizontal = 2.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = if (isPressed) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLowest
            },
            shape = RoundedCornerShape(7.dp),
            border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
            tonalElevation = if (isPressed) 0.dp else 1.dp,
            modifier = Modifier.fillMaxSize()
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Text(
                    text = label,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun RowScope.KeyboardCharKey(
    label: String,
    rowHeight: Dp,
    weight: Float,
    onPress: () -> Unit
) {
    KeyboardKeySlot(
        rowHeight = rowHeight,
        weight = weight,
        contentDescription = label,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        pressedColor = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
        onTrigger = onPress
    ) { textColor ->
        Text(
            text = label,
            fontSize = 17.sp,
            fontWeight = FontWeight.Medium,
            color = textColor,
            maxLines = 1
        )
    }
}

@Composable
private fun RowScope.KeyboardSpaceKey(
    rowHeight: Dp,
    weight: Float,
    onPress: () -> Unit
) {
    KeyboardKeySlot(
        rowHeight = rowHeight,
        weight = weight,
        contentDescription = "Space",
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        pressedColor = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
        onTrigger = onPress
    ) { barTint ->
        Surface(
            color = barTint.copy(alpha = 0.35f),
            shape = RoundedCornerShape(2.dp),
            modifier = Modifier
                .fillMaxWidth(0.32f)
                .height(3.dp)
        ) {}
    }
}

@Composable
private fun RowScope.KeyboardActionKey(
    rowHeight: Dp,
    weight: Float,
    contentDescription: String,
    highlighted: Boolean = false,
    primaryAction: Boolean = false,
    repeatable: Boolean = false,
    onPress: () -> Unit,
    content: @Composable (Color) -> Unit
) {
    val containerColor = when {
        primaryAction -> MaterialTheme.colorScheme.primary
        highlighted -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val pressedColor = when {
        primaryAction -> MaterialTheme.colorScheme.primary.copy(alpha = 0.82f)
        else -> MaterialTheme.colorScheme.secondaryContainer
    }
    val contentColor = when {
        primaryAction -> MaterialTheme.colorScheme.onPrimary
        highlighted -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    KeyboardKeySlot(
        rowHeight = rowHeight,
        weight = weight,
        contentDescription = contentDescription,
        containerColor = containerColor,
        pressedColor = pressedColor,
        contentColor = contentColor,
        borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
        repeatable = repeatable,
        onTrigger = onPress,
        content = content
    )
}

@Composable
private fun RowScope.KeyboardKeySlot(
    rowHeight: Dp,
    weight: Float,
    contentDescription: String,
    containerColor: Color,
    pressedColor: Color,
    contentColor: Color,
    borderColor: Color,
    repeatable: Boolean = false,
    onTrigger: () -> Unit,
    content: @Composable (Color) -> Unit
) {
    var isPressed by remember { mutableStateOf(false) }
    val currentTrigger by rememberUpdatedState(onTrigger)
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    Box(
        modifier = Modifier
            .weight(weight)
            .height(rowHeight)
            .semantics {
                this.role = Role.Button
                this.contentDescription = contentDescription
            }
            .pointerInput(repeatable) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    isPressed = true
                    haptics.performHapticFeedback(HapticFeedbackType.KeyboardTap)
                    if (repeatable) {
                        currentTrigger()
                        val repeatJob = scope.launch {
                            delay(380L)
                            while (true) {
                                currentTrigger()
                                delay(55L)
                            }
                        }
                        try {
                            val up = waitForUpOrCancellation()
                            up?.consume()
                        } finally {
                            repeatJob.cancel()
                            isPressed = false
                        }
                    } else {
                        val up = waitForUpOrCancellation()
                        isPressed = false
                        if (up != null) {
                            up.consume()
                            currentTrigger()
                        }
                    }
                }
            }
            .padding(horizontal = 2.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = if (isPressed) pressedColor else containerColor,
            shape = RoundedCornerShape(7.dp),
            border = BorderStroke(0.6.dp, borderColor),
            tonalElevation = if (isPressed) 0.dp else 1.dp,
            modifier = Modifier.fillMaxSize()
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                content(contentColor)
            }
        }
    }
}

@Composable
private fun ShiftGlyph(state: BuiltinShiftState, tint: Color) {
    Canvas(modifier = Modifier.size(18.dp)) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.5f, h * 0.14f)
            lineTo(w * 0.88f, h * 0.52f)
            lineTo(w * 0.66f, h * 0.52f)
            lineTo(w * 0.66f, h * 0.80f)
            lineTo(w * 0.34f, h * 0.80f)
            lineTo(w * 0.34f, h * 0.52f)
            lineTo(w * 0.12f, h * 0.52f)
            close()
        }
        drawPath(
            path = path,
            color = tint,
            style = if (state == BuiltinShiftState.OFF) {
                Stroke(width = 1.7.dp.toPx(), join = StrokeJoin.Round)
            } else {
                Fill
            }
        )
        if (state == BuiltinShiftState.LOCKED) {
            drawLine(
                color = tint,
                start = Offset(w * 0.28f, h * 0.92f),
                end = Offset(w * 0.72f, h * 0.92f),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun BackspaceGlyph(tint: Color) {
    Canvas(modifier = Modifier.size(19.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.65.dp.toPx()
        val body = Path().apply {
            moveTo(w * 0.34f, h * 0.20f)
            lineTo(w * 0.90f, h * 0.20f)
            lineTo(w * 0.90f, h * 0.80f)
            lineTo(w * 0.34f, h * 0.80f)
            lineTo(w * 0.10f, h * 0.50f)
            close()
        }
        drawPath(path = body, color = tint, style = Stroke(width = stroke, join = StrokeJoin.Round))
        drawLine(
            color = tint,
            start = Offset(w * 0.48f, h * 0.37f),
            end = Offset(w * 0.72f, h * 0.63f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.72f, h * 0.37f),
            end = Offset(w * 0.48f, h * 0.63f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
    }
}

@Composable
private fun ReturnGlyph(tint: Color) {
    Canvas(modifier = Modifier.size(18.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.8.dp.toPx()
        val path = Path().apply {
            moveTo(w * 0.82f, h * 0.24f)
            lineTo(w * 0.82f, h * 0.60f)
            lineTo(w * 0.20f, h * 0.60f)
        }
        drawPath(path = path, color = tint, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val arrow = Path().apply {
            moveTo(w * 0.38f, h * 0.40f)
            lineTo(w * 0.18f, h * 0.60f)
            lineTo(w * 0.38f, h * 0.80f)
        }
        drawPath(path = arrow, color = tint, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
internal fun CompactKeyboardGlyph(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(20.dp)) {
        val stroke = 1.5.dp.toPx()
        val inset = stroke / 2f
        val innerW = size.width - stroke
        drawRoundRect(
            color = tint,
            topLeft = Offset(inset, size.height * 0.18f),
            size = Size(innerW, size.height * 0.64f),
            cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()),
            style = Stroke(width = stroke)
        )
        val dotW = innerW * 0.12f
        val dotH = 1.6.dp.toPx()
        for (i in 0 until 4) {
            val x = inset + innerW * (0.14f + i * 0.21f)
            drawRect(color = tint, topLeft = Offset(x, size.height * 0.36f), size = Size(dotW, dotH))
        }
        drawRect(
            color = tint,
            topLeft = Offset(inset + innerW * 0.24f, size.height * 0.60f),
            size = Size(innerW * 0.52f, dotH)
        )
    }
}
