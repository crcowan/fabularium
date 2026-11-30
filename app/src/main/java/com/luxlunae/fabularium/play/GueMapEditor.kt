package com.luxlunae.fabularium.play

import com.luxlunae.glk.GLKConstants
import com.luxlunae.glk.repository.GlkMapperTelemetry
import com.luxlunae.glk.repository.GlkStyledRun
import java.util.Locale
import kotlin.math.abs

/**
 * Pure-Kotlin immutable graph editor and live auto-mapping engine for [GueMapDocument] maps.
 */
object GueMapEditor {

    data class EdgeSlotSpec(
        val end1: GueRoomCorner,
        val end2: GueRoomCorner,
        val type1DirFlag: Int,
        val type2DirFlag: Int
    )

    data class DeleteRoomResult(
        val document: GueMapDocument,
        val currentRoomIndex: Int?,
        val visitedRooms: Set<Int>
    )

    sealed interface AutoMapOutcome {
        data object Ignored : AutoMapOutcome
        data object Blocked : AutoMapOutcome
        data class MovedExisting(
            val newRoomIndex: Int,
            val direction: GueRoomCorner,
            val updatedDoc: GueMapDocument? = null
        ) : AutoMapOutcome

        data class CreatedRoom(
            val updatedDoc: GueMapDocument,
            val newRoomIndex: Int,
            val direction: GueRoomCorner,
            val title: String,
            val duplicateExistingRoomIndex: Int?
        ) : AutoMapOutcome
    }

    val ALL_DIRECTIONS: List<GueRoomCorner> = listOf(
        GueRoomCorner.N,
        GueRoomCorner.NE,
        GueRoomCorner.E,
        GueRoomCorner.SE,
        GueRoomCorner.S,
        GueRoomCorner.SW,
        GueRoomCorner.W,
        GueRoomCorner.NW,
        GueRoomCorner.NNE,
        GueRoomCorner.NNW,
        GueRoomCorner.SSE,
        GueRoomCorner.SSW,
        GueRoomCorner.UP,
        GueRoomCorner.DOWN,
        GueRoomCorner.IN,
        GueRoomCorner.OUT
    )

    fun createEmpty(name: String, note: String = ""): GueMapDocument =
        GueMapDocument(name = name.trim(), note = note.trim())

    fun gridStepForDirection(dir: GueRoomCorner): Pair<Int, Int> = when (dir) {
        GueRoomCorner.N -> 0 to -5
        GueRoomCorner.S -> 0 to 5
        GueRoomCorner.E -> 5 to 0
        GueRoomCorner.W -> -5 to 0
        GueRoomCorner.NE -> 5 to -5
        GueRoomCorner.NW -> -5 to -5
        GueRoomCorner.SE -> 5 to 5
        GueRoomCorner.SW -> -5 to 5
        GueRoomCorner.NNE -> 3 to -5
        GueRoomCorner.NNW -> -3 to -5
        GueRoomCorner.SSE -> 3 to 5
        GueRoomCorner.SSW -> -3 to 5
        GueRoomCorner.UP -> 4 to -4
        GueRoomCorner.DOWN -> -4 to 4
        GueRoomCorner.IN -> 5 to -1
        GueRoomCorner.OUT -> -5 to 1
        GueRoomCorner.CORNER -> 3 to 0
    }

