package com.luxlunae.fabularium.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import com.luxlunae.fabularium.R
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.luxlunae.fabularium.play.GueEdgeFlags
import com.luxlunae.fabularium.play.GueMapCodec
import com.luxlunae.fabularium.play.GueMapDocument
import com.luxlunae.fabularium.play.GueMapEdge
import com.luxlunae.fabularium.play.GueMapEditor
import com.luxlunae.fabularium.play.GueMapFogHelper
import com.luxlunae.fabularium.play.GueMapPathfinder
import com.luxlunae.fabularium.play.GueMapRoom
import com.luxlunae.fabularium.play.GueMapSessionStore
import com.luxlunae.fabularium.play.GueRoomCorner
import com.luxlunae.fabularium.play.GueRoomFlags
import com.luxlunae.fabularium.play.LocalGameDoc
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private object GueMapGeom {
    // GUEmap logical grid ratio is gridX=120 : gridY=72 (1.0 : 0.6)
    const val CELL_W_DP = 28f
    const val CELL_H_DP = 28f * 0.6f // 16.8dp -> room box (3x3) = 84dp x 50.4dp

    fun roomBoundsPx(room: GueMapRoom, cellWPx: Float, cellHPx: Float): Rect = Rect(
        left = room.leftGrid * cellWPx,
        top = room.topGrid * cellHPx,
        right = room.rightGrid * cellWPx,
        bottom = room.bottomGrid * cellHPx
    )

    fun anchorOffsetPx(room: GueMapRoom, corner: GueRoomCorner, cellWPx: Float, cellHPx: Float): Offset {
        val dxGrid = when (corner) {
            GueRoomCorner.N, GueRoomCorner.S -> 1.5f
            GueRoomCorner.E, GueRoomCorner.NE, GueRoomCorner.SE -> 3.0f
            GueRoomCorner.W, GueRoomCorner.NW, GueRoomCorner.SW -> 0.0f
            GueRoomCorner.NNE, GueRoomCorner.SSE -> 2.25f
            GueRoomCorner.NNW, GueRoomCorner.SSW -> 0.75f
            GueRoomCorner.CORNER -> 0.5f
            else -> 1.5f
        }
        // GUEmap cornerYOffset is height above bottom edge in Y-up space, so subtract from bottomGrid.
        val dyFromBottomGrid = when (corner) {
            GueRoomCorner.N, GueRoomCorner.NE, GueRoomCorner.NW,
            GueRoomCorner.NNE, GueRoomCorner.NNW -> 3.0f
            GueRoomCorner.E, GueRoomCorner.W -> 1.5f
            GueRoomCorner.S, GueRoomCorner.SE, GueRoomCorner.SW,
            GueRoomCorner.SSE, GueRoomCorner.SSW -> 0.0f
            GueRoomCorner.CORNER -> 0.5f
            else -> 1.5f
        }
        return Offset(
            x = (room.leftGrid + dxGrid) * cellWPx,
            y = (room.bottomGrid - dyFromBottomGrid) * cellHPx
        )
    }

    fun stubDeltaPx(corner: GueRoomCorner, cellWPx: Float, cellHPx: Float): Offset {
        val dx = when (corner) {
            GueRoomCorner.E, GueRoomCorner.NE, GueRoomCorner.SE -> 0.55f
            GueRoomCorner.W, GueRoomCorner.NW, GueRoomCorner.SW -> -0.55f
            else -> 0f
        }
        val dy = when (corner) {
            GueRoomCorner.N, GueRoomCorner.NE, GueRoomCorner.NW, GueRoomCorner.NNE, GueRoomCorner.NNW -> -0.55f
            GueRoomCorner.S, GueRoomCorner.SE, GueRoomCorner.SW, GueRoomCorner.SSE, GueRoomCorner.SSW -> 0.55f
            else -> 0f
        }
        return Offset(dx * cellWPx, dy * cellHPx)
    }

    fun edgeEndpointsPx(
        doc: GueMapDocument,
        edge: GueMapEdge,
        cellWPx: Float,
        cellHPx: Float
    ): Pair<Offset, Offset>? {
        val r1 = doc.rooms.getOrNull(edge.room1) ?: return null
        val start = anchorOffsetPx(r1, edge.end1, cellWPx, cellHPx)
        val end = if (edge.hasNoTarget) {
            start + stubDeltaPx(edge.end1, cellWPx, cellHPx)
        } else {
            val r2 = doc.rooms.getOrNull(edge.room2) ?: return null
            anchorOffsetPx(r2, edge.end2, cellWPx, cellHPx)
        }
        return start to end
    }

    fun hitTestRoom(
        doc: GueMapDocument,
        worldPos: Offset,
        cellWPx: Float,
        cellHPx: Float,
        tolerancePx: Float,
        visibleRooms: Set<Int>? = null
    ): Int? {
        // Prefer normal rooms over bend corners when overlapping within tap slop.
        for ((idx, room) in doc.rooms.withIndex()) {
            if (visibleRooms != null && idx !in visibleRooms) continue
            if (room.isCorner) continue
            val r = roomBoundsPx(room, cellWPx, cellHPx).inflate(tolerancePx)
            if (r.contains(worldPos)) return idx
        }
        for ((idx, room) in doc.rooms.withIndex()) {
            if (visibleRooms != null && idx !in visibleRooms) continue
            if (!room.isCorner) continue
            val r = roomBoundsPx(room, cellWPx, cellHPx).inflate(tolerancePx)
            if (r.contains(worldPos)) return idx
        }
        return null
    }

    fun computeDocumentBoundsPx(
        doc: GueMapDocument,
        cellWPx: Float,
        cellHPx: Float,
        visibleRooms: Set<Int>? = null
    ): Rect {
        val indices = if (visibleRooms != null && visibleRooms.isNotEmpty()) {
            visibleRooms
        } else {
            doc.rooms.indices
        }
        if (doc.rooms.isEmpty()) return Rect(0f, 0f, cellWPx * 12f, cellHPx * 12f)
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        for (idx in indices) {
            val room = doc.rooms.getOrNull(idx) ?: continue
            val r = roomBoundsPx(room, cellWPx, cellHPx)
            if (r.left < minX) minX = r.left
            if (r.top < minY) minY = r.top
            if (r.right > maxX) maxX = r.right
            if (r.bottom > maxY) maxY = r.bottom
        }
        if (!minX.isFinite()) return Rect(0f, 0f, cellWPx * 12f, cellHPx * 12f)
        return Rect(minX, minY, maxX, maxY).inflate(cellWPx * 1.5f)
    }
}

/**
 * Interactive Compose viewer for any GUEmap [GueMapDocument] or `.gmp` file, used both by the
 * document reader (`InAppDocViewerDialog`) and the live in-game mapper panel.
 */
