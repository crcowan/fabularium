package com.luxlunae.glk.compose

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PlatformImeOptions
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.luxlunae.fabularium.R
import com.luxlunae.fabularium.prefs.QuickCommandChip
import com.luxlunae.glk.GLKConstants
import com.luxlunae.glk.repository.GlkInputRequest
import com.luxlunae.glk.repository.GlkSessionStatus
import kotlinx.coroutines.awaitCancellation

private const val CHAR_SENTINEL = " "

/**
 * Pure key-event delta parser used when capturing single characters via Android soft IMEs
 * inside a sentinel-seeded [BasicTextField].
 */
internal object CharInputImeDecoder {
    fun decodeDelta(newText: String, sentinel: String = CHAR_SENTINEL): Int? {
        if (newText.isEmpty()) {
            return GLKConstants.keycode_Delete
        }
        if (newText == sentinel) {
            return null
        }
        val stripped = if (newText.startsWith(sentinel) && newText.length > sentinel.length) {
            newText.substring(sentinel.length)
        } else if (newText.endsWith(sentinel) && newText.length > sentinel.length) {
            newText.substring(0, newText.length - sentinel.length)
        } else {
            newText
        }
        val cp = stripped.codePointAt(0)
        return when (cp) {
            '\n'.code, '\r'.code -> GLKConstants.keycode_Return
            else -> cp
        }
    }
}

private data class QuickCharKey(
    val label: String,
    val glkCode: Int
)

private val QUICK_CHAR_KEYS = listOf(
    QuickCharKey("Space", ' '.code),
    QuickCharKey("Enter", GLKConstants.keycode_Return),
    QuickCharKey("↑", GLKConstants.keycode_Up),
    QuickCharKey("↓", GLKConstants.keycode_Down),
    QuickCharKey("←", GLKConstants.keycode_Left),
    QuickCharKey("→", GLKConstants.keycode_Right),
    QuickCharKey("Y", 'y'.code),
    QuickCharKey("N", 'n'.code),
    QuickCharKey("Esc", GLKConstants.keycode_Escape),
    QuickCharKey("1", '1'.code),
    QuickCharKey("2", '2'.code),
    QuickCharKey("3", '3'.code),
    QuickCharKey("4", '4'.code)
)

