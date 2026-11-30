package com.luxlunae.glk.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.luxlunae.fabularium.R
import com.luxlunae.fabularium.prefs.QuickCommandChip
import com.luxlunae.glk.GLKConstants
import com.luxlunae.glk.repository.GlkInputRequest
import com.luxlunae.glk.repository.GlkSessionStatus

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
@Composable
fun GlkInputDock(
    sessionStatus: GlkSessionStatus,
    activeInput: GlkInputRequest,
    commandDraftState: State<TextFieldValue>,
    onCommandDraftChange: (TextFieldValue) -> Unit,
    quickChips: List<QuickCommandChip>,
    commandHistory: List<String>,
    showHistoryControls: Boolean,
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
    onSubmitLine: (String, Int) -> Unit,
    onCycleHistoryPrevious: () -> Unit,
    onCycleHistoryNext: () -> Unit,
    onCustomizeChipsClick: () -> Unit,
    isCompactWidth: Boolean,
    isCompactHeight: Boolean
) {
    val draft by draftState
    var showHistoryMenu by remember { mutableStateOf(false) }
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    // In compact Phone Landscape while the IME is open, auto-collapse quick chips into a toggle pill
    // so story output remains legible above the keyboard.
    var userExpandedChipsInCompactIme by remember(imeVisible, isCompactHeight) {
        mutableStateOf(false)
    }
    val showChipRow = !(isCompactHeight && imeVisible) || userExpandedChipsInCompactIme
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(isLineReady, request.windowId, request.eventGeneration, shouldKeepFocus) {
        if (isLineReady && shouldKeepFocus) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    val submitAndRetainFocus: (String, Int) -> Unit = { text, terminator ->
        onUserActivated()
        runCatching { focusRequester.requestFocus() }
        if (isLineReady) {
            onSubmitLine(text, terminator)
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
                    vertical = if (isCompactHeight) 2.dp else 6.dp
                ),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isCompactHeight && imeVisible) {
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
                                submitAndRetainFocus(chip.command, 0)
                            } else {
                                onUserActivated()
                                runCatching { focusRequester.requestFocus() }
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
                    bottom = if (isCompactHeight) 6.dp else 10.dp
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
                    modifier = Modifier.size(48.dp)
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
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        Icons.Default.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.dock_next_cmd)
                    )
                }
            }

            OutlinedTextField(
                value = draft,
                onValueChange = onDraftChange,
                placeholder = { Text(stringResource(R.string.dock_command_hint)) },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = true,
                    imeAction = ImeAction.Send
                ),
                keyboardActions = KeyboardActions(
                    onSend = { submitAndRetainFocus(draft.text, 0) }
                ),
                trailingIcon = {
                    if (draft.text.isNotEmpty()) {
                        IconButton(onClick = {
                            onUserActivated()
                            runCatching { focusRequester.requestFocus() }
                            onDraftChange(TextFieldValue(""))
                        }) {
                            Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.dock_clear_input))
                        }
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester)
                    .onFocusChanged { state ->
                        if (state.isFocused) {
                            onUserActivated()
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

            FilledIconButton(
                onClick = { submitAndRetainFocus(draft.text, 0) },
                enabled = isLineReady,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.dock_send_command))
            }
        }
    }
}

@Composable
private fun CharInputDockContent(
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
                .padding(horizontal = 12.dp, vertical = 6.dp),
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
                // Sentinel BasicTextField captures Gboard/IME single keypresses and Backspace without requiring Enter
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
                        imeAction = ImeAction.Done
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
                        focusRequester.requestFocus()
                        keyboardController?.show()
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Keyboard")
                }
            }
        }

        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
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
