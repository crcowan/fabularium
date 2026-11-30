package com.luxlunae.fabularium.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.luxlunae.fabularium.prefs.QuickCommandChip
import com.luxlunae.fabularium.prefs.QuickCommandChipDefaults

/**
 * Shared Material 3 dialog allowing users to add, delete, reorder, toggle auto-submit,
 * or reset the quick-action chips displayed above the keyboard bar.
 *
 * Uses a single outer vertical-scroll + IME-padded layout inside a width-constrained [Dialog]
 * so it remains operable even in compact Phone Landscape viewports when the soft keyboard is up.
 */
@Composable
fun QuickChipEditorDialog(
    currentChips: List<QuickCommandChip>,
    onSave: (List<QuickCommandChip>) -> Unit,
    onDismiss: () -> Unit
) {
    val editable = remember(currentChips) {
        mutableStateListOf<QuickCommandChip>().apply { addAll(currentChips) }
    }
    var newLabel by remember { mutableStateOf("") }
    var newCommand by remember { mutableStateOf("") }
    var newAutoSubmit by remember { mutableStateOf(true) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            val maxDialogH = (maxHeight * 0.92f).coerceAtLeast(240.dp)
            Surface(
                shape = RoundedCornerShape(20.dp),
                tonalElevation = 6.dp,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .heightIn(max = maxDialogH)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Customize Quick Chips",
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier
                            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 6.dp)
                            .semantics { heading() }
                    )

                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp)
                    ) {
                        Text(
                            text = "Tap a chip during gameplay to run a command or insert a prefix into the prompt.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))

                        editable.forEachIndexed { index, chip ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = chip.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "\"${chip.command}\" • ${if (chip.autoSubmit) "Auto-send" else "Insert text"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Checkbox(
                                    checked = chip.autoSubmit,
                                    onCheckedChange = { checked ->
                                        editable[index] = chip.copy(autoSubmit = checked)
                                    }
                                )
                                IconButton(
                                    enabled = index > 0,
                                    onClick = {
                                        val moved = editable.removeAt(index)
                                        editable.add(index - 1, moved)
                                    },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Move up")
                                }
                                IconButton(
                                    enabled = index < editable.lastIndex,
                                    onClick = {
                                        val moved = editable.removeAt(index)
                                        editable.add(index + 1, moved)
                                    },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Move down")
                                }
                                IconButton(
                                    enabled = editable.size > 1,
                                    onClick = { editable.removeAt(index) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "Remove chip")
                                }
                            }
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                        Text(
                            text = "Add chip",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = newLabel,
                                onValueChange = { newLabel = it },
                                label = { Text("Label") },
                                singleLine = true,
                                modifier = Modifier.weight(0.42f)
                            )
                            OutlinedTextField(
                                value = newCommand,
                                onValueChange = { newCommand = it },
                                label = { Text("Command") },
                                singleLine = true,
                                modifier = Modifier.weight(0.58f)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = newAutoSubmit,
                                    onCheckedChange = { newAutoSubmit = it }
                                )
                                Text("Auto-send on tap", style = MaterialTheme.typography.bodySmall)
                            }
                            TextButton(
                                enabled = newLabel.isNotBlank() && newCommand.isNotEmpty(),
                                onClick = {
                                    editable.add(
                                        QuickCommandChip(
                                            id = "custom_${System.currentTimeMillis()}",
                                            label = newLabel.trim(),
                                            command = newCommand,
                                            autoSubmit = newAutoSubmit
                                        )
                                    )
                                    newLabel = ""
                                    newCommand = ""
                                }
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null)
                                Text("Add")
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(top = 8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = {
                                editable.clear()
                                editable.addAll(QuickCommandChipDefaults.DEFAULT_CHIPS)
                            }
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null)
                            Text("Defaults")
                        }
                        Row {
                            TextButton(onClick = onDismiss) {
                                Text("Cancel")
                            }
                            TextButton(
                                onClick = {
                                    onSave(editable.toList())
                                    onDismiss()
                                }
                            ) {
                                Text("Save")
                            }
                        }
                    }
                }
            }
        }
    }
}