@Composable
fun FileGueMapViewer(
    file: File,
    modifier: Modifier = Modifier
) {
    val loadResult by produceState<Result<GueMapDocument>?>(initialValue = null, file.absolutePath) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                file.inputStream().use { GueMapCodec.read(it) }
            }
        }
    }

    when (val res = loadResult) {
        null -> {
            Box(modifier = modifier, contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        else -> {
            val doc = res.getOrNull()
            if (doc == null) {
                Box(
                    modifier = modifier.padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Could not open GUEmap file: ${res.exceptionOrNull()?.message ?: "Invalid format"}",
                        color = MaterialTheme.colorScheme.error
                    )
                }
            } else {
                var selectedRoom by remember(file.absolutePath) { mutableStateOf<Int?>(null) }
                GueMapExplorerPane(
                    doc = doc,
                    selectedRoomIndex = selectedRoom,
                    onSelectRoom = { selectedRoom = it },
                    modifier = modifier
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GueMapExplorerPane(
    doc: GueMapDocument,
    selectedRoomIndex: Int?,
    onSelectRoom: (Int?) -> Unit,
    modifier: Modifier = Modifier,
    mapSessionKey: String = doc.name,
    currentRoomIndex: Int? = null,
    visitedRooms: Set<Int> = emptySet(),
    showFullMap: Boolean = true,
    onToggleShowFullMap: (() -> Unit)? = null,
    plannedRoute: List<GueMapPathfinder.RouteStep> = emptyList(),
    onSetCurrentRoom: ((Int) -> Unit)? = null,
    onStepCommand: ((String) -> Unit)? = null,
    onAutoWalkRoute: ((List<GueMapPathfinder.RouteStep>) -> Unit)? = null,
    autoWalkActive: Boolean = false,
    onCancelAutoWalk: (() -> Unit)? = null,
    editMode: Boolean = false,
    autoMapEnabled: Boolean = false,
    canUndoEdit: Boolean = false,
    onToggleAutoMap: (() -> Unit)? = null,
    onUndoEdit: (() -> Unit)? = null,
    onSaveAsClicked: (() -> Unit)? = null,
    onMutateDocument: ((newDoc: GueMapDocument, nextSelectedRoom: Int?, nextCurrentRoom: Int?, nextVisitedRooms: Set<Int>?) -> Unit)? = null,
    defaultNewRoomTitle: String? = null,
    headerExtra: (@Composable () -> Unit)? = null
) {
    val density = LocalDensity.current
    val cellWPx = with(density) { GueMapGeom.CELL_W_DP.dp.toPx() }
    val cellHPx = with(density) { GueMapGeom.CELL_H_DP.dp.toPx() }
    val canMutate = editMode && onMutateDocument != null

    val visitedGraph = remember(doc, visitedRooms, currentRoomIndex, showFullMap) {
        if (showFullMap) {
            null
        } else {
            val known = visitedRooms + setOfNotNull(currentRoomIndex)
            GueMapFogHelper.computeVisibleGraph(doc, known)
        }
    }
    val visibleRoomSet: Set<Int>? = visitedGraph?.visibleRooms
    val visibleEdgeSet: Set<Int>? = visitedGraph?.visibleEdgeIndices

    var showSearch by remember(mapSessionKey) { mutableStateOf(false) }
    var searchQuery by remember(mapSessionKey) { mutableStateOf("") }

    var editTool by remember(mapSessionKey) { mutableStateOf(GueMapEditTool.SELECT) }
    var linkSourceRoom by remember(mapSessionKey) { mutableStateOf<Int?>(null) }
    var editingRoomIdx by remember { mutableStateOf<Int?>(null) }
    var inspectingRoomIdx by remember(mapSessionKey) { mutableStateOf<Int?>(null) }
    LaunchedEffect(canMutate, editTool) {
        if (!canMutate) {
            editingRoomIdx = null
            linkSourceRoom = null
            editTool = GueMapEditTool.SELECT
        } else {
            inspectingRoomIdx = null
            if (editTool != GueMapEditTool.LINK) {
                linkSourceRoom = null
            }
        }
    }

    // Active editor dialogs
    var pendingAddAtGrid by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var pendingQuickAddDir by remember { mutableStateOf<Pair<Int, GueRoomCorner>?>(null) }
    var showEditMapInfo by remember { mutableStateOf(false) }
    var pendingConnectPair by remember { mutableStateOf<Triple<Int, Int?, GueRoomCorner>?>(null) }
    var pendingDeleteConfirmIdx by remember { mutableStateOf<Int?>(null) }

    var scale by remember(mapSessionKey) { mutableFloatStateOf(1f) }
    var pan by remember(mapSessionKey) { mutableStateOf(Offset.Zero) }
    var hasInitialFit by remember(mapSessionKey) { mutableStateOf(false) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }

    val searchMatches = remember(doc, searchQuery, visibleRoomSet) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) {
            emptyList()
        } else {
            doc.rooms.withIndex().filter { (idx, r) ->
                (visibleRoomSet == null || idx in visibleRoomSet) &&
                    !r.isCorner &&
                    (r.name.lowercase(Locale.ROOT).contains(q) || r.note.lowercase(Locale.ROOT).contains(q))
            }.map { it.index }
        }
    }

    val fitToViewport: () -> Unit = {
        if (viewportSize.width > 0 && viewportSize.height > 0) {
            val bounds = GueMapGeom.computeDocumentBoundsPx(doc, cellWPx, cellHPx, visibleRoomSet)
            val fitScale = min(
                viewportSize.width / bounds.width.coerceAtLeast(1f),
                viewportSize.height / bounds.height.coerceAtLeast(1f)
            ).coerceIn(0.10f, 1.8f)
            scale = fitScale
            pan = Offset(
                x = viewportSize.width / 2f - bounds.center.x * fitScale,
                y = viewportSize.height / 2f - bounds.center.y * fitScale
            )
            hasInitialFit = true
        }
    }

    val centerOnRoom: (Int) -> Unit = { idx ->
        val room = doc.rooms.getOrNull(idx)
        if (room != null && viewportSize.width > 0 && viewportSize.height > 0) {
            val roomCenter = GueMapGeom.roomBoundsPx(room, cellWPx, cellHPx).center
            if (scale < 0.75f) scale = 1.0f
            pan = Offset(
                x = viewportSize.width / 2f - roomCenter.x * scale,
                y = viewportSize.height / 2f - roomCenter.y * scale
            )
        }
    }

    var lastCenteredRoom by remember(mapSessionKey) { mutableStateOf<Int?>(null) }

    LaunchedEffect(mapSessionKey, viewportSize) {
        if (!hasInitialFit && viewportSize.width > 0 && viewportSize.height > 0) {
            val anchor = currentRoomIndex
            if (anchor != null && anchor in doc.rooms.indices) {
                scale = 1.0f
                centerOnRoom(anchor)
                lastCenteredRoom = anchor
                hasInitialFit = true
            } else {
                fitToViewport()
            }
        }
    }

    // Re-frame cleanly when user toggles between Only Visited and Full Map
    LaunchedEffect(showFullMap) {
        if (!hasInitialFit || viewportSize.width <= 0 || viewportSize.height <= 0) return@LaunchedEffect
        val cur = currentRoomIndex
        if (showFullMap || cur == null) {
            fitToViewport()
        } else {
            scale = 1.0f
            centerOnRoom(cur)
        }
    }

    // Center smoothly on initial anchor or when current room moves near the viewport edge.
    LaunchedEffect(currentRoomIndex, viewportSize) {
        val idx = currentRoomIndex ?: return@LaunchedEffect
        val room = doc.rooms.getOrNull(idx) ?: return@LaunchedEffect
        if (viewportSize.width <= 0 || viewportSize.height <= 0) return@LaunchedEffect
        if (lastCenteredRoom == null) {
            centerOnRoom(idx)
            lastCenteredRoom = idx
            return@LaunchedEffect
        }
        val centerPx = GueMapGeom.roomBoundsPx(room, cellWPx, cellHPx).center
        val screenPt = centerPx * scale + pan
        val marginX = viewportSize.width * 0.16f
        val marginY = viewportSize.height * 0.16f
        if (screenPt.x < marginX || screenPt.x > viewportSize.width - marginX ||
            screenPt.y < marginY || screenPt.y > viewportSize.height - marginY
        ) {
            centerOnRoom(idx)
        }
        lastCenteredRoom = idx
    }

    Column(modifier = modifier.clipToBounds()) {
        headerExtra?.invoke()

        // Map title + compact zoom/search toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = doc.name.ifBlank { "Untitled Map" },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val nonCornerCount = remember(doc) { doc.rooms.count { !it.isCorner } }
                val visitedNonCornerCount = remember(doc, visibleRoomSet) {
                    visibleRoomSet?.count { idx -> doc.rooms.getOrNull(idx)?.isCorner == false } ?: nonCornerCount
                }
                val subtitleText = if (showFullMap) {
                    "$nonCornerCount rooms • ${doc.edges.size} links"
                } else {
                    "$visitedNonCornerCount / $nonCornerCount visited"
                }
                Text(
                    text = subtitleText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                val zoomOutDesc = stringResource(R.string.map_zoom_out)
                val fitDesc = stringResource(R.string.map_fit_screen)
                val zoomInDesc = stringResource(R.string.map_zoom_in)
                TextButton(
                    onClick = {
                        val old = scale
                        val newScale = (old / 1.25f).coerceIn(0.15f, 4.5f)
                        if (viewportSize.width > 0) {
                            val c = Offset(viewportSize.width / 2f, viewportSize.height / 2f)
                            pan = c - (c - pan) * (newScale / old)
                        }
                        scale = newScale
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier
                        .defaultMinSize(minWidth = 44.dp, minHeight = 48.dp)
                        .semantics { contentDescription = zoomOutDesc }
                ) { Text("−") }
                TextButton(
                    onClick = fitToViewport,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier
                        .defaultMinSize(minWidth = 44.dp, minHeight = 48.dp)
                        .semantics { contentDescription = fitDesc }
                ) { Text("Fit") }
                TextButton(
                    onClick = {
                        val old = scale
                        val newScale = (old * 1.25f).coerceIn(0.15f, 4.5f)
                        if (viewportSize.width > 0) {
                            val c = Offset(viewportSize.width / 2f, viewportSize.height / 2f)
                            pan = c - (c - pan) * (newScale / old)
                        }
                        scale = newScale
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier
                        .defaultMinSize(minWidth = 44.dp, minHeight = 48.dp)
                        .semantics { contentDescription = zoomInDesc }
                ) { Text("+") }
                if (currentRoomIndex != null) {
                    IconButton(
                        onClick = {
                            onSelectRoom(currentRoomIndex)
                            centerOnRoom(currentRoomIndex)
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            Icons.Default.Place,
                            contentDescription = stringResource(R.string.map_center_room)
                        )
                    }
                }
                IconButton(
                    onClick = { showSearch = !showSearch },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = if (showSearch) Icons.Default.Close else Icons.Default.Search,
                        contentDescription = stringResource(R.string.map_search_rooms)
                    )
                }
            }
        }

        // Touch Map Editor Toolbar
        if (canMutate) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    GueMapEditTool.entries.forEach { tool ->
                        FilterChip(
                            selected = editTool == tool,
                            onClick = { editTool = tool },
                            label = { Text(tool.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                    if (onToggleAutoMap != null) {
                        FilterChip(
                            selected = autoMapEnabled,
                            onClick = onToggleAutoMap,
                            leadingIcon = if (autoMapEnabled) {
                                { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp)) }
                            } else null,
                            label = { Text("Auto-Map", style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                    if (onUndoEdit != null) {
                        TextButton(onClick = onUndoEdit, enabled = canUndoEdit) {
                            Text("Undo", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    TextButton(onClick = { showEditMapInfo = true }) {
                        Text("Map Info", style = MaterialTheme.typography.labelSmall)
                    }
                    if (onSaveAsClicked != null) {
                        TextButton(onClick = onSaveAsClicked) {
                            Text("Save As", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                val toolHint = when (editTool) {
                    GueMapEditTool.SELECT -> "Tap any node to edit name & notes, or long-press & drag to move."
                    GueMapEditTool.MOVE -> "Drag any room or bend node to snap it to the grid."
                    GueMapEditTool.ADD_ROOM -> "Tap anywhere on the grid to place a new room."
                    GueMapEditTool.LINK -> {
                        val srcName = linkSourceRoom?.let { idx ->
                            doc.rooms.getOrNull(idx)?.singleLineTitle?.ifBlank { "Room #$idx" }
                        }
                        if (srcName != null) {
                            "Link from \"$srcName\": now tap the destination room."
                        } else {
                            "Tap source room, then tap destination room to connect."
                        }
                    }
                }
                Text(
                    text = toolHint,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (showSearch) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search rooms or notes…") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (searchQuery.isNotBlank()) {
                    if (searchMatches.isEmpty()) {
                        Text(
                            text = "No matching rooms.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            searchMatches.take(15).forEach { idx ->
                                val label = doc.rooms[idx].singleLineTitle.ifBlank { "Room #$idx" }
                                AssistChip(
                                    onClick = {
                                        onSelectRoom(idx)
                                        centerOnRoom(idx)
                                    },
                                    label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                )
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider()

        // Interactive Pan / Pinch-Zoom / Touch-Edit Map Canvas
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds()
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
        ) {
            val wPx = with(density) { maxWidth.toPx() }.roundToInt()
            val hPx = with(density) { maxHeight.toPx() }.roundToInt()
            LaunchedEffect(wPx, hPx) {
                viewportSize = IntSize(wPx, hPx)
            }

            val showEmptyMapPrompt = doc.rooms.isEmpty() && !(canMutate && editTool == GueMapEditTool.ADD_ROOM)
            val showFogEmptyPrompt = !doc.rooms.isEmpty() && visibleRoomSet != null && visibleRoomSet.isEmpty() &&
                !(canMutate && editTool == GueMapEditTool.ADD_ROOM)

            when {
                showEmptyMapPrompt -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "This map has no rooms yet.\nAdd a starting room manually or switch on Auto-Map to record rooms as you explore.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            if (canMutate) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilledTonalButton(onClick = { pendingAddAtGrid = 18 to 18 }) {
                                        Text("Add Starting Room")
                                    }
                                    if (!autoMapEnabled && onToggleAutoMap != null) {
                                        OutlinedButton(onClick = onToggleAutoMap) {
                                            Text("Enable Auto-Map")
                                        }
                                    }
                                }
                            } else if (onMutateDocument != null) {
                                Text(
                                    text = "Tap Edit in the map bar above to add rooms.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                showFogEmptyPrompt -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Visited-only mode is active.\nExplore rooms from an anchored location or view the full map to set your starting room.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            if (onToggleShowFullMap != null) {
                                FilledTonalButton(onClick = onToggleShowFullMap) {
                                    Text("Show Full Map")
                                }
                            }
                        }
                    }
                }
                else -> {
                    GueMapCanvasView(
                        doc = doc,
                        cellWPx = cellWPx,
                        cellHPx = cellHPx,
                        scale = scale,
                        pan = pan,
                        visibleRooms = visibleRoomSet,
                        visibleEdges = visibleEdgeSet,
                        selectedRoomIndex = selectedRoomIndex,
                        currentRoomIndex = currentRoomIndex,
                        linkSourceRoomIndex = linkSourceRoom,
                        visitedRooms = visitedRooms,
                        searchHighlightRooms = searchMatches.toSet(),
                        plannedRoute = plannedRoute,
                        editMode = canMutate,
                        editTool = editTool,
                        onSelectRoom = onSelectRoom,
                        onMoveRoomCommitted = { roomIdx, newCol, newRow ->
                            val existing = doc.rooms.getOrNull(roomIdx)
                            if (existing != null && (existing.col != newCol || existing.row != newRow)) {
                                onMutateDocument?.invoke(
                                    GueMapEditor.moveRoom(doc, roomIdx, newCol, newRow),
                                    roomIdx,
                                    null,
                                    null
                                )
                            }
                        },
                        onTransform = { centroid, deltaPan, zoomChange ->
                            val old = scale
                            val next = (old * zoomChange).coerceIn(0.2f, 4.5f)
                            val factor = next / old
                            pan = centroid - (centroid - pan) * factor + deltaPan
                            scale = next
                        },
                        onTapScreen = { tapOffset ->
                            val world = (tapOffset - pan) / scale
                            val hit = GueMapGeom.hitTestRoom(
                                doc = doc,
                                worldPos = world,
                                cellWPx = cellWPx,
                                cellHPx = cellHPx,
                                tolerancePx = cellHPx * 0.45f,
                                visibleRooms = visibleRoomSet
                            )
                            if (canMutate) {
                                when (editTool) {
                                    GueMapEditTool.ADD_ROOM -> {
                                        if (hit != null) {
                                            onSelectRoom(hit)
                                        } else {
                                            val snappedCol = (world.x / cellWPx - 1.5f).roundToInt()
                                            val snappedRow = (world.y / cellHPx + 1.5f).roundToInt()
                                            pendingAddAtGrid = snappedCol to snappedRow
                                        }
                                    }
                                    GueMapEditTool.LINK -> {
                                        val hitRoom = hit?.let { doc.rooms.getOrNull(it) }
                                        if (hit == null || hitRoom?.isCorner == true) {
                                            linkSourceRoom = null
                                        } else {
                                            val src = linkSourceRoom
                                            if (src == null || src == hit || src !in doc.rooms.indices) {
                                                linkSourceRoom = hit
                                                onSelectRoom(hit)
                                            } else {
                                                linkSourceRoom = null
                                                val suggested = suggestDirectionBetween(doc.rooms[src], hitRoom!!)
                                                pendingConnectPair = Triple(src, hit, suggested)
                                            }
                                        }
                                    }
                                    GueMapEditTool.SELECT -> {
                                        onSelectRoom(hit)
                                        if (hit != null) {
                                            editingRoomIdx = hit
                                        }
                                    }
                                    GueMapEditTool.MOVE -> onSelectRoom(hit)
                                }
                            } else {
                                onSelectRoom(hit)
                                val hitRoom = hit?.let { doc.rooms.getOrNull(it) }
                                inspectingRoomIdx = if (hit != null && hitRoom != null && (!hitRoom.isCorner || hitRoom.note.isNotBlank())) {
                                    hit
                                } else {
                                    null
                                }
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        // Selected room card or map-level notes summary (collapsible so the map canvas stays roomy)
        val activeRoom = selectedRoomIndex?.let { idx -> doc.rooms.getOrNull(idx)?.let { idx to it } }
        var roomCardExpanded by remember(selectedRoomIndex, canMutate) {
            mutableStateOf(canMutate)
        }
        if (activeRoom != null) {
            val (roomIdx, room) = activeRoom
            HorizontalDivider()
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = if (canMutate) 260.dp else 210.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    if (!canMutate) {
                                        inspectingRoomIdx = roomIdx
                                    } else {
                                        roomCardExpanded = !roomCardExpanded
                                    }
                                }
                        ) {
                            Text(
                                text = room.singleLineTitle.ifBlank {
                                    if (room.isCorner) "Corner Bend #$roomIdx" else "Room #$roomIdx"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (roomIdx == currentRoomIndex) {
                                Text(
                                    text = "Current location",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Medium
                                )
                            } else if (!roomCardExpanded && room.note.isNotBlank()) {
                                Text(
                                    text = room.note.trim(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (!room.isCorner && onSetCurrentRoom != null && roomIdx != currentRoomIndex) {
                            FilledTonalButton(onClick = { onSetCurrentRoom(roomIdx) }) {
                                Text("You Are Here")
                            }
                        }
                        if (!canMutate) {
                            TextButton(
                                onClick = { roomCardExpanded = !roomCardExpanded },
                                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            ) {
                                Text(
                                    stringResource(
                                        if (roomCardExpanded) R.string.map_inspector_hide else R.string.map_inspector_show
                                    )
                                )
                            }
                        }
                    }

                    if (roomCardExpanded && room.note.isNotBlank()) {
                        Text(
                            text = room.note.trim(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Touch editor controls for the selected room/corner
                    if (canMutate) {
                        GueMapRoomEditorSection(
                            doc = doc,
                            roomIndex = roomIdx,
                            room = room,
                            onOpenEditDialog = { editingRoomIdx = roomIdx },
                            onRequestDeleteRoom = {
                                val hasLinks = doc.edges.any { it.room1 == roomIdx || (!it.hasNoTarget && it.room2 == roomIdx) }
                                if (hasLinks && !room.isCorner) {
                                    pendingDeleteConfirmIdx = roomIdx
                                } else {
                                    val deleted = GueMapEditor.deleteRoom(doc, roomIdx, currentRoomIndex, visitedRooms)
                                    onMutateDocument(deleted.document, null, deleted.currentRoomIndex, deleted.visitedRooms)
                                }
                            },
                            onQuickAddAdjacent = { dir ->
                                pendingQuickAddDir = roomIdx to dir
                            },
                            onStartLinkFromHere = {
                                editTool = GueMapEditTool.LINK
                                linkSourceRoom = roomIdx
                            },
                            onOpenStubDialog = {
                                pendingConnectPair = Triple(roomIdx, null, GueRoomCorner.N)
                            },
                            onToggleEdgeOneWay = { edgeIdx, newOneWay ->
                                onMutateDocument(
                                    GueMapEditor.toggleEdgeFlags(doc, edgeIdx, oneWay = newOneWay),
                                    roomIdx,
                                    null,
                                    null
                                )
                            },
                            onToggleEdgeObstructed = { edgeIdx, newObs ->
                                onMutateDocument(
                                    GueMapEditor.toggleEdgeFlags(doc, edgeIdx, obstructed = newObs),
                                    roomIdx,
                                    null,
                                    null
                                )
                            },
                            onInsertEdgeCorner = { edgeIdx ->
                                val res = GueMapEditor.insertCornerOnEdge(doc, edgeIdx)
                                if (res != null) {
                                    onMutateDocument(res.first, res.second, null, null)
                                }
                            },
                            onDeleteEdge = { edgeIdx ->
                                onMutateDocument(GueMapEditor.deleteEdge(doc, edgeIdx), roomIdx, null, null)
                            }
                        )
                    }

                    // Outgoing exits — in Visited-only mode only show transitions to already-visited rooms
                    val exits = remember(doc, roomIdx, visibleRoomSet) {
                        GueMapPathfinder.outgoingExits(doc, roomIdx, allowedRooms = visibleRoomSet)
                    }
                    if (roomCardExpanded && exits.isNotEmpty() && !room.isCorner) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val canStepFromHere = currentRoomIndex == null || currentRoomIndex == roomIdx
                            exits.forEach { exit ->
                                val targetName = doc.rooms.getOrNull(exit.toRoom)?.singleLineTitle
                                    ?.takeIf { it.isNotBlank() } ?: "Room #${exit.toRoom}"
                                val obsTag = if (exit.isObstructed) " (blocked?)" else ""
                                val cmd = exit.direction.commandWord
                                AssistChip(
                                    onClick = {
                                        if (onStepCommand != null && canStepFromHere && cmd != null) {
                                            onStepCommand(cmd)
                                        } else {
                                            onSelectRoom(exit.toRoom)
                                            centerOnRoom(exit.toRoom)
                                        }
                                    },
                                    label = {
                                        Text(
                                            text = "${exit.direction.displayLabel}: $targetName$obsTag",
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                )
                            }
                        }
                    }

                    // Shortest-path route controls when anchored elsewhere
                    if (roomCardExpanded && !room.isCorner && currentRoomIndex != null && currentRoomIndex != roomIdx) {
                        val route = plannedRoute
                        if (route.isEmpty()) {
                            Text(
                                text = "No mapped route from current room.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            val routeSummary = route.joinToString(" -> ") {
                                it.direction.commandWord?.uppercase(Locale.ROOT) ?: "?"
                            }
                            Text(
                                text = "Route (${route.size}): $routeSummary",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val firstCmd = route.firstOrNull()?.command
                                if (onStepCommand != null && firstCmd != null) {
                                    OutlinedButton(onClick = { onStepCommand(firstCmd) }) {
                                        Text("Step: ${firstCmd.uppercase(Locale.ROOT)}")
                                    }
                                }
                                if (autoWalkActive && onCancelAutoWalk != null) {
                                    FilledTonalButton(onClick = onCancelAutoWalk) {
                                        Text("Stop Walk")
                                    }
                                } else if (onAutoWalkRoute != null && route.size > 1) {
                                    FilledTonalButton(onClick = { onAutoWalkRoute(route) }) {
                                        Text("Auto-Walk (${route.size})")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else if (doc.note.isNotBlank()) {
            HorizontalDivider()
            Text(
                text = doc.note.trim(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }
    }

    // --- Editor Dialogs ---
    pendingAddAtGrid?.let { (gridCol, gridRow) ->
        val seedName = if (doc.rooms.isEmpty()) defaultNewRoomTitle.orEmpty() else ""
        GueMapEditRoomDialog(
            dialogTitle = "New Room",
            confirmLabel = "Add",
            isCorner = false,
            initialName = seedName,
            initialNote = "",
            initialBorder = true,
            onConfirm = { name, note, hasBorder ->
                pendingAddAtGrid = null
                val finalName = name.ifBlank { "Room #${doc.rooms.count { !it.isCorner } + 1}" }
                val flags = if (hasBorder) GueRoomFlags.BORDER else 0
                val (updated, newIdx) = GueMapEditor.addRoom(doc, gridCol, gridRow, finalName, note, flags)
                val nextCur = currentRoomIndex ?: if (doc.rooms.isEmpty()) newIdx else null
                onMutateDocument?.invoke(updated, newIdx, nextCur, visitedRooms + newIdx)
            },
            onDismiss = { pendingAddAtGrid = null }
        )
    }

    pendingQuickAddDir?.let { (originIdx, dir) ->
        val origin = doc.rooms.getOrNull(originIdx)
        if (origin != null) {
            GueMapEditRoomDialog(
                dialogTitle = "Add Room (${dir.displayLabel})",
                confirmLabel = "Add & Link",
                isCorner = false,
                initialName = "",
                initialNote = "",
                initialBorder = true,
                onConfirm = { name, note, hasBorder ->
                    pendingQuickAddDir = null
                    val (stepCol, stepRow) = GueMapEditor.gridStepForDirection(dir)
                    val (freeCol, freeRow) = GueMapEditor.findFreeGridPosition(
                        doc = doc,
                        desiredCol = origin.col + stepCol,
                        desiredRow = origin.row + stepRow,
                        stepCol = stepCol,
                        stepRow = stepRow
                    )
                    val finalName = name.ifBlank { "Room #${doc.rooms.count { !it.isCorner } + 1}" }
                    val flags = if (hasBorder) GueRoomFlags.BORDER else 0
                    val (withRoom, newIdx) = GueMapEditor.addRoom(doc, freeCol, freeRow, finalName, note, flags)
                    val connected = GueMapEditor.connectRooms(withRoom, fromRoom = originIdx, toRoom = newIdx, direction = dir)
                    onMutateDocument?.invoke(connected, newIdx, null, visitedRooms + originIdx + newIdx)
                },
                onDismiss = { pendingQuickAddDir = null }
            )
        } else {
            pendingQuickAddDir = null
        }
    }

    editingRoomIdx?.let { idx ->
        val room = doc.rooms.getOrNull(idx)
        if (room != null) {
            GueMapEditRoomDialog(
                dialogTitle = if (room.isCorner) "Corner Bend #$idx" else "Edit Room",
                confirmLabel = "Save",
                isCorner = room.isCorner,
                initialName = room.name,
                initialNote = room.note,
                initialBorder = room.hasBorder,
                onConfirm = { name, note, hasBorder ->
                    editingRoomIdx = null
                    onMutateDocument?.invoke(
                        GueMapEditor.updateRoomMetadata(doc, idx, name, note, hasBorder),
                        idx,
                        null,
                        null
                    )
                },
                onDeleteRoom = {
                    editingRoomIdx = null
                    val hasLinks = doc.edges.any { it.room1 == idx || (!it.hasNoTarget && it.room2 == idx) }
                    if (hasLinks && !room.isCorner) {
                        pendingDeleteConfirmIdx = idx
                    } else {
                        val deleted = GueMapEditor.deleteRoom(doc, idx, currentRoomIndex, visitedRooms)
                        onMutateDocument?.invoke(deleted.document, null, deleted.currentRoomIndex, deleted.visitedRooms)
                    }
                },
                onDismiss = { editingRoomIdx = null }
            )
        } else {
            editingRoomIdx = null
        }
    }

    if (showEditMapInfo) {
        GueMapEditMetadataDialog(
            initialName = doc.name,
            initialNote = doc.note,
            onConfirm = { name, note ->
                showEditMapInfo = false
                onMutateDocument?.invoke(GueMapEditor.updateMapMetadata(doc, name, note), selectedRoomIndex, null, null)
            },
            onDismiss = { showEditMapInfo = false }
        )
    }

    pendingConnectPair?.let { (fromIdx, toIdx, suggestedDir) ->
        val fromLabel = doc.rooms.getOrNull(fromIdx)?.singleLineTitle?.ifBlank { "Room #$fromIdx" } ?: "Room #$fromIdx"
        val toLabel = toIdx?.let { t -> doc.rooms.getOrNull(t)?.singleLineTitle?.ifBlank { "Room #$t" } ?: "Room #$t" }
        GueMapDirectionConnectDialog(
            dialogTitle = if (toIdx == null) "Add Exit Marker" else "Connect Rooms",
            fromLabel = fromLabel,
            toLabel = toLabel,
            initialDirection = suggestedDir,
            allowStubMode = toIdx == null,
            onConnectRooms = { dir, oneWay, obstructed ->
                pendingConnectPair = null
                if (toIdx != null) {
                    val connected = GueMapEditor.connectRooms(doc, fromIdx, toIdx, dir, oneWay, obstructed)
                    onMutateDocument?.invoke(connected, fromIdx, null, visitedRooms + fromIdx + toIdx)
                }
            },
            onAddStub = { dir, stubFlag ->
                pendingConnectPair = null
                val withStub = GueMapEditor.addStubEdge(doc, fromIdx, dir, stubFlag)
                onMutateDocument?.invoke(withStub, fromIdx, null, null)
            },
            onDismiss = { pendingConnectPair = null }
        )
    }

    pendingDeleteConfirmIdx?.let { delIdx ->
        val title = doc.rooms.getOrNull(delIdx)?.singleLineTitle?.ifBlank { "Room #$delIdx" } ?: "Room #$delIdx"
        AlertDialog(
            onDismissRequest = { pendingDeleteConfirmIdx = null },
            title = { Text("Delete \"$title\"?") },
            text = { Text("This removes the room and all of its connected passages.") },
            dismissButton = {
                TextButton(onClick = { pendingDeleteConfirmIdx = null }) { Text("Cancel") }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteConfirmIdx = null
                        val deleted = GueMapEditor.deleteRoom(doc, delIdx, currentRoomIndex, visitedRooms)
                        onMutateDocument?.invoke(deleted.document, null, deleted.currentRoomIndex, deleted.visitedRooms)
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            }
        )
    }

    inspectingRoomIdx?.let { inspectIdx ->
        val room = doc.rooms.getOrNull(inspectIdx)
        if (room != null) {
            val exits = remember(doc, inspectIdx, visibleRoomSet) {
                GueMapPathfinder.outgoingExits(doc, inspectIdx, allowedRooms = visibleRoomSet)
            }
            val popupRoute = remember(doc, currentRoomIndex, inspectIdx, visibleRoomSet) {
                if (!room.isCorner && currentRoomIndex != null && currentRoomIndex != inspectIdx) {
                    GueMapPathfinder.findShortestPath(
                        doc = doc,
                        startRoom = currentRoomIndex,
                        endRoom = inspectIdx,
                        allowedRooms = visibleRoomSet
                    )
                } else {
                    emptyList()
                }
            }
            GueMapRoomDetailsDialog(
                doc = doc,
                roomIndex = inspectIdx,
                room = room,
                isCurrentLocation = inspectIdx == currentRoomIndex,
                isVisited = inspectIdx in visitedRooms || inspectIdx == currentRoomIndex,
                hasSessionTracking = currentRoomIndex != null || visitedRooms.isNotEmpty(),
                exits = exits,
                plannedRoute = popupRoute,
                autoWalkActive = autoWalkActive,
                canStepFromHere = currentRoomIndex == null || currentRoomIndex == inspectIdx,
                onStepCommand = onStepCommand,
                onAutoWalkRoute = onAutoWalkRoute,
                onCancelAutoWalk = onCancelAutoWalk,
                onSetCurrentRoom = onSetCurrentRoom?.let { setCur -> { setCur(inspectIdx) } },
                onInspectTargetRoom = { nextIdx ->
                    inspectingRoomIdx = nextIdx
                    onSelectRoom(nextIdx)
                    centerOnRoom(nextIdx)
                },
                onDismiss = { inspectingRoomIdx = null }
            )
        } else {
            inspectingRoomIdx = null
        }
    }
}

private fun suggestDirectionBetween(from: GueMapRoom, to: GueMapRoom): GueRoomCorner {
    val dx = to.col - from.col
    val dy = to.row - from.row
    if (dx == 0 && dy == 0) return GueRoomCorner.N
    val deg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble()))
    return when {
        deg in -22.5..22.5 -> GueRoomCorner.E
        deg in 22.5..67.5 -> GueRoomCorner.SE
        deg in 67.5..112.5 -> GueRoomCorner.S
        deg in 112.5..157.5 -> GueRoomCorner.SW
        deg > 157.5 || deg < -157.5 -> GueRoomCorner.W
        deg in -157.5..-112.5 -> GueRoomCorner.NW
        deg in -112.5..-67.5 -> GueRoomCorner.N
        else -> GueRoomCorner.NE
    }
}

@Composable
private fun GueMapCanvasView(
    doc: GueMapDocument,
    cellWPx: Float,
    cellHPx: Float,
    scale: Float,
    pan: Offset,
    visibleRooms: Set<Int>?,
    visibleEdges: Set<Int>?,
    selectedRoomIndex: Int?,
    currentRoomIndex: Int?,
    linkSourceRoomIndex: Int? = null,
    visitedRooms: Set<Int>,
    searchHighlightRooms: Set<Int>,
    plannedRoute: List<GueMapPathfinder.RouteStep>,
    editMode: Boolean = false,
    editTool: GueMapEditTool = GueMapEditTool.SELECT,
    onSelectRoom: (Int?) -> Unit = {},
    onMoveRoomCommitted: ((roomIndex: Int, newCol: Int, newRow: Int) -> Unit)? = null,
    onTransform: (centroid: Offset, pan: Offset, zoom: Float) -> Unit,
    onTapScreen: (Offset) -> Unit,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()
    val colorScheme = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current

    val roomBg = colorScheme.surface
    val roomBorder = colorScheme.onSurface
    val visitedBg = colorScheme.secondaryContainer.copy(alpha = 0.45f)
    val currentBg = colorScheme.primaryContainer
    val currentBorder = colorScheme.primary
    val selectedBorder = colorScheme.tertiary
    val searchBg = colorScheme.tertiaryContainer.copy(alpha = 0.65f)
    val edgeColor = colorScheme.onSurface.copy(alpha = 0.85f)
    val routeColor = colorScheme.primary
    val noteColor = colorScheme.tertiary
    val labelTextColor = colorScheme.onSurface
    val subLabelColor = colorScheme.onSurfaceVariant

    var draggingRoomIdx by remember { mutableStateOf<Int?>(null) }
    var dragCol by remember { mutableIntStateOf(0) }
    var dragRow by remember { mutableIntStateOf(0) }

    val latestDoc by rememberUpdatedState(doc)
    val latestScale by rememberUpdatedState(scale)
    val latestPan by rememberUpdatedState(pan)
    val latestVisibleRooms by rememberUpdatedState(visibleRooms)
    val latestEditMode by rememberUpdatedState(editMode)
    val latestEditTool by rememberUpdatedState(editTool)
    val latestOnSelectRoom by rememberUpdatedState(onSelectRoom)
    val latestOnMoveCommitted by rememberUpdatedState(onMoveRoomCommitted)
    val latestOnTransform by rememberUpdatedState(onTransform)
    val latestOnTapScreen by rememberUpdatedState(onTapScreen)

    val renderDoc = remember(doc, draggingRoomIdx, dragCol, dragRow) {
        val dIdx = draggingRoomIdx
        if (dIdx != null && dIdx in doc.rooms.indices) {
            GueMapEditor.moveRoom(doc, dIdx, dragCol, dragRow)
        } else {
            doc
        }
    }

    val routeRoomSet = remember(plannedRoute) {
        buildSet {
            plannedRoute.forEach {
                add(it.fromRoom)
                add(it.toRoom)
            }
        }
    }

    val routeStepPairs = remember(plannedRoute) {
        plannedRoute.map { it.fromRoom to it.toRoom }.toSet()
    }

    val worldRoomBounds = remember(renderDoc, cellWPx, cellHPx) {
        renderDoc.rooms.map { room -> GueMapGeom.roomBoundsPx(room, cellWPx, cellHPx) }
    }

    data class CachedEdgeGeom(
        val edgeIndex: Int,
        val edge: com.luxlunae.fabularium.play.GueMapEdge,
        val startWorld: Offset,
        val endWorld: Offset,
        val dirUnit: Offset,
        val dir1Label: String?,
        val dir2Label: String?
    )

    val worldEdges = remember(renderDoc, cellWPx, cellHPx) {
        renderDoc.edges.mapIndexedNotNull { edgeIdx, edge ->
            val pts = GueMapGeom.edgeEndpointsPx(renderDoc, edge, cellWPx, cellHPx) ?: return@mapIndexedNotNull null
            CachedEdgeGeom(
                edgeIndex = edgeIdx,
                edge = edge,
                startWorld = pts.first,
                endWorld = pts.second,
                dirUnit = (pts.second - pts.first).normalized(),
                dir1Label = edge.specialDirection1?.displayLabel?.take(1)?.lowercase(Locale.ROOT),
                dir2Label = if (!edge.hasNoTarget) edge.specialDirection2?.displayLabel?.take(1)?.lowercase(Locale.ROOT) else null
            )
        }
    }

    // Measure room titles & small exit glyphs once per (doc, dimensions, palette) at canonical scale 1.0f
    // and scale via GPU Canvas transform during pan/zoom to avoid per-frame Skia layout work.
    val normalRoomLayouts = remember(renderDoc, cellWPx, cellHPx, labelTextColor) {
        val style = TextStyle(
            color = labelTextColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            lineHeight = 11.sp
        )
        renderDoc.rooms.mapIndexed { idx, room ->
            if (room.isCorner || room.name.isBlank()) {
                null
            } else {
                val rect = worldRoomBounds[idx]
                val maxW = (rect.width - 8f).roundToInt().coerceAtLeast(1)
                val maxH = (rect.height - 8f).roundToInt().coerceAtLeast(1)
                textMeasurer.measure(
                    text = room.name.trim(),
                    style = style,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    constraints = Constraints(maxWidth = maxW, maxHeight = maxH)
                )
            }
        }
    }

    val currentRoomBoldLayout = remember(renderDoc, currentRoomIndex, cellWPx, cellHPx, labelTextColor) {
        val idx = currentRoomIndex
        val room = if (idx != null) renderDoc.rooms.getOrNull(idx) else null
        if (idx == null || room == null || room.isCorner || room.name.isBlank()) {
            null
        } else {
            val rect = worldRoomBounds[idx]
            val maxW = (rect.width - 8f).roundToInt().coerceAtLeast(1)
            val maxH = (rect.height - 8f).roundToInt().coerceAtLeast(1)
            textMeasurer.measure(
                text = room.name.trim(),
                style = TextStyle(
                    color = labelTextColor,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    lineHeight = 11.sp
                ),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                constraints = Constraints(maxWidth = maxW, maxHeight = maxH)
            )
        }
    }

    val edgeGlyphLayouts = remember(worldEdges, subLabelColor) {
        val style = TextStyle(
            color = subLabelColor,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.SemiBold
        )
        val map = HashMap<String, TextLayoutResult>(16)
        fun cacheGlyph(g: String?) {
            if (g != null && !map.containsKey(g)) {
                map[g] = textMeasurer.measure(text = g, style = style, maxLines = 1)
            }
        }
        cacheGlyph("?")
        for (eg in worldEdges) {
            cacheGlyph(eg.dir1Label)
            cacheGlyph(eg.dir2Label)
        }
        map
    }

    val quantizedScale = (scale * 4f).roundToInt()
    val dashEffect = remember(quantizedScale) {
        val qScale = (quantizedScale / 4f).coerceAtLeast(0.25f)
        PathEffect.dashPathEffect(floatArrayOf(6f * qScale, 5f * qScale), 0f)
    }
    val arrowPath = remember { Path() }
    val gridPointsBuffer = remember { ArrayList<Offset>(256) }

    val accessibleRooms = remember(doc, visibleRooms, currentRoomIndex) {
        buildList {
            if (currentRoomIndex != null && currentRoomIndex in doc.rooms.indices) {
                val cur = doc.rooms[currentRoomIndex]
                if (!cur.isCorner) {
                    add(currentRoomIndex to cur.singleLineTitle.ifBlank { "Room #$currentRoomIndex" })
                }
            }
            doc.rooms.forEachIndexed { idx, room ->
                if (idx == currentRoomIndex || room.isCorner) return@forEachIndexed
                if (visibleRooms != null && idx !in visibleRooms) return@forEachIndexed
                val title = room.singleLineTitle.trim()
                if (title.isNotEmpty()) {
                    add(idx to title)
                }
                if (size >= 10) return@buildList
            }
        }
    }
    val currentRoomName = currentRoomIndex?.let { idx ->
        doc.rooms.getOrNull(idx)?.singleLineTitle?.takeIf { it.isNotBlank() }
    }
    val selectedRoomName = selectedRoomIndex?.let { idx ->
        doc.rooms.getOrNull(idx)?.singleLineTitle?.takeIf { it.isNotBlank() }
    }
    val mapSummaryDescription = remember(doc.name, currentRoomName, selectedRoomName, doc.rooms.size) {
        val totalRooms = doc.rooms.count { !it.isCorner }
        buildString {
            append("Interactive map ")
            append(doc.name.ifBlank { "Untitled" })
            append(". ")
            append(totalRooms)
            append(" rooms.")
            if (currentRoomName != null) {
                append(" Current room: ")
                append(currentRoomName)
                append(".")
            }
            if (selectedRoomName != null && selectedRoomName != currentRoomName) {
                append(" Selected room: ")
                append(selectedRoomName)
                append(".")
            }
        }
    }

    Canvas(
        modifier = modifier
            .clipToBounds()
            .semantics {
                contentDescription = mapSummaryDescription
                customActions = accessibleRooms.map { (roomIdx, roomTitle) ->
                    CustomAccessibilityAction("Select $roomTitle") {
                        latestOnSelectRoom(roomIdx)
                        true
                    }
                }
            }
            .pointerInput(cellWPx, cellHPx) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val startPos = down.position
                    val startWallMs = System.currentTimeMillis()
                    var lastSinglePos = startPos

                    val hitIdx = GueMapGeom.hitTestRoom(
                        doc = latestDoc,
                        worldPos = (startPos - latestPan) / latestScale,
                        cellWPx = cellWPx,
                        cellHPx = cellHPx,
                        tolerancePx = cellHPx * 0.45f,
                        visibleRooms = latestVisibleRooms
                    )
                    val canImmediateDrag = latestEditMode && latestEditTool == GueMapEditTool.MOVE && hitIdx != null
                    val canLongPressDrag = latestEditMode && latestEditTool != GueMapEditTool.ADD_ROOM && hitIdx != null

                    var activeDragIdx: Int? = null
                    var dragStartWorldOffset = Offset.Zero
                    var movedPastSlop = false
                    var isMultiTouch = false
                    val touchSlop = viewConfiguration.touchSlop
                    val longPressMs = viewConfiguration.longPressTimeoutMillis

                    fun beginRoomDrag(idx: Int, curPos: Offset) {
                        val r = latestDoc.rooms.getOrNull(idx) ?: return
                        activeDragIdx = idx
                        draggingRoomIdx = idx
                        dragCol = r.col
                        dragRow = r.row
                        val worldAtPointer = (curPos - latestPan) / latestScale
                        val roomCenter = GueMapGeom.roomBoundsPx(r, cellWPx, cellHPx).center
                        dragStartWorldOffset = roomCenter - worldAtPointer
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        latestOnSelectRoom(idx)
                    }

                    while (true) {
                        val waitForLongPress = canLongPressDrag &&
                            activeDragIdx == null &&
                            !movedPastSlop &&
                            !isMultiTouch

                        val event = if (waitForLongPress) {
                            val remainingMs = (longPressMs - (System.currentTimeMillis() - startWallMs)).coerceAtLeast(1L)
                            val timed = withTimeoutOrNull(remainingMs) { awaitPointerEvent() }
                            if (timed == null) {
                                beginRoomDrag(hitIdx, lastSinglePos)
                                continue
                            }
                            timed
                        } else {
                            awaitPointerEvent()
                        }

                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) {
                            break
                        }
                        if (pressed.size > 1) {
                            isMultiTouch = true
                            movedPastSlop = true
                            if (activeDragIdx != null) {
                                activeDragIdx = null
                                draggingRoomIdx = null
                            }
                            val zoom = event.calculateZoom()
                            val panDelta = event.calculatePan()
                            val centroid = event.calculateCentroid(useCurrent = false)
                            if (zoom != 1f || panDelta != Offset.Zero) {
                                latestOnTransform(centroid, panDelta, zoom)
                                event.changes.forEach { it.consume() }
                            }
                            continue
                        }

                        val ch = pressed.first()
                        lastSinglePos = ch.position
                        val dist = (ch.position - startPos).getDistance()

                        if (activeDragIdx == null && !isMultiTouch) {
                            val elapsedMs = System.currentTimeMillis() - startWallMs
                            if (canImmediateDrag && dist > touchSlop) {
                                beginRoomDrag(hitIdx, ch.position)
                            } else if (!movedPastSlop && dist <= touchSlop && canLongPressDrag && elapsedMs >= longPressMs) {
                                beginRoomDrag(hitIdx, ch.position)
                            } else if (dist > touchSlop) {
                                movedPastSlop = true
                            }
                        }

                        val currentDrag = activeDragIdx
                        if (currentDrag != null) {
                            val r = latestDoc.rooms.getOrNull(currentDrag)
                            if (r != null) {
                                val worldCenter = (ch.position - latestPan) / latestScale + dragStartWorldOffset
                                val nextCol = (worldCenter.x / cellWPx - r.widthGrid / 2f).roundToInt()
                                val nextRow = (worldCenter.y / cellHPx + r.heightGrid / 2f).roundToInt()
                                if (nextCol != dragCol) dragCol = nextCol
                                if (nextRow != dragRow) dragRow = nextRow
                            }
                            ch.consume()
                        } else if (movedPastSlop) {
                            val panDelta = event.calculatePan()
                            val centroid = event.calculateCentroid(useCurrent = false)
                            if (panDelta != Offset.Zero) {
                                latestOnTransform(centroid, panDelta, 1f)
                                ch.consume()
                            }
                        }
                    }

                    val committedIdx = activeDragIdx
                    if (committedIdx != null) {
                        val committedCol = dragCol
                        val committedRow = dragRow
                        draggingRoomIdx = null
                        latestOnMoveCommitted?.invoke(committedIdx, committedCol, committedRow)
                    } else if (!movedPastSlop && !isMultiTouch) {
                        latestOnTapScreen(startPos)
                    }
                }
            }
    ) {
        fun toScreen(world: Offset): Offset = world * scale + pan

        // 1. Subtle background grid dots when zoomed in comfortably (or always in Edit mode)
        if (scale >= 0.55f || editMode) {
            val stepX = cellWPx * scale
            val stepY = cellHPx * scale
            if (stepX >= 8f && stepY >= 6f) {
                val startCol = kotlin.math.floor(-pan.x / stepX).toInt()
                val endCol = kotlin.math.ceil((size.width - pan.x) / stepX).toInt()
                val startRow = kotlin.math.floor(-pan.y / stepY).toInt()
                val endRow = kotlin.math.ceil((size.height - pan.y) / stepY).toInt()
                val gridDotColor = colorScheme.outlineVariant.copy(alpha = if (editMode) 0.55f else 0.4f)
                if ((endCol - startCol) * (endRow - startRow) <= 3500) {
                    gridPointsBuffer.clear()
                    for (c in startCol..endCol) {
                        val sx = c * stepX + pan.x
                        for (r in startRow..endRow) {
                            val sy = r * stepY + pan.y
                            gridPointsBuffer.add(Offset(sx, sy))
                        }
                    }
                    if (gridPointsBuffer.isNotEmpty()) {
                        drawPoints(
                            points = gridPointsBuffer,
                            pointMode = PointMode.Points,
                            color = gridDotColor,
                            strokeWidth = 2.4f,
                            cap = StrokeCap.Round
                        )
                    }
                }
            }
        }

        // 2. Edges & exit decorations
        val strokePx = (1.6f * scale).coerceIn(1f, 3.5f)
        val glyphScale = ((9.5f * scale).coerceIn(7f, 14f) / 9.5f).coerceAtMost(scale * 1.25f)

        for (eg in worldEdges) {
            if (visibleEdges != null && eg.edgeIndex !in visibleEdges) continue
            val edge = eg.edge
            val s = toScreen(eg.startWorld)
            val e = toScreen(eg.endWorld)

            // Skip off-screen edges cleanly
            val minX = min(s.x, e.x)
            val maxX = kotlin.math.max(s.x, e.x)
            val minY = min(s.y, e.y)
            val maxY = kotlin.math.max(s.y, e.y)
            if (maxX < -40f || minX > size.width + 40f || maxY < -40f || minY > size.height + 40f) continue

            val isRouteEdge = !edge.hasNoTarget &&
                ((edge.room1 to edge.room2) in routeStepPairs || (edge.room2 to edge.room1) in routeStepPairs)
            val lineColor = if (isRouteEdge) routeColor else edgeColor
            val lineStroke = if (isRouteEdge) strokePx * 1.9f else strokePx

            drawLine(
                color = lineColor,
                start = s,
                end = e,
                strokeWidth = lineStroke,
                cap = StrokeCap.Round,
                pathEffect = if (edge.isObstructed) dashEffect else null
            )

            if (edge.isOneWay) {
                drawArrowHead(s, e, lineColor, lineStroke, sizePx = (7f * scale).coerceIn(4f, 13f), reusablePath = arrowPath)
            } else if (edge.isNoExit) {
                drawBlockedTick(s, e, lineColor, lineStroke, halfLen = (5f * scale).coerceIn(3f, 10f))
            } else if (edge.isUnexplored && scale >= 0.45f) {
                edgeGlyphLayouts["?"]?.let { drawCachedGlyph(it, e, glyphScale) }
            }

            if (scale >= 0.55f) {
                eg.dir1Label?.let { lbl ->
                    edgeGlyphLayouts[lbl]?.let { layout ->
                        drawCachedGlyph(layout, s + eg.dirUnit * (8f * scale), glyphScale)
                    }
                }
                eg.dir2Label?.let { lbl ->
                    edgeGlyphLayouts[lbl]?.let { layout ->
                        drawCachedGlyph(layout, e - eg.dirUnit * (8f * scale), glyphScale)
                    }
                }
            }
        }

        // 3. Rooms & corners
        val roomStroke = (1.6f * scale).coerceIn(1f, 3.2f)
        val cornerRad = CornerRadius(4f * scale, 4f * scale)
        val roomTitleScale = ((10f * scale).coerceIn(6.5f, 15f) / 10f).coerceAtMost(scale)

        renderDoc.rooms.forEachIndexed { idx, room ->
            if (visibleRooms != null && idx !in visibleRooms) return@forEachIndexed
            val worldRect = worldRoomBounds[idx]
            val topLeft = toScreen(worldRect.topLeft)
            val rectSize = Size(worldRect.width * scale, worldRect.height * scale)

            if (topLeft.x + rectSize.width < -20f || topLeft.x > size.width + 20f ||
                topLeft.y + rectSize.height < -20f || topLeft.y > size.height + 20f
            ) {
                return@forEachIndexed
            }

            val isDragging = idx == draggingRoomIdx
            val isLinkSrc = idx == linkSourceRoomIndex
            val isCurrent = idx == currentRoomIndex
            val isSelected = idx == selectedRoomIndex || isDragging || isLinkSrc
            val isSearchHit = idx in searchHighlightRooms
            val isVisited = idx in visitedRooms
            val isInRoute = idx in routeRoomSet

            if (room.isCorner) {
                val center = Offset(topLeft.x + rectSize.width / 2f, topLeft.y + rectSize.height / 2f)
                val dotRadius = if (isSelected) (5f * scale).coerceIn(3.5f, 8.5f) else (2.5f * scale).coerceIn(1.5f, 4.5f)
                drawCircle(
                    color = when {
                        isDragging -> routeColor
                        isSelected -> selectedBorder
                        else -> edgeColor
                    },
                    radius = dotRadius,
                    center = center
                )
                return@forEachIndexed
            }

            val fillColor = when {
                isDragging -> routeColor.copy(alpha = 0.2f)
                isLinkSrc -> selectedBorder.copy(alpha = 0.25f)
                isCurrent -> currentBg
                isSearchHit -> searchBg
                isVisited -> visitedBg
                else -> roomBg
            }
            val borderColor = when {
                isDragging || isLinkSrc -> routeColor
                isCurrent -> currentBorder
                isSelected -> selectedBorder
                isInRoute -> routeColor
                else -> roomBorder
            }
            val activeStroke = when {
                isDragging || isLinkSrc -> roomStroke * 2.4f
                isCurrent || isSelected -> roomStroke * 2.1f
                isInRoute -> roomStroke * 1.6f
                else -> roomStroke
            }

            drawRoundRect(
                color = fillColor,
                topLeft = topLeft,
                size = rectSize,
                cornerRadius = cornerRad
            )
            if (room.hasBorder || isCurrent || isSelected || isInRoute || isDragging) {
                drawRoundRect(
                    color = borderColor,
                    topLeft = topLeft,
                    size = rectSize,
                    cornerRadius = cornerRad,
                    style = Stroke(
                        width = activeStroke,
                        pathEffect = if (isDragging || isLinkSrc) dashEffect else null
                    )
                )
            }

            // Room note marker dot in top-right corner
            if (room.note.isNotBlank() && rectSize.width >= 16f) {
                val r = (3.2f * scale).coerceIn(2f, 5.5f)
                drawCircle(
                    color = noteColor,
                    radius = r,
                    center = Offset(topLeft.x + rectSize.width - r * 1.8f, topLeft.y + r * 1.8f)
                )
            }

            // "You Are Here" anchor dot in top-left corner
            if (isCurrent) {
                val r = (4f * scale).coerceIn(3f, 7f)
                drawCircle(
                    color = currentBorder,
                    radius = r,
                    center = Offset(topLeft.x + r * 1.8f, topLeft.y + r * 1.8f)
                )
            }

            // Room title rendered from pre-measured layout
            if (scale >= 0.42f && room.name.isNotBlank()) {
                val layout = if (isCurrent && currentRoomBoldLayout != null) {
                    currentRoomBoldLayout
                } else {
                    normalRoomLayouts[idx]
                }
                if (layout != null) {
                    val centerX = topLeft.x + rectSize.width / 2f
                    val centerY = topLeft.y + rectSize.height / 2f
                    withTransform({
                        translate(left = centerX, top = centerY)
                        scale(scaleX = roomTitleScale, scaleY = roomTitleScale, pivot = Offset.Zero)
                    }) {
                        drawText(
                            textLayoutResult = layout,
                            topLeft = Offset(-layout.size.width / 2f, -layout.size.height / 2f)
                        )
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawArrowHead(
    start: Offset,
    end: Offset,
    color: Color,
    strokeWidth: Float,
    sizePx: Float,
    reusablePath: Path
) {
    val angle = atan2((end.y - start.y).toDouble(), (end.x - start.x).toDouble())
    val wing = Math.toRadians(150.0)
    val p1 = Offset(
        end.x + (sizePx * cos(angle + wing)).toFloat(),
        end.y + (sizePx * sin(angle + wing)).toFloat()
    )
    val p2 = Offset(
        end.x + (sizePx * cos(angle - wing)).toFloat(),
        end.y + (sizePx * sin(angle - wing)).toFloat()
    )
    reusablePath.reset()
    reusablePath.moveTo(p1.x, p1.y)
    reusablePath.lineTo(end.x, end.y)
    reusablePath.lineTo(p2.x, p2.y)
    drawPath(reusablePath, color = color, style = Stroke(width = strokeWidth, cap = StrokeCap.Round))
}

private fun DrawScope.drawBlockedTick(
    start: Offset,
    end: Offset,
    color: Color,
    strokeWidth: Float,
    halfLen: Float
) {
    val dx = end.x - start.x
    val dy = end.y - start.y
    val len = hypot(dx, dy).coerceAtLeast(1f)
    val perpX = -dy / len * halfLen
    val perpY = dx / len * halfLen
    drawLine(
        color = color,
        start = Offset(end.x - perpX, end.y - perpY),
        end = Offset(end.x + perpX, end.y + perpY),
        strokeWidth = strokeWidth,
        cap = StrokeCap.Round
    )
}

private fun DrawScope.drawCachedGlyph(
    layout: TextLayoutResult,
    center: Offset,
    drawScale: Float
) {
    withTransform({
        translate(left = center.x, top = center.y)
        scale(scaleX = drawScale, scaleY = drawScale, pivot = Offset.Zero)
    }) {
        drawText(
            textLayoutResult = layout,
            topLeft = Offset(-layout.size.width / 2f, -layout.size.height / 2f)
        )
    }
}

private fun Offset.normalized(): Offset {
    val len = hypot(x, y)
    return if (len > 0.001f) Offset(x / len, y / len) else Offset.Zero
}

/**
 * Shared interactive in-game GUEmap panel hosted inside either the tablet split pane or phone dialog.
 */
@Composable
fun InGameGueMapPanel(
    availableMaps: List<LocalGameDoc>,
    activeMapFile: File?,
    activeDoc: GueMapDocument?,
    loadError: String?,
    selectedRoomIndex: Int?,
    currentRoomIndex: Int?,
    visitedRooms: Set<Int>,
    plannedRoute: List<GueMapPathfinder.RouteStep>,
    suggestedRoomIndex: Int?,
    crossMapSuggestion: GueMapSessionStore.MatchedGmpMap? = null,
    onAcceptCrossMapSuggestion: (() -> Unit)? = null,
    duplicateMergeSuggestion: Triple<Int, Int, GueRoomCorner>? = null,
    onAcceptDuplicateMerge: (() -> Unit)? = null,
    autoFollowEnabled: Boolean,
    showFullMap: Boolean = false,
    editMode: Boolean = false,
    isProtectedOriginal: Boolean = false,
    hasUnsavedChanges: Boolean = false,
    autoMapEnabled: Boolean = false,
    canUndoEdit: Boolean = false,
    autoWalkActive: Boolean,
    onSelectMapFile: (LocalGameDoc) -> Unit,
    onImportGmpClicked: () -> Unit,
    onCreateNewMapClicked: (() -> Unit)? = null,
    onExportGmpClicked: (() -> Unit)? = null,
    onToggleAutoFollow: () -> Unit,
    onToggleShowFullMap: () -> Unit = {},
    onToggleEditMode: (() -> Unit)? = null,
    onToggleAutoMap: (() -> Unit)? = null,
    onUndoEdit: (() -> Unit)? = null,
    onSaveAsClicked: (() -> Unit)? = null,
    onDiscardUnsavedClicked: (() -> Unit)? = null,
    onMutateDocument: ((newDoc: GueMapDocument, nextSelectedRoom: Int?, nextCurrentRoom: Int?, nextVisitedRooms: Set<Int>?) -> Unit)? = null,
    defaultNewRoomTitle: String? = null,
    onSelectRoom: (Int?) -> Unit,
    onSetCurrentRoom: (Int) -> Unit,
    onStepCommand: (String) -> Unit,
    onAutoWalkRoute: (List<GueMapPathfinder.RouteStep>) -> Unit,
    onCancelAutoWalk: () -> Unit,
    currentSplitMode: PlayerMapSplitMode = PlayerMapSplitMode.NONE,
    supportedSplitModes: List<PlayerMapSplitMode> = emptyList(),
    onSelectSplitMode: ((PlayerMapSplitMode) -> Unit)? = null,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showMapMenu by remember { mutableStateOf(false) }
    var showSplitMenu by remember { mutableStateOf(false) }

    Column(modifier = modifier.clipToBounds().background(MaterialTheme.colorScheme.surface)) {
        // Panel header bar: Map selector + Visited/Full/Follow/Edit chips + pinned Split & Close
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(modifier = Modifier.weight(0.85f)) {
                TextButton(
                    onClick = { showMapMenu = true },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = activeMapFile?.nameWithoutExtension ?: "Select .gmp Map",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                DropdownMenu(
                    expanded = showMapMenu,
                    onDismissRequest = { showMapMenu = false }
                ) {
                    if (availableMaps.isEmpty()) {
                        DropdownMenuItem(
                            text = { Text("No .gmp maps found yet") },
                            enabled = false,
                            onClick = {}
                        )
                    } else {
                        availableMaps.forEach { mapDoc ->
                            DropdownMenuItem(
                                text = { Text(mapDoc.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                onClick = {
                                    showMapMenu = false
                                    onSelectMapFile(mapDoc)
                                }
                            )
                        }
                    }
                    HorizontalDivider()
                    if (onCreateNewMapClicked != null) {
                        DropdownMenuItem(
                            text = { Text("New Empty Map…") },
                            leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                            onClick = {
                                showMapMenu = false
                                onCreateNewMapClicked()
                            }
                        )
                    }
                    if (onSaveAsClicked != null && activeDoc != null) {
                        DropdownMenuItem(
                            text = { Text("Save As…") },
                            leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                            onClick = {
                                showMapMenu = false
                                onSaveAsClicked()
                            }
                        )
                    }
                    if (onExportGmpClicked != null && activeDoc != null) {
                        DropdownMenuItem(
                            text = { Text("Export .gmp…") },
                            leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                            onClick = {
                                showMapMenu = false
                                onExportGmpClicked()
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Import .gmp file…") },
                        leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                        onClick = {
                            showMapMenu = false
                            onImportGmpClicked()
                        }
                    )
                }
            }

            Row(
                modifier = Modifier
                    .weight(1.25f, fill = false)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                FilterChip(
                    selected = showFullMap,
                    onClick = onToggleShowFullMap,
                    label = {
                        Text(
                            text = if (showFullMap) "Full" else "Visited",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                )

                FilterChip(
                    selected = autoFollowEnabled,
                    onClick = onToggleAutoFollow,
                    leadingIcon = if (autoFollowEnabled) {
                        { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    } else null,
                    label = { Text("Follow", style = MaterialTheme.typography.labelSmall) }
                )

                if (onToggleEditMode != null && activeDoc != null) {
                    FilterChip(
                        selected = editMode,
                        onClick = onToggleEditMode,
                        leadingIcon = {
                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                        },
                        label = { Text("Edit", style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            if (onSelectSplitMode != null && supportedSplitModes.size > 1) {
                Box {
                    val splitButtonDescription = if (supportedSplitModes.size == 2) {
                        val otherMode = supportedSplitModes.firstOrNull { it != currentSplitMode } ?: currentSplitMode
                        stringResource(splitModeLabelRes(otherMode))
                    } else {
                        stringResource(R.string.player_map_layout_options)
                    }
                    IconButton(
                        onClick = {
                            if (supportedSplitModes.size == 2) {
                                val next = supportedSplitModes.firstOrNull { it != currentSplitMode }
                                    ?: supportedSplitModes.first()
                                onSelectSplitMode(next)
                            } else {
                                showSplitMenu = true
                            }
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        SplitModeGlyph(
                            mode = currentSplitMode,
                            tint = MaterialTheme.colorScheme.primary,
                            contentDescription = splitButtonDescription
                        )
                    }
                    if (supportedSplitModes.size > 2) {
                        DropdownMenu(
                            expanded = showSplitMenu,
                            onDismissRequest = { showSplitMenu = false }
                        ) {
                            supportedSplitModes.forEach { mode ->
                                val isCurrent = mode == currentSplitMode
                                DropdownMenuItem(
                                    text = { Text(stringResource(splitModeLabelRes(mode))) },
                                    leadingIcon = {
                                        SplitModeGlyph(
                                            mode = mode,
                                            tint = if (isCurrent) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            contentDescription = null
                                        )
                                    },
                                    trailingIcon = if (isCurrent) {
                                        { Icon(Icons.Default.Check, contentDescription = null) }
                                    } else {
                                        null
                                    },
                                    onClick = {
                                        showSplitMenu = false
                                        onSelectSplitMode(mode)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            IconButton(
                onClick = onClose,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.player_close_map))
            }
        }

        // Show at most ONE prioritized status strip so the canvas isn't pushed off small viewports.
        val suggestedRoom = suggestedRoomIndex?.let { idx -> activeDoc?.rooms?.getOrNull(idx)?.let { idx to it } }
        when {
            duplicateMergeSuggestion != null && onAcceptDuplicateMerge != null && activeDoc != null -> {
                val (_, existingIdx, _) = duplicateMergeSuggestion
                val dupName = activeDoc.rooms.getOrNull(existingIdx)?.singleLineTitle?.ifBlank { "Room #$existingIdx" }
                if (dupName != null) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onAcceptDuplicateMerge),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Loop back? \"$dupName\" already on map",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Link Existing",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
            crossMapSuggestion != null && onAcceptCrossMapSuggestion != null -> {
                val roomLabel = crossMapSuggestion.document.rooms
                    .getOrNull(crossMapSuggestion.matchedRoomIndex)?.singleLineTitle.orEmpty()
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onAcceptCrossMapSuggestion),
                    color = MaterialTheme.colorScheme.tertiaryContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "\"$roomLabel\" is in ${crossMapSuggestion.file.nameWithoutExtension}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Switch Map",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
            activeDoc != null && isProtectedOriginal && (hasUnsavedChanges || editMode) -> {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = if (hasUnsavedChanges) {
                        MaterialTheme.colorScheme.tertiaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (hasUnsavedChanges) {
                                "Unsaved edits — original untouched"
                            } else {
                                "Original protected — Save As to keep edits"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (hasUnsavedChanges) {
                                MaterialTheme.colorScheme.onTertiaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (hasUnsavedChanges && onDiscardUnsavedClicked != null) {
                            Text(
                                text = "Discard",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.clickable(onClick = onDiscardUnsavedClicked)
                            )
                        }
                        if (onSaveAsClicked != null) {
                            Text(
                                text = stringResource(R.string.map_save_as),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.clickable(onClick = onSaveAsClicked)
                            )
                        }
                    }
                }
            }
            currentRoomIndex == null && suggestedRoom != null -> {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onSelectRoom(suggestedRoom.first)
                            onSetCurrentRoom(suggestedRoom.first)
                        },
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Anchor to \"${suggestedRoom.second.singleLineTitle}\"?",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Set Here",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
            activeDoc != null && !autoFollowEnabled && !autoMapEnabled -> {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onToggleAutoFollow),
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Auto-follow paused — tap to resume",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Resume",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        when {
            loadError != null -> {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(loadError, color = MaterialTheme.colorScheme.error)
                        OutlinedButton(onClick = onImportGmpClicked) {
                            Text("Import .gmp file")
                        }
                    }
                }
            }
            activeDoc == null -> {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = if (availableMaps.isEmpty()) {
                                "No GUEmap (.gmp) file loaded for this game.\nCreate your own live map as you play, download one from IFDB/IF Archive in Library Details, or import a .gmp file."
                            } else {
                                "Pick a .gmp map from the menu above, create a new map, or import a file."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (onCreateNewMapClicked != null) {
                                FilledTonalButton(onClick = onCreateNewMapClicked) {
                                    Text("New Empty Map")
                                }
                            }
                            OutlinedButton(onClick = onImportGmpClicked) {
                                Text("Import .gmp")
                            }
                        }
                    }
                }
            }
            else -> {
                GueMapExplorerPane(
                    doc = activeDoc,
                    selectedRoomIndex = selectedRoomIndex,
                    onSelectRoom = onSelectRoom,
                    mapSessionKey = activeMapFile?.absolutePath ?: activeDoc.name,
                    currentRoomIndex = currentRoomIndex,
                    visitedRooms = visitedRooms,
                    showFullMap = showFullMap,
                    onToggleShowFullMap = onToggleShowFullMap,
                    plannedRoute = plannedRoute,
                    onSetCurrentRoom = onSetCurrentRoom,
                    onStepCommand = onStepCommand,
                    onAutoWalkRoute = onAutoWalkRoute,
                    autoWalkActive = autoWalkActive,
                    onCancelAutoWalk = onCancelAutoWalk,
                    editMode = editMode,
                    autoMapEnabled = autoMapEnabled,
                    canUndoEdit = canUndoEdit,
                    onToggleAutoMap = onToggleAutoMap,
                    onUndoEdit = onUndoEdit,
                    onSaveAsClicked = onSaveAsClicked,
                    onMutateDocument = onMutateDocument,
                    defaultNewRoomTitle = defaultNewRoomTitle,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
            }
        }
    }
}

private fun splitModeLabelRes(mode: PlayerMapSplitMode): Int = when (mode) {
    PlayerMapSplitMode.TOP_BOTTOM -> R.string.player_map_split_top_bottom
    PlayerMapSplitMode.LEFT_RIGHT -> R.string.player_map_split_left_right
    PlayerMapSplitMode.NONE -> R.string.player_map_modal_full
}

@Composable
private fun SplitModeGlyph(
    mode: PlayerMapSplitMode,
    tint: Color,
    contentDescription: String?,
    modifier: Modifier = Modifier
) {
    val semanticsMod = if (contentDescription != null) {
        modifier.semantics { this.contentDescription = contentDescription }
    } else {
        modifier
    }
    Canvas(modifier = semanticsMod.size(20.dp)) {
        val strokePx = 1.6.dp.toPx()
        val inset = strokePx / 2f
        val innerW = size.width - strokePx
        val innerH = size.height - strokePx
        val radius = 3.dp.toPx()

        when (mode) {
            PlayerMapSplitMode.TOP_BOTTOM -> {
                drawRect(
                    color = tint.copy(alpha = 0.28f),
                    topLeft = Offset(inset, inset),
                    size = Size(innerW, innerH * 0.5f)
                )
                drawLine(
                    color = tint,
                    start = Offset(inset, size.height * 0.5f),
                    end = Offset(size.width - inset, size.height * 0.5f),
                    strokeWidth = strokePx
                )
            }
            PlayerMapSplitMode.LEFT_RIGHT -> {
                drawRect(
                    color = tint.copy(alpha = 0.28f),
                    topLeft = Offset(size.width * 0.5f, inset),
                    size = Size(innerW * 0.5f, innerH)
                )
                drawLine(
                    color = tint,
                    start = Offset(size.width * 0.5f, inset),
                    end = Offset(size.width * 0.5f, size.height - inset),
                    strokeWidth = strokePx
                )
            }
            PlayerMapSplitMode.NONE -> {
                drawRect(
                    color = tint.copy(alpha = 0.22f),
                    topLeft = Offset(inset, inset),
                    size = Size(innerW, innerH)
                )
            }
        }

        drawRoundRect(
            color = tint,
            topLeft = Offset(inset, inset),
            size = Size(innerW, innerH),
            cornerRadius = CornerRadius(radius, radius),
            style = Stroke(width = strokePx)
        )
    }
}