    fun defaultEdgeSlots(dir: GueRoomCorner): EdgeSlotSpec = when (dir) {
        GueRoomCorner.N -> EdgeSlotSpec(GueRoomCorner.N, GueRoomCorner.S, GueEdgeFlags.NORMAL, GueEdgeFlags.NORMAL)
        GueRoomCorner.S -> EdgeSlotSpec(GueRoomCorner.S, GueRoomCorner.N, GueEdgeFlags.NORMAL, GueEdgeFlags.NORMAL)
        GueRoomCorner.E -> EdgeSlotSpec(GueRoomCorner.E, GueRoomCorner.W, GueEdgeFlags.NORMAL, GueEdgeFlags.NORMAL)
        GueRoomCorner.W -> EdgeSlotSpec(GueRoomCorner.W, GueRoomCorner.E, GueEdgeFlags.NORMAL, GueEdgeFlags.NORMAL)
        GueRoomCorner.NE -> EdgeSlotSpec(GueRoomCorner.NE, GueRoomCorner.SW, GueEdgeFlags.NORMAL, GueEdgeFlags.NORMAL)
        GueRoomCorner.SW -> EdgeSlotSpec(GueRoomCorner.SW, GueRoomCorner.NE, GueEdgeFlags.NORMAL, GueEdgeFlags.NORMAL)
        GueRoomCorner.NW -> EdgeSlotSpec(GueRoomCorner.NW, GueRoomCorner.SE, GueEdgeFlags.NORMAL, GueEdgeFlags.NORMAL)
        GueRoomCorner.SE -> EdgeSlotSpec(GueRoomCorner.SE, GueRoomCorner.NW, GueEdgeFlags.NORMAL, GueEdgeFlags.NORMAL)
        GueRoomCorner.NNE -> EdgeSlotSpec(GueRoomCorner.NNE, GueRoomCorner.SSW, GueEdgeFlags.NORMAL, GueEdgeFlags.NORMAL)
        GueRoomCorner.SSW -> EdgeSlotSpec(GueRoomCorner.SSW, GueRoomCorner.NNE, GueEdgeFlags.NORMAL, GueEdgeFlags.NORMAL)
        GueRoomCorner.NNW -> EdgeSlotSpec(GueRoomCorner.NNW, GueRoomCorner.SSE, GueEdgeFlags.NORMAL, GueEdgeFlags.NORMAL)
        GueRoomCorner.SSE -> EdgeSlotSpec(GueRoomCorner.SSE, GueRoomCorner.NNW, GueEdgeFlags.NORMAL, GueEdgeFlags.NORMAL)
        GueRoomCorner.UP -> EdgeSlotSpec(GueRoomCorner.NE, GueRoomCorner.SW, GueEdgeFlags.UP, GueEdgeFlags.DOWN)
        GueRoomCorner.DOWN -> EdgeSlotSpec(GueRoomCorner.SW, GueRoomCorner.NE, GueEdgeFlags.DOWN, GueEdgeFlags.UP)
        GueRoomCorner.IN -> EdgeSlotSpec(GueRoomCorner.E, GueRoomCorner.W, GueEdgeFlags.IN, GueEdgeFlags.OUT)
        GueRoomCorner.OUT -> EdgeSlotSpec(GueRoomCorner.W, GueRoomCorner.E, GueEdgeFlags.OUT, GueEdgeFlags.IN)
        GueRoomCorner.CORNER -> EdgeSlotSpec(GueRoomCorner.CORNER, GueRoomCorner.CORNER, GueEdgeFlags.NORMAL, GueEdgeFlags.NORMAL)
    }

    fun oppositeDirection(dir: GueRoomCorner): GueRoomCorner = when (dir) {
        GueRoomCorner.N -> GueRoomCorner.S
        GueRoomCorner.S -> GueRoomCorner.N
        GueRoomCorner.E -> GueRoomCorner.W
        GueRoomCorner.W -> GueRoomCorner.E
        GueRoomCorner.NE -> GueRoomCorner.SW
        GueRoomCorner.SW -> GueRoomCorner.NE
        GueRoomCorner.NW -> GueRoomCorner.SE
        GueRoomCorner.SE -> GueRoomCorner.NW
        GueRoomCorner.NNE -> GueRoomCorner.SSW
        GueRoomCorner.SSW -> GueRoomCorner.NNE
        GueRoomCorner.NNW -> GueRoomCorner.SSE
        GueRoomCorner.SSE -> GueRoomCorner.NNW
        GueRoomCorner.UP -> GueRoomCorner.DOWN
        GueRoomCorner.DOWN -> GueRoomCorner.UP
        GueRoomCorner.IN -> GueRoomCorner.OUT
        GueRoomCorner.OUT -> GueRoomCorner.IN
        GueRoomCorner.CORNER -> GueRoomCorner.CORNER
    }