/**
 * Docked bottom input container handling native Compose `TextField` command entry for
 * `evtype_LineInput`, customizable quick-action chips & history, and soft/hardware
 * `evtype_CharInput` without breaking menu-driven or press-any-key stories.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun GlkInputDock(
    sessionStatus: GlkSessionStatus,
    activeInput: GlkInputRequest,
    commandDraftState: State<TextFieldValue>,
    onCommandDraftChange: (TextFieldValue) -> Unit,
    quickChips: List<QuickCommandChip>,
    commandHistory: List<String>,
    showHistoryControls: Boolean,
    useBuiltinKeyboard: Boolean = true,
    glideTypingEnabled: Boolean = true,
    vocabContext: StoryVocabularyContext = StoryVocabularyContext(),
    builtinKeyboardVisible: Boolean = false,
    onBuiltinKeyboardVisibilityChange: (Boolean) -> Unit = {},
    onToggleKeyboardMode: (() -> Unit)? = null,
    onSubmitLine: (String, Int) -> Unit,
    onSubmitCharCode: (Int) -> Unit,
    onCycleHistoryPrevious: () -> Unit,
    onCycleHistoryNext: () -> Unit,
    onCustomizeChipsClick: () -> Unit,
    onReturnToLibrary: () -> Unit,
    isCompactWidth: Boolean = false,
    isCompactHeight: Boolean = false,
    modifier: Modifier = Modifier
) {
    var lastLineRequest by remember { mutableStateOf<GlkInputRequest.Line?>(null) }
    var userActivatedLineInput by remember { mutableStateOf(false) }
    val config = LocalConfiguration.current
    val hasHardwareKeyboard =
        config.keyboard != Configuration.KEYBOARD_NOKEYS &&
            config.hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO
    val textInputInterceptor = remember(useBuiltinKeyboard) {
        if (useBuiltinKeyboard) {
            PlatformTextInputInterceptor { _, _ -> awaitCancellation() }
        } else {
            PlatformTextInputInterceptor { request, nextHandler ->
                nextHandler.startInputMethod(request)
            }
        }
    }

    when (activeInput) {
        is GlkInputRequest.Line -> lastLineRequest = activeInput
        is GlkInputRequest.None -> {
            if (sessionStatus is GlkSessionStatus.Initializing ||
                sessionStatus is GlkSessionStatus.Exited ||
                sessionStatus is GlkSessionStatus.Error
            ) {
                lastLineRequest = null
            }
        }
        is GlkInputRequest.Char -> Unit
    }

    Surface(
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
    ) {
        val retainedLine = lastLineRequest
        val lineDockPair: Pair<GlkInputRequest.Line, Boolean>? = when (activeInput) {
            is GlkInputRequest.Line -> activeInput to true
            is GlkInputRequest.Char -> null
            is GlkInputRequest.None -> if (
                retainedLine != null &&
                (sessionStatus is GlkSessionStatus.Running ||
                    sessionStatus is GlkSessionStatus.WaitingForInput ||
                    sessionStatus is GlkSessionStatus.PromptingFile)
            ) {
                retainedLine to false
            } else {
                null
            }
        }
        InterceptPlatformTextInput(interceptor = textInputInterceptor) {
            when {
                lineDockPair != null -> {
                    LineInputDockContent(
                        request = lineDockPair.first,
                        isLineReady = lineDockPair.second,
                        shouldKeepFocus = userActivatedLineInput,
                        onUserActivated = { userActivatedLineInput = true },
                        draftState = commandDraftState,
                        onDraftChange = onCommandDraftChange,
                        quickChips = quickChips,
                        commandHistory = commandHistory,
                        showHistoryControls = showHistoryControls,
                        useBuiltinKeyboard = useBuiltinKeyboard,
                        glideTypingEnabled = glideTypingEnabled,
                        vocabContext = vocabContext,
                        builtinKeyboardVisible = builtinKeyboardVisible,
                        hasHardwareKeyboard = hasHardwareKeyboard,
                        onBuiltinKeyboardVisibilityChange = onBuiltinKeyboardVisibilityChange,
                        onToggleKeyboardMode = onToggleKeyboardMode,
                        onSubmitLine = onSubmitLine,
                        onCycleHistoryPrevious = onCycleHistoryPrevious,
                        onCycleHistoryNext = onCycleHistoryNext,
                        onCustomizeChipsClick = onCustomizeChipsClick,
                        isCompactWidth = isCompactWidth,
                        isCompactHeight = isCompactHeight
                    )
                }
                activeInput is GlkInputRequest.Char -> {
                    CharInputDockContent(
                        useBuiltinKeyboard = useBuiltinKeyboard,
                        builtinKeyboardVisible = builtinKeyboardVisible,
                        hasHardwareKeyboard = hasHardwareKeyboard,
                        onBuiltinKeyboardVisibilityChange = onBuiltinKeyboardVisibilityChange,
                        isCompactHeight = isCompactHeight,
                        onSubmitCharCode = onSubmitCharCode
                    )
                }
                else -> {
                    IdleFooterContent(
                        status = sessionStatus,
                        onReturnToLibrary = onReturnToLibrary
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LineInputDockContent(
    request: GlkInputRequest.Line,
    isLineReady: Boolean,
    shouldKeepFocus: Boolean,
    onUserActivated: () -> Unit,
    draftState: State<TextFieldValue>,
    onDraftChange: (TextFieldValue) -> Unit,
    quickChips: List<QuickCommandChip>,
    commandHistory: List<String>,
    showHistoryControls: Boolean,
    useBuiltinKeyboard: Boolean,
    glideTypingEnabled: Boolean,
    vocabContext: StoryVocabularyContext,
    builtinKeyboardVisible: Boolean,
    hasHardwareKeyboard: Boolean,
    onBuiltinKeyboardVisibilityChange: (Boolean) -> Unit,
    onToggleKeyboardMode: (() -> Unit)?,
    onSubmitLine: (String, Int) -> Unit,
    onCycleHistoryPrevious: () -> Unit,
    onCycleHistoryNext: () -> Unit,
    onCustomizeChipsClick: () -> Unit,
    isCompactWidth: Boolean,
    isCompactHeight: Boolean
) {
    val draft by draftState
    var showHistoryMenu by remember { mutableStateOf(false) }
    var fieldFocused by remember { mutableStateOf(false) }
    var glideSuggestion by remember { mutableStateOf<GlideWordSuggestion?>(null) }
    val activeGlideSuggestion = glideSuggestion?.takeIf { s ->
        s.wordRange.min >= 0 &&
            s.wordRange.max <= draft.text.length &&
            draft.text.substring(s.wordRange.min, s.wordRange.max) == s.selectedWord
    }
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val keyboardVisible = if (useBuiltinKeyboard) builtinKeyboardVisible else imeVisible
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val inputInteractionSource = remember { MutableInteractionSource() }
    // In compact Phone Landscape while a soft keyboard is open, auto-collapse quick chips into a
    // toggle pill so story output remains legible above the keyboard.
    var userExpandedChipsInCompactIme by remember(keyboardVisible, isCompactHeight) {
        mutableStateOf(false)
    }
    val showChipRow = !(isCompactHeight && keyboardVisible) || userExpandedChipsInCompactIme
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(inputInteractionSource, useBuiltinKeyboard, hasHardwareKeyboard) {
        inputInteractionSource.interactions.collect { interaction ->
            if (interaction is PressInteraction.Release && useBuiltinKeyboard && !hasHardwareKeyboard) {
                onUserActivated()
                onBuiltinKeyboardVisibilityChange(true)
            }
        }
    }

    LaunchedEffect(isLineReady, request.windowId, request.eventGeneration, shouldKeepFocus) {
        if (isLineReady && shouldKeepFocus) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    val submitAndRetainFocus: (String, Int) -> Unit = { text, terminator ->
        glideSuggestion = null
        onUserActivated()
        runCatching { focusRequester.requestFocus() }
        if (isLineReady) {
            onSubmitLine(text, terminator)
        }
    }

    val submitChipDirectly: (String) -> Unit = { command ->
        if (isLineReady) {
            onSubmitLine(command, 0)
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        if (!isLineReady) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
            )
        } else {
            HorizontalDivider()
        }
        if (showChipRow) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(
                    horizontal = 10.dp,
                    vertical = if (isCompactHeight || keyboardVisible) 2.dp else 4.dp
                ),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isCompactHeight && keyboardVisible) {
                    item(key = "_collapse_chips") {
                        SuggestionChip(
                            onClick = { userExpandedChipsInCompactIme = false },
                            label = { Text(stringResource(R.string.dock_hide_chips)) }
                        )
                    }
                }
                if (showHistoryControls && commandHistory.isNotEmpty()) {
                    item(key = "_history_menu") {
                        Box {
                            SuggestionChip(
                                onClick = { showHistoryMenu = true },
                                label = { Text(stringResource(R.string.dock_history_chip, commandHistory.size)) }
                            )
                            DropdownMenu(
                                expanded = showHistoryMenu,
                                onDismissRequest = { showHistoryMenu = false }
                            ) {
                                commandHistory.take(15).forEach { cmd ->
                                    DropdownMenuItem(
                                        text = { Text(cmd) },
                                        onClick = {
                                            showHistoryMenu = false
                                            onUserActivated()
                                            runCatching { focusRequester.requestFocus() }
                                            if (useBuiltinKeyboard && !hasHardwareKeyboard) {
                                                onBuiltinKeyboardVisibilityChange(true)
                                            }
                                            onDraftChange(
                                                TextFieldValue(
                                                    text = cmd,
                                                    selection = TextRange(cmd.length)
                                                )
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                items(quickChips, key = { it.id }) { chip ->
                    AssistChip(
                        onClick = {
                            if (chip.autoSubmit) {
                                submitChipDirectly(chip.command)
                            } else {
                                onUserActivated()
                                runCatching { focusRequester.requestFocus() }
                                if (useBuiltinKeyboard && !hasHardwareKeyboard) {
                                    onBuiltinKeyboardVisibilityChange(true)
                                }
                                val updated = if (draft.text.isEmpty() || draft.text.endsWith(" ")) {
                                    draft.text + chip.command
                                } else {
                                    draft.text + " " + chip.command
                                }
                                onDraftChange(
                                    TextFieldValue(
                                        text = updated,
                                        selection = TextRange(updated.length)
                                    )
                                )
                            }
                        },
                        label = { Text(chip.label) }
                    )
                }

                item(key = "_customize_chips") {
                    AssistChip(
                        onClick = onCustomizeChipsClick,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = stringResource(R.string.player_customize_chips),
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text("Chips") }
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 10.dp,
                    end = 10.dp,
                    top = if (showChipRow) 0.dp else 4.dp,
                    bottom = if (isCompactHeight || (useBuiltinKeyboard && builtinKeyboardVisible)) 4.dp else 8.dp
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (!showChipRow) {
                SuggestionChip(
                    onClick = { userExpandedChipsInCompactIme = true },
                    label = { Text(stringResource(R.string.dock_show_chips)) }
                )
            }
            if (!isCompactWidth && showHistoryControls && commandHistory.isNotEmpty()) {
                IconButton(
                    onClick = {
                        onUserActivated()
                        runCatching { focusRequester.requestFocus() }
                        onCycleHistoryPrevious()
                    },
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        Icons.Default.KeyboardArrowUp,
                        contentDescription = stringResource(R.string.dock_previous_cmd)
                    )
                }
                IconButton(
                    onClick = {
                        onUserActivated()
                        runCatching { focusRequester.requestFocus() }
                        onCycleHistoryNext()
                    },
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        Icons.Default.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.dock_next_cmd)
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(
                    width = if (fieldFocused) 1.5.dp else 1.dp,
                    color = if (fieldFocused) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    }
                ),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 42.dp)
            ) {
                BasicTextField(
                    value = draft,
                    onValueChange = onDraftChange,
                    singleLine = true,
                    interactionSource = inputInteractionSource,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = true,
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Send,
                        platformImeOptions = PlatformImeOptions(privateImeOptions = "nm")
                    ),
                    keyboardActions = KeyboardActions(
                        onSend = { submitAndRetainFocus(draft.text, 0) }
                    ),
                    decorationBox = { innerTextField ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = if (draft.text.isNotEmpty()) 4.dp else 14.dp)
                                .heightIn(min = 42.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (draft.text.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.dock_command_hint),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                                innerTextField()
                            }
                            if (draft.text.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        glideSuggestion = null
                                        onUserActivated()
                                        runCatching { focusRequester.requestFocus() }
                                        onDraftChange(TextFieldValue(""))
                                    },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Clear,
                                        contentDescription = stringResource(R.string.dock_clear_input),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .onFocusChanged { state ->
                            fieldFocused = state.isFocused
                            if (state.isFocused) {
                                onUserActivated()
                                if (useBuiltinKeyboard && !hasHardwareKeyboard) {
                                    onBuiltinKeyboardVisibilityChange(true)
                                }
                            }
                        }
                        .onPreviewKeyEvent { keyEvent ->
                            if (keyEvent.type != KeyEventType.KeyDown) {
                                return@onPreviewKeyEvent false
                            }
                            when (keyEvent.key) {
                                Key.DirectionUp -> {
                                    onCycleHistoryPrevious()
                                    true
                                }
                                Key.DirectionDown -> {
                                    onCycleHistoryNext()
                                    true
                                }
                                Key.Enter, Key.NumPadEnter -> {
                                    submitAndRetainFocus(draft.text, 0)
                                    true
                                }
                                Key.Escape -> {
                                    if (request.customTerminators.contains(GLKConstants.keycode_Escape)) {
                                        submitAndRetainFocus(draft.text, GLKConstants.keycode_Escape)
                                        true
                                    } else false
                                }
                                Key.Tab -> {
                                    if (request.customTerminators.contains(GLKConstants.keycode_Tab)) {
                                        submitAndRetainFocus(draft.text, GLKConstants.keycode_Tab)
                                        true
                                    } else false
                                }
                                else -> false
                            }
                        }
                )
            }

            val toggleKeyboardDesc = if (keyboardVisible) {
                stringResource(R.string.dock_hide_keyboard)
            } else {
                stringResource(R.string.dock_show_keyboard)
            }
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .semantics {
                        role = Role.Button
                        contentDescription = toggleKeyboardDesc
                    }
                    .combinedClickable(
                        onClick = {
                            if (useBuiltinKeyboard) {
                                if (builtinKeyboardVisible) {
                                    onBuiltinKeyboardVisibilityChange(false)
                                    focusManager.clearFocus()
                                } else {
                                    onUserActivated()
                                    runCatching { focusRequester.requestFocus() }
                                    onBuiltinKeyboardVisibilityChange(true)
                                }
                            } else {
                                if (imeVisible) {
                                    keyboardController?.hide()
                                } else {
                                    onUserActivated()
                                    runCatching { focusRequester.requestFocus() }
                                    keyboardController?.show()
                                }
                            }
                        },
                        onLongClick = { onToggleKeyboardMode?.invoke() }
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (keyboardVisible) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    CompactKeyboardGlyph(tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            FilledIconButton(
                onClick = { submitAndRetainFocus(draft.text, 0) },
                enabled = isLineReady,
                modifier = Modifier.size(44.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.dock_send_command))
            }
        }

        AnimatedVisibility(
            visible = useBuiltinKeyboard && builtinKeyboardVisible,
            enter = expandVertically(),
            exit = shrinkVertically()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(thickness = 0.5.dp)
                val precedingWord = remember(draft.text, draft.selection) {
                    BuiltinKeyboardTextOps.extractPrecedingWord(draft.text, draft.selection.min)
                }
                val effectiveVocabContext = remember(vocabContext, precedingWord) {
                    vocabContext.copy(precedingWord = precedingWord)
                }
                val tapPrefixInfo = remember(draft.text, draft.selection) {
                    BuiltinKeyboardTextOps.extractCurrentWordPrefix(draft.text, draft.selection.min)
                }
                val tapPrecedingWord = remember(draft.text, tapPrefixInfo) {
                    if (tapPrefixInfo != null) {
                        BuiltinKeyboardTextOps.extractPrecedingWord(draft.text, tapPrefixInfo.first.min)
                    } else {
                        precedingWord
                    }
                }
                val tapVocabContext = remember(vocabContext, tapPrecedingWord) {
                    vocabContext.copy(precedingWord = tapPrecedingWord)
                }
                BuiltinIfKeyboard(
                    onInsertText = { insertion ->
                        glideSuggestion = null
                        onDraftChange(BuiltinKeyboardTextOps.insertText(draftState.value, insertion))
                    },
                    onBackspace = {
                        glideSuggestion = null
                        onDraftChange(BuiltinKeyboardTextOps.backspace(draftState.value))
                    },
                    onSubmit = {
                        glideSuggestion = null
                        submitAndRetainFocus(draftState.value.text, 0)
                    },
                    isCompactHeight = isCompactHeight,
                    glideEnabled = glideTypingEnabled,
                    isCharMode = false,
                    vocabContext = effectiveVocabContext,
                    activeSuggestion = activeGlideSuggestion,
                    activeWordPrefix = tapPrefixInfo?.second,
                    tapVocabContext = tapVocabContext,
                    onCommitGlide = { bestWord, candidates ->
                        val (updatedVal, range) = BuiltinKeyboardTextOps.insertGlidedWord(
                            draftState.value,
                            bestWord
                        )
                        onDraftChange(updatedVal)
                        glideSuggestion = GlideWordSuggestion(
                            wordRange = range,
                            selectedWord = bestWord,
                            candidates = candidates
                        )
                    },
                    onSelectAlternative = { replacement ->
                        val currentSuggestion = activeGlideSuggestion
                        if (currentSuggestion != null && replacement != currentSuggestion.selectedWord) {
                            val (updatedVal, nextRange) = BuiltinKeyboardTextOps.replaceRange(
                                current = draftState.value,
                                range = currentSuggestion.wordRange,
                                replacement = replacement
                            )
                            onDraftChange(updatedVal)
                            glideSuggestion = currentSuggestion.copy(
                                wordRange = nextRange,
                                selectedWord = replacement
                            )
                        }
                    },
                    onSelectTapCompletion = { completion ->
                        val livePrefix = BuiltinKeyboardTextOps.extractCurrentWordPrefix(
                            draftState.value.text,
                            draftState.value.selection.min
                        )
                        if (livePrefix != null) {
                            val (updatedVal, _) = BuiltinKeyboardTextOps.replaceRange(
                                current = draftState.value,
                                range = livePrefix.first,
                                replacement = completion
                            )
                            onDraftChange(updatedVal)
                        }
                        glideSuggestion = null
                    },
                    onInsertHintWord = { hint ->
                        glideSuggestion = null
                        val (updatedVal, _) = BuiltinKeyboardTextOps.insertGlidedWord(
                            draftState.value,
                            hint
                        )
                        onDraftChange(updatedVal)
                    }
                )
            }
        }
    }
}

@Composable
private fun CharInputDockContent(
    useBuiltinKeyboard: Boolean,
    builtinKeyboardVisible: Boolean,
    hasHardwareKeyboard: Boolean,
    onBuiltinKeyboardVisibilityChange: (Boolean) -> Unit,
    isCompactHeight: Boolean,
    onSubmitCharCode: (Int) -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    var sentinelField by remember {
        mutableStateOf(
            TextFieldValue(CHAR_SENTINEL, selection = TextRange(CHAR_SENTINEL.length))
        )
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        HorizontalDivider()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Key input active — tap a key, story, or type any character",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f)
            )
            Box(contentAlignment = Alignment.Center) {
                // Sentinel BasicTextField captures hardware or system IME single keypresses without requiring Enter
                BasicTextField(
                    value = sentinelField,
                    onValueChange = { updated ->
                        val glkCode = CharInputImeDecoder.decodeDelta(updated.text)
                        sentinelField = TextFieldValue(
                            CHAR_SENTINEL,
                            selection = TextRange(CHAR_SENTINEL.length)
                        )
                        if (glkCode != null) {
                            onSubmitCharCode(glkCode)
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Ascii,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Done,
                        platformImeOptions = PlatformImeOptions(privateImeOptions = "nm")
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { onSubmitCharCode(GLKConstants.keycode_Return) }
                    ),
                    modifier = Modifier
                        .size(1.dp)
                        .alpha(0f)
                        .focusRequester(focusRequester)
                        .onPreviewKeyEvent { keyEvent ->
                            val mapped = when (keyEvent.key) {
                                Key.DirectionUp -> GLKConstants.keycode_Up
                                Key.DirectionDown -> GLKConstants.keycode_Down
                                Key.DirectionLeft -> GLKConstants.keycode_Left
                                Key.DirectionRight -> GLKConstants.keycode_Right
                                Key.Enter, Key.NumPadEnter -> GLKConstants.keycode_Return
                                Key.Escape -> GLKConstants.keycode_Escape
                                Key.Backspace -> GLKConstants.keycode_Delete
                                Key.Tab -> GLKConstants.keycode_Tab
                                Key.PageUp -> GLKConstants.keycode_PageUp
                                Key.PageDown -> GLKConstants.keycode_PageDown
                                else -> null
                            } ?: return@onPreviewKeyEvent false
                            when (keyEvent.type) {
                                KeyEventType.KeyDown -> {
                                    onSubmitCharCode(mapped)
                                    true
                                }
                                // Consume paired KeyUp so GLKActivity.dispatchKeyEvent cannot double-dispatch.
                                KeyEventType.KeyUp -> true
                                else -> false
                            }
                        }
                )
                FilledTonalButton(
                    onClick = {
                        if (useBuiltinKeyboard && !hasHardwareKeyboard) {
                            onBuiltinKeyboardVisibilityChange(!builtinKeyboardVisible)
                        } else {
                            focusRequester.requestFocus()
                            keyboardController?.show()
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.heightIn(min = 42.dp)
                ) {
                    Text(if (useBuiltinKeyboard && builtinKeyboardVisible) "Hide keys" else "Keyboard")
                }
            }
        }

        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = if (useBuiltinKeyboard && builtinKeyboardVisible) 4.dp else 8.dp),
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(QUICK_CHAR_KEYS, key = { it.label }) { item ->
                AssistChip(
                    onClick = { onSubmitCharCode(item.glkCode) },
                    label = { Text(item.label) }
                )
            }
        }

        AnimatedVisibility(
            visible = useBuiltinKeyboard && builtinKeyboardVisible,
            enter = expandVertically(),
            exit = shrinkVertically()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(thickness = 0.5.dp)
                BuiltinIfKeyboard(
                    onInsertText = { ch ->
                        if (ch.isNotEmpty()) {
                            onSubmitCharCode(ch.codePointAt(0))
                        }
                    },
                    onBackspace = { onSubmitCharCode(GLKConstants.keycode_Delete) },
                    onSubmit = { onSubmitCharCode(GLKConstants.keycode_Return) },
                    isCompactHeight = isCompactHeight,
                    glideEnabled = false,
                    isCharMode = true
                )
            }
        }
    }
}

@Composable
private fun IdleFooterContent(
    status: GlkSessionStatus,
    onReturnToLibrary: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        when (status) {
            is GlkSessionStatus.Initializing,
            is GlkSessionStatus.Running -> {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(
                    text = if (status is GlkSessionStatus.Initializing) "Starting interpreter…" else "Processing turn…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
            is GlkSessionStatus.PromptingFile -> {
                Text(
                    text = "Select save or data file…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
            is GlkSessionStatus.WaitingForInput -> Unit
            is GlkSessionStatus.Exited -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Session ended",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Button(onClick = onReturnToLibrary) {
                        Text("Return to Library")
                    }
                }
            }
            is GlkSessionStatus.Error -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = status.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = onReturnToLibrary) {
                        Text("Close")
                    }
                }
            }
        }
    }
}
