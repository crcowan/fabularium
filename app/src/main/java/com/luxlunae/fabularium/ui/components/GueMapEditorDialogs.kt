package com.luxlunae.fabularium.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.luxlunae.fabularium.play.GueEdgeFlags
import com.luxlunae.fabularium.play.GueMapDocument
import com.luxlunae.fabularium.play.GueMapEdge
import com.luxlunae.fabularium.play.GueMapEditor
import com.luxlunae.fabularium.play.GueMapPathfinder
import com.luxlunae.fabularium.play.GueMapRoom
import com.luxlunae.fabularium.play.GueRoomCorner
import java.util.Locale

enum class GueMapEditTool(val label: String) {
    SELECT("Edit"),
    MOVE("Move"),
    ADD_ROOM("+ Room"),
    LINK("Link")
}

private val COMPACT_QUICK_DIRECTIONS = listOf(
    GueRoomCorner.N,
    GueRoomCorner.S,
    GueRoomCorner.E,
    GueRoomCorner.W,
    GueRoomCorner.NE,
    GueRoomCorner.NW,
    GueRoomCorner.SE,
    GueRoomCorner.SW,
    GueRoomCorner.UP,
    GueRoomCorner.DOWN,
    GueRoomCorner.IN,
    GueRoomCorner.OUT
)

/**
 * Dialog for creating a brand-new standard `.gmp` map inside `GameData/<ifid>/maps/`.
 */
@Composable
fun GueMapNewMapDialog(
    defaultMapTitle: String,
    detectedStartRoom: String?,
    onConfirm: (mapTitle: String, seedRoomTitle: String?) -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember(defaultMapTitle) { mutableStateOf(defaultMapTitle) }
    var seedStartingRoom by remember(detectedStartRoom) { mutableStateOf(!detectedStartRoom.isNullOrBlank()) }
    var customStartRoom by remember(detectedStartRoom) { mutableStateOf(detectedStartRoom.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New GUEmap (.gmp)") },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Map title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Checkbox) { seedStartingRoom = !seedStartingRoom }
                ) {
                    Checkbox(
                        checked = seedStartingRoom,
                        onCheckedChange = null
                    )
                    Text(
                        text = "Add current room as starting node",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                if (seedStartingRoom) {
                    OutlinedTextField(
                        value = customStartRoom,
                        onValueChange = { customStartRoom = it },
                        label = { Text("Starting room name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val mapName = title.trim().ifBlank { "Custom Map" }
                    val startName = if (seedStartingRoom) customStartRoom.trim().ifBlank { "Start" } else null
                    onConfirm(mapName, startName)
                }
            ) {
                Text("Create")
            }
        }
    )
}

/**
 * Dialog for creating or editing a [GueMapRoom]'s multi-line title, notes, and border flag.
 */
@Composable
fun GueMapEditRoomDialog(
    dialogTitle: String,
    confirmLabel: String,
    isCorner: Boolean,
    initialName: String,
    initialNote: String,
    initialBorder: Boolean,
    onConfirm: (name: String, note: String, hasBorder: Boolean) -> Unit,
    onDeleteRoom: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    var note by remember(initialNote) { mutableStateOf(initialNote) }
    var hasBorder by remember(initialBorder) { mutableStateOf(initialBorder) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(dialogTitle) },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!isCorner) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Room name (up to 3 lines)") },
                        minLines = 1,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Checkbox) { hasBorder = !hasBorder }
                    ) {
                        Checkbox(
                            checked = hasBorder,
                            onCheckedChange = null
                        )
                        Text("Show room box border", style = MaterialTheme.typography.bodyMedium)
                    }
                } else {
                    Text(
                        text = "Corner bend waypoints guide connecting lines cleanly without creating a logical room.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Notes / items / puzzle hints") },
                    minLines = 2,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
                if (onDeleteRoom != null) {
                    TextButton(onClick = onDeleteRoom) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (isCorner) "Delete Corner Bend" else "Delete Room",
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name, note, hasBorder) }) {
                Text(confirmLabel)
            }
        }
    )
}

/**
 * Dialog for editing top-level map title and notes stored in the `.gmp` header record.
 */