    fun addRoom(
        doc: GueMapDocument,
        col: Int,
        row: Int,
        name: String,
        note: String = "",
        flags: Int = GueRoomFlags.BORDER
    ): Pair<GueMapDocument, Int> {
        val room = GueMapRoom(
            col = col,
            row = row,
            name = name.trim(),
            note = note.trim(),
            flags = flags
        )
        val updated = doc.copy(rooms = doc.rooms + room)
        return updated to updated.rooms.lastIndex
    }

    fun addCorner(doc: GueMapDocument, col: Int, row: Int): Pair<GueMapDocument, Int> =
        addRoom(doc, col = col, row = row, name = "", note = "", flags = GueRoomFlags.CORNER)

    fun moveRoom(doc: GueMapDocument, roomIndex: Int, newCol: Int, newRow: Int): GueMapDocument {
        val existing = doc.rooms.getOrNull(roomIndex) ?: return doc
        val updatedRooms = doc.rooms.toMutableList()
        updatedRooms[roomIndex] = existing.copy(col = newCol, row = newRow)
        return doc.copy(rooms = updatedRooms)
    }

    fun updateRoomMetadata(
        doc: GueMapDocument,
        roomIndex: Int,
        name: String,
        note: String,
        hasBorder: Boolean
    ): GueMapDocument {
        val existing = doc.rooms.getOrNull(roomIndex) ?: return doc
        val nextFlags = if (existing.isCorner) {
            existing.flags
        } else if (hasBorder) {
            (existing.flags and GueRoomFlags.CORNER.inv()) or GueRoomFlags.BORDER
        } else {
            existing.flags and GueRoomFlags.BORDER.inv()
        }
        val updatedRooms = doc.rooms.toMutableList()
        updatedRooms[roomIndex] = existing.copy(
            name = name.trimEnd(),
            note = note.trimEnd(),
            flags = nextFlags
        )
        return doc.copy(rooms = updatedRooms)
    }

    fun updateMapMetadata(doc: GueMapDocument, name: String, note: String): GueMapDocument =
        doc.copy(name = name.trim(), note = note.trim())

    fun connectRooms(
        doc: GueMapDocument,
        fromRoom: Int,
        toRoom: Int,
        direction: GueRoomCorner,
        oneWay: Boolean = false,
        obstructed: Boolean = false
    ): GueMapDocument {
        if (fromRoom !in doc.rooms.indices || toRoom !in doc.rooms.indices || fromRoom == toRoom) {
            return doc
        }
        if (direction == GueRoomCorner.CORNER) return doc

        val spec = defaultEdgeSlots(direction)
        val type1 = spec.type1DirFlag or
            (if (oneWay) GueEdgeFlags.ONE_WAY else 0) or
            (if (obstructed) GueEdgeFlags.OBSTRUCTED else 0)
        val type2 = if (oneWay) GueEdgeFlags.NORMAL else spec.type2DirFlag

        val newEdge = GueMapEdge(
            room1 = fromRoom,
            room2 = toRoom,
            end1 = spec.end1,
            end2 = spec.end2,
            type1 = type1,
            type2 = type2
        )

        // Avoid duplicate edge with identical endpoints/direction; update flags in place instead
        val existingIdx = doc.edges.indexOfFirst { e ->
            !e.hasNoTarget &&
                ((e.room1 == fromRoom && e.room2 == toRoom && e.effectiveDirection1 == direction) ||
                    (!e.isOneWay && e.room2 == fromRoom && e.room1 == toRoom && e.effectiveDirection2 == direction))
        }
        if (existingIdx >= 0) {
            val nextEdges = doc.edges.toMutableList()
            nextEdges[existingIdx] = newEdge
            return doc.copy(edges = nextEdges)
        }

        // Remove any lingering unexplored/no-exit stub in the exact same outgoing slot
        val prunedEdges = doc.edges.filterNot { e ->
            e.hasNoTarget && e.room1 == fromRoom && e.effectiveDirection1 == direction
        }
        return doc.copy(edges = prunedEdges + newEdge)
    }

    fun addStubEdge(
        doc: GueMapDocument,
        fromRoom: Int,
        direction: GueRoomCorner,
        stubType: Int = GueEdgeFlags.UNEXPLORED
    ): GueMapDocument {
        if (fromRoom !in doc.rooms.indices || direction == GueRoomCorner.CORNER) return doc
        val flag = when (stubType) {
            GueEdgeFlags.NO_EXIT -> GueEdgeFlags.NO_EXIT
            else -> GueEdgeFlags.UNEXPLORED
        }
        val spec = defaultEdgeSlots(direction)
        val stub = GueMapEdge(
            room1 = fromRoom,
            room2 = 0,
            end1 = spec.end1,
            end2 = spec.end2,
            type1 = spec.type1DirFlag or flag,
            type2 = GueEdgeFlags.NORMAL
        )
        val filtered = doc.edges.filterNot { e ->
            e.hasNoTarget && e.room1 == fromRoom && e.end1 == spec.end1 && e.specialDirection1 == direction.takeIf { it.code > 12 }
        }
        return doc.copy(edges = filtered + stub)
    }

    fun toggleEdgeFlags(
        doc: GueMapDocument,
        edgeIndex: Int,
        oneWay: Boolean? = null,
        obstructed: Boolean? = null,
        reverseDirection: Boolean = false
    ): GueMapDocument {
        val edge = doc.edges.getOrNull(edgeIndex) ?: return doc
        if (edge.hasNoTarget) return doc
        var updated = edge
        if (reverseDirection) {
            val dirMask1 = updated.type1 and GueEdgeFlags.DIRECTION_MASK
            val dirMask2 = updated.type2 and GueEdgeFlags.DIRECTION_MASK
            val flagsWithoutDir1 = updated.type1 and GueEdgeFlags.DIRECTION_MASK.inv()
            val flagsWithoutDir2 = updated.type2 and GueEdgeFlags.DIRECTION_MASK.inv()
            updated = updated.copy(
                room1 = updated.room2,
                room2 = updated.room1,
                end1 = updated.end2,
                end2 = updated.end1,
                type1 = flagsWithoutDir1 or dirMask2,
                type2 = flagsWithoutDir2 or dirMask1
            )
        }
        var nextType1 = updated.type1
        if (oneWay != null) {
            nextType1 = if (oneWay) {
                nextType1 or GueEdgeFlags.ONE_WAY
            } else {
                nextType1 and GueEdgeFlags.ONE_WAY.inv()
            }
        }
        if (obstructed != null) {
            nextType1 = if (obstructed) {
                nextType1 or GueEdgeFlags.OBSTRUCTED
            } else {
                nextType1 and GueEdgeFlags.OBSTRUCTED.inv()
            }
        }
        val nextEdges = doc.edges.toMutableList()
        nextEdges[edgeIndex] = updated.copy(type1 = nextType1)
        return doc.copy(edges = nextEdges)
    }