@Composable
fun GueMapEditMetadataDialog(
    initialName: String,
    initialNote: String,
    onConfirm: (name: String, note: String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    var note by remember(initialNote) { mutableStateOf(initialNote) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Map Details") },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Map title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Map notes") },
                    minLines = 2,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name.ifBlank { "Untitled Map" }, note) }) {
                Text("Save")
            }
        }
    )
}

/**
 * Dialog for choosing exit direction and edge attributes (`ONE_WAY`, `OBSTRUCTED`) when connecting
 * two rooms or adding a stub exit (`UNEXPLORED` / `NO_EXIT`).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GueMapDirectionConnectDialog(
    dialogTitle: String,
    fromLabel: String,
    toLabel: String?,
    initialDirection: GueRoomCorner = GueRoomCorner.N,
    allowStubMode: Boolean = false,
    onConnectRooms: (dir: GueRoomCorner, oneWay: Boolean, obstructed: Boolean) -> Unit,
    onAddStub: ((dir: GueRoomCorner, stubFlag: Int) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    var selectedDir by remember(initialDirection) { mutableStateOf(initialDirection) }
    var oneWay by remember { mutableStateOf(false) }
    var obstructed by remember { mutableStateOf(false) }
    var isStubMode by remember(allowStubMode, toLabel) { mutableStateOf(allowStubMode && toLabel == null) }
    var stubType by remember { mutableStateOf(GueEdgeFlags.UNEXPLORED) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(dialogTitle) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (toLabel != null && !isStubMode) {
                        "From \"$fromLabel\" -> \"$toLabel\""
                    } else {
                        "Exit from \"$fromLabel\""
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )

                if (allowStubMode && toLabel == null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = stubType == GueEdgeFlags.UNEXPLORED,
                            onClick = {
                                isStubMode = true
                                stubType = GueEdgeFlags.UNEXPLORED
                            },
                            label = { Text("Unexplored (?)") }
                        )
                        FilterChip(
                            selected = stubType == GueEdgeFlags.NO_EXIT,
                            onClick = {
                                isStubMode = true
                                stubType = GueEdgeFlags.NO_EXIT
                            },
                            label = { Text("Blocked (|)") }
                        )
                    }
                }

                Text(
                    text = "Direction",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    GueMapEditor.ALL_DIRECTIONS.forEach { dir ->
                        FilterChip(
                            selected = selectedDir == dir,
                            onClick = { selectedDir = dir },
                            label = { Text(dir.displayLabel, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                if (!isStubMode) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = oneWay, onCheckedChange = { oneWay = it })
                        Text("One-way passage", style = MaterialTheme.typography.bodyMedium)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = obstructed, onCheckedChange = { obstructed = it })
                        Text("Obstructed / locked door (dashed)", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (isStubMode && onAddStub != null) {
                        onAddStub(selectedDir, stubType)
                    } else {
                        onConnectRooms(selectedDir, oneWay, obstructed)
                    }
                }
            ) {
                Text(if (isStubMode) "Add Marker" else "Connect")
            }
        }
    )
}

/**
 * Compact touch editor section displayed inside the bottom inspector when `Edit` mode is active.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GueMapRoomEditorSection(
    doc: GueMapDocument,
    roomIndex: Int,
    room: GueMapRoom,
    onOpenEditDialog: () -> Unit,
    onRequestDeleteRoom: () -> Unit,
    onQuickAddAdjacent: (GueRoomCorner) -> Unit,
    onStartLinkFromHere: () -> Unit,
    onOpenStubDialog: () -> Unit,
    onToggleEdgeOneWay: (edgeIdx: Int, newOneWay: Boolean) -> Unit,
    onToggleEdgeObstructed: (edgeIdx: Int, newObstructed: Boolean) -> Unit,
    onInsertEdgeCorner: (edgeIdx: Int) -> Unit,
    onDeleteEdge: (edgeIdx: Int) -> Unit
) {
    val connectedEdges = remember(doc, roomIndex) {
        doc.edges.withIndex().filter { (_, edge) ->
            edge.room1 == roomIndex || (!edge.hasNoTarget && edge.room2 == roomIndex)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Primary room edit & link buttons
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            OutlinedButton(onClick = onOpenEditDialog) {
                Icon(Icons.Default.Edit, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text(if (room.isCorner) "Note" else "Edit Room")
            }
            if (!room.isCorner) {
                OutlinedButton(onClick = onStartLinkFromHere) {
                    Text("Link…")
                }
                OutlinedButton(onClick = onOpenStubDialog) {
                    Text("+ ? / |")
                }
            }
            IconButton(
                onClick = onRequestDeleteRoom,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Delete room",
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }

        if (!room.isCorner) {
            Text(
                text = "Quick + Adjacent Room",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                COMPACT_QUICK_DIRECTIONS.forEach { dir ->
                    AssistChip(
                        onClick = { onQuickAddAdjacent(dir) },
                        leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                        label = { Text(dir.displayLabel, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
        }

        if (connectedEdges.isNotEmpty()) {
            HorizontalDivider()
            Text(
                text = "Connections (${connectedEdges.size})",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                connectedEdges.forEach { (edgeIdx, edge) ->
                    val label = describeEdgeForRoom(doc, edge, roomIndex)
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (!edge.hasNoTarget) {
                                FilterChip(
                                    selected = edge.isOneWay,
                                    onClick = { onToggleEdgeOneWay(edgeIdx, !edge.isOneWay) },
                                    label = { Text("1W", style = MaterialTheme.typography.labelSmall) }
                                )
                                FilterChip(
                                    selected = edge.isObstructed,
                                    onClick = { onToggleEdgeObstructed(edgeIdx, !edge.isObstructed) },
                                    label = { Text("Blk", style = MaterialTheme.typography.labelSmall) }
                                )
                                TextButton(onClick = { onInsertEdgeCorner(edgeIdx) }) {
                                    Text("+Bend", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            IconButton(
                                onClick = { onDeleteEdge(edgeIdx) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Delete connection"
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun describeEdgeForRoom(doc: GueMapDocument, edge: GueMapEdge, ownerIdx: Int): String {
    if (edge.hasNoTarget) {
        val marker = if (edge.isNoExit) "Blocked (|)" else "Unexplored (?)"
        return "${edge.effectiveDirection1.displayLabel}: $marker"
    }
    val isOutgoing = edge.room1 == ownerIdx
    val otherIdx = if (isOutgoing) edge.room2 else edge.room1
    val dirLabel = if (isOutgoing) edge.effectiveDirection1.displayLabel else edge.effectiveDirection2.displayLabel
    val otherRoom = doc.rooms.getOrNull(otherIdx)
    val targetLabel = when {
        otherRoom == null -> "Room #$otherIdx"
        otherRoom.isCorner -> "Corner #$otherIdx"
        otherRoom.singleLineTitle.isNotBlank() -> otherRoom.singleLineTitle
        else -> "Room #$otherIdx"
    }
    val dirArrow = when {
        edge.isOneWay && isOutgoing -> "->"
        edge.isOneWay -> "<-"
        else -> "<->"
    }
    return "$dirLabel $dirArrow $targetLabel"
}

/**
 * Read-only popup showing full room notes, hints, exits, stub clues, and route actions when
 * tapping a map node outside edit mode.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GueMapRoomDetailsDialog(
    doc: GueMapDocument,
    roomIndex: Int,
    room: GueMapRoom,
    isCurrentLocation: Boolean,
    isVisited: Boolean,
    hasSessionTracking: Boolean,
    exits: List<GueMapPathfinder.ExitLink>,
    plannedRoute: List<GueMapPathfinder.RouteStep>,
    autoWalkActive: Boolean,
    canStepFromHere: Boolean,
    onStepCommand: ((String) -> Unit)? = null,
    onAutoWalkRoute: ((List<GueMapPathfinder.RouteStep>) -> Unit)? = null,
    onCancelAutoWalk: (() -> Unit)? = null,
    onSetCurrentRoom: (() -> Unit)? = null,
    onInspectTargetRoom: (Int) -> Unit = {},
    onDismiss: () -> Unit
) {
    val stubEdges = remember(doc, roomIndex) {
        doc.edges.filter { it.room1 == roomIndex && it.hasNoTarget }
    }
    val displayTitle = room.titleLines.joinToString("\n").ifBlank {
        if (room.isCorner) "Corner Bend #$roomIndex" else "Room #$roomIndex"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(displayTitle)
                if (!room.isCorner && (isCurrentLocation || hasSessionTracking)) {
                    val statusLabel = when {
                        isCurrentLocation -> "Current location"
                        isVisited -> "Visited"
                        else -> "Not yet visited"
                    }
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isCurrentLocation) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Notes & Hints",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = room.note.trim().ifBlank { "No notes or hints recorded for this room." },
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (room.note.isNotBlank()) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }

                if (exits.isNotEmpty() && !room.isCorner) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Exits (${exits.size})",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            exits.forEach { exit ->
                                val targetName = doc.rooms.getOrNull(exit.toRoom)?.singleLineTitle
                                    ?.takeIf { it.isNotBlank() } ?: "Room #${exit.toRoom}"
                                val tag = when {
                                    exit.isObstructed -> " (blocked?)"
                                    else -> ""
                                }
                                val cmd = exit.direction.commandWord
                                AssistChip(
                                    onClick = {
                                        if (onStepCommand != null && canStepFromHere && cmd != null) {
                                            onStepCommand(cmd)
                                            onDismiss()
                                        } else {
                                            onInspectTargetRoom(exit.toRoom)
                                        }
                                    },
                                    label = {
                                        Text(
                                            text = "${exit.direction.displayLabel}: $targetName$tag",
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                )
                            }
                        }
                    }
                }

                if (stubEdges.isNotEmpty() && !room.isCorner) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Map Clues",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        stubEdges.forEach { edge ->
                            Text(
                                text = describeEdgeForRoom(doc, edge, roomIndex),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (!room.isCorner && !isCurrentLocation && plannedRoute.isNotEmpty()) {
                    HorizontalDivider()
                    val routeSummary = plannedRoute.joinToString(" -> ") {
                        it.direction.commandWord?.uppercase(Locale.ROOT) ?: "?"
                    }
                    Text(
                        text = "Route (${plannedRoute.size}): $routeSummary",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val firstCmd = plannedRoute.firstOrNull()?.command
                        if (onStepCommand != null && firstCmd != null) {
                            OutlinedButton(
                                onClick = {
                                    onStepCommand(firstCmd)
                                    onDismiss()
                                }
                            ) {
                                Text("Step: ${firstCmd.uppercase(Locale.ROOT)}")
                            }
                        }
                        if (autoWalkActive && onCancelAutoWalk != null) {
                            OutlinedButton(onClick = onCancelAutoWalk) {
                                Text("Stop Walk")
                            }
                        } else if (onAutoWalkRoute != null && plannedRoute.size > 1) {
                            OutlinedButton(
                                onClick = {
                                    onAutoWalkRoute(plannedRoute)
                                    onDismiss()
                                }
                            ) {
                                Text("Auto-Walk (${plannedRoute.size})")
                            }
                        }
                    }
                }

                if (doc.note.isNotBlank()) {
                    HorizontalDivider()
                    Text(
                        text = "Map Notes: ${doc.note.trim()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        dismissButton = {
            if (!room.isCorner && onSetCurrentRoom != null && !isCurrentLocation) {
                TextButton(
                    onClick = {
                        onSetCurrentRoom()
                        onDismiss()
                    }
                ) {
                    Text("You Are Here")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

/**
 * Dialog for saving a copy of a map (such as an edited downloaded `.gmp`) into the game's
 * writable `maps/` directory without modifying the original file.
 */
@Composable
fun GueMapSaveAsDialog(
    initialTitle: String,
    initialFileName: String,
    onConfirmSaveCopy: (mapTitle: String, fileName: String) -> Unit,
    onExportExternal: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    var title by remember(initialTitle) { mutableStateOf(initialTitle) }
    var fileName by remember(initialFileName) { mutableStateOf(initialFileName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save Map As") },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Saves a new writable copy in this game's maps folder so the original downloaded map stays untouched.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Map title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = fileName,
                    onValueChange = { fileName = it },
                    label = { Text("File name (.gmp)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (onExportExternal != null) {
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onExportExternal()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Export to external folder…")
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val cleanTitle = title.trim().ifBlank { "Custom Map" }
                    val cleanFile = fileName.trim().ifBlank { cleanTitle }
                    onConfirmSaveCopy(cleanTitle, cleanFile)
                }
            ) {
                Text("Save Copy")
            }
        }
    )
}