    fun insertCornerOnEdge(doc: GueMapDocument, edgeIndex: Int): Pair<GueMapDocument, Int>? {
        val edge = doc.edges.getOrNull(edgeIndex) ?: return null
        if (edge.hasNoTarget) return null
        val r1 = doc.rooms.getOrNull(edge.room1) ?: return null
        val r2 = doc.rooms.getOrNull(edge.room2) ?: return null

        val midCol = ((r1.leftGrid + r1.rightGrid) + (r2.leftGrid + r2.rightGrid)) / 4
        var midRow = ((r1.topGrid + r1.bottomGrid) + (r2.topGrid + r2.bottomGrid)) / 4
        // Slight visual offset when completely colinear on Y axis so corner node is easy to grab
        if (r1.row == r2.row && abs(r1.col - r2.col) >= 4) {
            midRow = r1.row - 1
        }
        val corner = GueMapRoom(col = midCol, row = midRow, name = "", note = "", flags = GueRoomFlags.CORNER)
        val cornerIdx = doc.rooms.size

        val e1 = GueMapEdge(
            room1 = edge.room1,
            room2 = cornerIdx,
            end1 = edge.end1,
            end2 = GueRoomCorner.CORNER,
            type1 = edge.type1,
            type2 = GueEdgeFlags.NORMAL
        )
        val e2 = GueMapEdge(
            room1 = cornerIdx,
            room2 = edge.room2,
            end1 = GueRoomCorner.CORNER,
            end2 = edge.end2,
            type1 = edge.type1 and (GueEdgeFlags.ONE_WAY or GueEdgeFlags.OBSTRUCTED),
            type2 = edge.type2
        )
        val nextEdges = doc.edges.toMutableList()
        nextEdges.removeAt(edgeIndex)
        nextEdges.add(edgeIndex, e1)
        nextEdges.add(edgeIndex + 1, e2)
        return doc.copy(rooms = doc.rooms + corner, edges = nextEdges) to cornerIdx
    }

    fun deleteEdge(doc: GueMapDocument, edgeIndex: Int): GueMapDocument {
        if (edgeIndex !in doc.edges.indices) return doc
        val nextEdges = doc.edges.toMutableList()
        nextEdges.removeAt(edgeIndex)
        return doc.copy(edges = nextEdges)
    }

    fun deleteRoom(
        doc: GueMapDocument,
        roomIndex: Int,
        currentRoomIndex: Int?,
        visitedRooms: Set<Int>
    ): DeleteRoomResult {
        if (roomIndex !in doc.rooms.indices) {
            return DeleteRoomResult(doc, currentRoomIndex, visitedRooms)
        }
        val nextRooms = doc.rooms.toMutableList().apply { removeAt(roomIndex) }
        val remap: (Int) -> Int = { idx -> if (idx > roomIndex) idx - 1 else idx }

        val nextEdges = doc.edges.mapNotNull { edge ->
            if (edge.room1 == roomIndex || (!edge.hasNoTarget && edge.room2 == roomIndex)) {
                null
            } else {
                edge.copy(
                    room1 = remap(edge.room1),
                    room2 = if (edge.hasNoTarget) 0 else remap(edge.room2)
                )
            }
        }
        val nextCurrent = when {
            currentRoomIndex == null -> null
            currentRoomIndex == roomIndex -> null
            currentRoomIndex > roomIndex -> currentRoomIndex - 1
            else -> currentRoomIndex
        }
        val nextVisited = visitedRooms
            .filter { it != roomIndex && it in doc.rooms.indices }
            .map(remap)
            .toSet()

        return DeleteRoomResult(
            document = doc.copy(rooms = nextRooms, edges = nextEdges),
            currentRoomIndex = nextCurrent,
            visitedRooms = nextVisited
        )
    }

    fun findFreeGridPosition(
        doc: GueMapDocument,
        desiredCol: Int,
        desiredRow: Int,
        stepCol: Int = 5,
        stepRow: Int = 0
    ): Pair<Int, Int> {
        fun isOccupied(col: Int, row: Int): Boolean =
            doc.rooms.any { !it.isCorner && abs(it.col - col) < 4 && abs(it.row - row) < 4 }

        if (!isOccupied(desiredCol, desiredRow)) {
            return desiredCol to desiredRow
        }

        // First walk along the intended movement ray
        val rayStepC = stepCol.coerceIn(-6, 6).let { if (it == 0 && stepRow == 0) 5 else it }
        val rayStepR = stepRow.coerceIn(-6, 6)
        for (k in 1..12) {
            val c = desiredCol + rayStepC * k
            val r = desiredRow + rayStepR * k
            if (!isOccupied(c, r)) return c to r
        }

        // Fall back to expanding diamond ring around desired spot
        for (radius in 1..12) {
            val d = radius * 5
            val offsets = listOf(d to 0, -d to 0, 0 to d, 0 to -d, d to d, -d to d, d to -d, -d to -d)
            for ((dc, dr) in offsets) {
                if (!isOccupied(desiredCol + dc, desiredRow + dr)) {
                    return (desiredCol + dc) to (desiredRow + dr)
                }
            }
        }
        return desiredCol to desiredRow
    }

    /**
     * Normalizes negative coordinates upward so `.gmp` export / on-disk storage keeps identical
     * coordinates to the in-memory view. Shifts all rooms & page markers together.
     */
    fun normalizePositiveCoords(doc: GueMapDocument): GueMapDocument {
        if (doc.rooms.isEmpty()) return doc
        val minCol = doc.rooms.minOf { it.col }
        val minTop = doc.rooms.minOf { it.topGrid }
        val shiftCol = if (minCol < 0) -minCol + 4 else 0
        val shiftRow = if (minTop < 0) -minTop + 4 else 0
        if (shiftCol == 0 && shiftRow == 0) return doc
        return doc.copy(
            rooms = doc.rooms.map { it.copy(col = it.col + shiftCol, row = it.row + shiftRow) },
            pages = doc.pages.map { it.copy(col = it.col + shiftCol, row = it.row + shiftRow) }
        )
    }

    /**
     * Extracts the best human-readable room title from Glk status grid lines and/or newly
     * arrived `TextBuffer` runs (supports Infocom/Inform status bars as well as Magnetic
     * Scrolls / Glulx / TADS subheader room headings).
     */
    fun extractRoomTitle(
        statusLines: List<String>,
        deltaRuns: List<GlkStyledRun> = emptyList(),
        telemetry: GlkMapperTelemetry = GlkMapperTelemetry()
    ): String? {
        for (line in statusLines) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val leftChunk = trimmed.split(
                Regex("\\s{2,}|\\s+(?=(?:Score|Moves|Time|Turns)\\s*:)", RegexOption.IGNORE_CASE)
            ).firstOrNull()?.trim().orEmpty()
            val cleaned = GueMapAutoFollowEngine.stripVehiclePostureSuffix(leftChunk)
            if (isPlausibleRoomTitle(cleaned)) {
                return cleaned
            }
            if (cleaned != leftChunk && isPlausibleRoomTitle(leftChunk)) {
                return leftChunk
            }
        }

        if (telemetry.hasRoomName) {
            val cleanedTelemetry = GueMapAutoFollowEngine.stripVehiclePostureSuffix(telemetry.roomName)
            if (isPlausibleRoomTitle(cleanedTelemetry)) {
                return cleanedTelemetry
            }
        }

        // Check styled room headings from newly appended TextBuffer output
        for (run in deltaRuns) {
            val isHeading = run.styleId == GLKConstants.style_Subheader ||
                run.styleId == GLKConstants.style_Header ||
                run.isBold
            if (!isHeading) continue
            val firstLine = run.text.lineSequence()
                .map { GueMapAutoFollowEngine.stripVehiclePostureSuffix(it.trim()) }
                .firstOrNull { isPlausibleRoomTitle(it) }
            if (firstLine != null) {
                return firstLine
            }
        }
        return null
    }

    private fun isPlausibleRoomTitle(raw: String): Boolean {
        if (raw.length < 3 || raw.length > 48) return false
        val lower = raw.lowercase(Locale.ROOT)
        if (lower.startsWith(">") || lower.startsWith("--") || lower.startsWith("copyright")) return false
        if (lower.startsWith("score:") || lower.startsWith("moves:") || lower.startsWith("release ")) return false
        if (raw.endsWith(".")) return false
        return raw.any { it.isLetter() }
    }

    /**
     * Evaluates a turn when Live Auto-Mapping is active: moves along existing mapped links,
     * halts cleanly on refusal messages, and creates a newly connected room when stepping in an
     * unmapped direction.
     */
    fun autoMapStep(
        doc: GueMapDocument,
        currentRoomIndex: Int,
        command: String,
        transcriptDelta: String,
        deltaRuns: List<GlkStyledRun> = emptyList(),
        statusLines: List<String> = emptyList(),
        telemetry: GlkMapperTelemetry = GlkMapperTelemetry(),
        roomKeyToIndex: Map<String, Int> = emptyMap(),
        previousRoomKey: String = ""
    ): AutoMapOutcome {
        if (currentRoomIndex !in doc.rooms.indices) return AutoMapOutcome.Ignored
        val dir = GueRoomCorner.fromCommand(command) ?: return AutoMapOutcome.Ignored
        if (dir == GueRoomCorner.CORNER) return AutoMapOutcome.Ignored

        val originRoom = doc.rooms[currentRoomIndex]
        val inferredTitle = extractRoomTitle(statusLines, deltaRuns, telemetry)
        val normalizedInferred = inferredTitle?.let(::normalizeForDuplicate)
        val originTitleNorm = normalizeForDuplicate(originRoom.titleLines.firstOrNull() ?: originRoom.singleLineTitle)
        val statusMovedToNewTitle = normalizedInferred != null &&
            normalizedInferred.length >= 3 &&
            originTitleNorm.isNotEmpty() &&
            normalizedInferred != originTitleNorm

        val existing = GueMapPathfinder.outgoingExits(doc, currentRoomIndex).filter { it.direction == dir }
        val vmConfirmedSameRoom = telemetry.hasRoomId &&
            previousRoomKey.isNotEmpty() &&
            telemetry.roomKey == previousRoomKey &&
            !statusMovedToNewTitle
        if (vmConfirmedSameRoom) {
            val selfLoop = existing.firstOrNull { it.toRoom == currentRoomIndex }
            return if (selfLoop != null) {
                AutoMapOutcome.MovedExisting(currentRoomIndex, dir, null)
            } else {
                AutoMapOutcome.Blocked
            }
        }

        val vmConfirmedMove = telemetry.hasRoomId &&
            previousRoomKey.isNotEmpty() &&
            telemetry.roomKey != previousRoomKey
        if (!vmConfirmedMove && !statusMovedToNewTitle && GueMapAutoFollowEngine.isBlockedOutput(transcriptDelta)) {
            return AutoMapOutcome.Blocked
        }

        if (existing.size == 1) {
            val targetIdx = existing.first().toRoom
            val targetRoom = doc.rooms.getOrNull(targetIdx)
            val upgradedDoc = if (
                inferredTitle != null &&
                targetRoom != null &&
                (targetRoom.name.isBlank() || targetRoom.name.startsWith("Room #"))
            ) {
                updateRoomMetadata(doc, targetIdx, inferredTitle, targetRoom.note, targetRoom.hasBorder)
            } else {
                null
            }
            return AutoMapOutcome.MovedExisting(targetIdx, dir, upgradedDoc)
        }
        if (existing.size > 1) return AutoMapOutcome.Ignored

        if (normalizedInferred != null && normalizedInferred.length >= 3 &&
            (dir == GueRoomCorner.IN || dir == GueRoomCorner.OUT)
        ) {
            val adjTitleMatches = GueMapPathfinder.outgoingExits(doc, currentRoomIndex).filter { exit ->
                val exitRoom = doc.rooms[exit.toRoom]
                normalizeForDuplicate(exitRoom.singleLineTitle) == normalizedInferred ||
                    normalizeForDuplicate(exitRoom.titleLines.firstOrNull().orEmpty()) == normalizedInferred
            }
            if (adjTitleMatches.size == 1) {
                val adj = adjTitleMatches.first()
                return AutoMapOutcome.MovedExisting(adj.toRoom, adj.direction, null)
            }
        }
        val boundDuplicateIdx = if (telemetry.hasRoomId) {
            roomKeyToIndex[telemetry.roomKey]?.takeIf { it in doc.rooms.indices && it != currentRoomIndex }
        } else {
            null
        }
        val duplicateIdx = boundDuplicateIdx ?: if (normalizedInferred != null && normalizedInferred.length >= 3) {
            doc.rooms.indexOfFirst { idxRoom ->
                !idxRoom.isCorner && (normalizeForDuplicate(idxRoom.singleLineTitle) == normalizedInferred ||
                    normalizeForDuplicate(idxRoom.titleLines.firstOrNull().orEmpty()) == normalizedInferred)
            }.takeIf { it >= 0 && it != currentRoomIndex }
        } else {
            null
        }

        val fallbackNum = doc.rooms.count { !it.isCorner } + 1
        val finalTitle = inferredTitle ?: "Room #$fallbackNum"
        val (stepCol, stepRow) = gridStepForDirection(dir)
        val (freeCol, freeRow) = findFreeGridPosition(
            doc = doc,
            desiredCol = originRoom.col + stepCol,
            desiredRow = originRoom.row + stepRow,
            stepCol = stepCol,
            stepRow = stepRow
        )

        val (docWithRoom, newIdx) = addRoom(doc, col = freeCol, row = freeRow, name = finalTitle)
        val connectedDoc = connectRooms(docWithRoom, fromRoom = currentRoomIndex, toRoom = newIdx, direction = dir)
        val normalizedDoc = normalizePositiveCoords(connectedDoc)

        return AutoMapOutcome.CreatedRoom(
            updatedDoc = normalizedDoc,
            newRoomIndex = newIdx,
            direction = dir,
            title = finalTitle,
            duplicateExistingRoomIndex = duplicateIdx
        )
    }

    /**
     * Replaces an auto-created newly added room with a direct link to [existingTargetRoomIndex]
     * (used when the player walked in a loop back to an existing named location).
     */
    fun relinkCreatedRoomToExisting(
        doc: GueMapDocument,
        fromRoomIndex: Int,
        createdRoomIndex: Int,
        existingTargetRoomIndex: Int,
        direction: GueRoomCorner,
        visitedRooms: Set<Int>
    ): DeleteRoomResult {
        if (fromRoomIndex !in doc.rooms.indices ||
            createdRoomIndex !in doc.rooms.indices ||
            existingTargetRoomIndex !in doc.rooms.indices ||
            fromRoomIndex == existingTargetRoomIndex
        ) {
            return DeleteRoomResult(doc, fromRoomIndex, visitedRooms)
        }
        val deleted = deleteRoom(
            doc = doc,
            roomIndex = createdRoomIndex,
            currentRoomIndex = existingTargetRoomIndex,
            visitedRooms = visitedRooms
        )
        val remappedFrom = if (fromRoomIndex > createdRoomIndex) fromRoomIndex - 1 else fromRoomIndex
        val remappedTarget = if (existingTargetRoomIndex > createdRoomIndex) {
            existingTargetRoomIndex - 1
        } else {
            existingTargetRoomIndex
        }
        val relinked = connectRooms(
            doc = deleted.document,
            fromRoom = remappedFrom,
            toRoom = remappedTarget,
            direction = direction
        )
        return deleted.copy(
            document = relinked,
            currentRoomIndex = remappedTarget,
            visitedRooms = deleted.visitedRooms + remappedTarget
        )
    }

    private fun normalizeForDuplicate(raw: String): String =
        raw.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
}
