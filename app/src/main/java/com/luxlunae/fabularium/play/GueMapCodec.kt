package com.luxlunae.fabularium.play

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.Charset
import java.util.Locale
import kotlin.math.max

/**
 * Edge connection slot / direction constants matching GUEmap's `RoomCorner` enum.
 */
enum class GueRoomCorner(
    val code: Int,
    val commandWord: String?,
    val displayLabel: String
) {
    N(0, "n", "N"),
    S(1, "s", "S"),
    E(2, "e", "E"),
    W(3, "w", "W"),
    NE(4, "ne", "NE"),
    NW(5, "nw", "NW"),
    SE(6, "se", "SE"),
    SW(7, "sw", "SW"),
    NNE(8, "nne", "NNE"),
    NNW(9, "nnw", "NNW"),
    SSE(10, "sse", "SSE"),
    SSW(11, "ssw", "SSW"),
    CORNER(12, null, "Bend"),
    UP(13, "u", "Up"),
    DOWN(14, "d", "Down"),
    IN(15, "in", "In"),
    OUT(16, "out", "Out");

    val isAttachableCorner: Boolean
        get() = code in 0..12

    companion object {
        private val BY_CODE = entries.associateBy { it.code }

        private val BY_COMMAND = mapOf(
            "n" to N, "north" to N,
            "s" to S, "south" to S,
            "e" to E, "east" to E,
            "w" to W, "west" to W,
            "ne" to NE, "northeast" to NE, "north-east" to NE,
            "nw" to NW, "northwest" to NW, "north-west" to NW,
            "se" to SE, "southeast" to SE, "south-east" to SE,
            "sw" to SW, "southwest" to SW, "south-west" to SW,
            "nne" to NNE, "nnw" to NNW, "sse" to SSE, "ssw" to SSW,
            "u" to UP, "up" to UP,
            "d" to DOWN, "down" to DOWN,
            "in" to IN, "enter" to IN, "inside" to IN,
            "out" to OUT, "exit" to OUT, "leave" to OUT, "outside" to OUT
        )

        private val MOVEMENT_PREFIXES = listOf("go ", "walk ", "head ", "move ", "run ", "step ")
        private val ARTICLES = setOf("the", "a", "an")
        private val IN_PREPOSITIONS = setOf("through", "thru", "into", "inside")
        private val CLIMB_VERBS = setOf("climb", "crawl", "squeeze", "clamber")
        private val IN_ENTRY_NOUNS = setOf(
            "house", "window", "door", "doorway", "building", "room",
            "hut", "cave", "cavern", "tent", "shed", "kitchen", "opening",
            "boat", "ship", "vehicle", "hole", "passage", "tunnel"
        )
        private val CLIMB_UP_NOUNS = setOf(
            "tree", "ladder", "stairs", "staircase", "steps", "rope",
            "wall", "cliff", "hill", "mountain", "vine", "tower"
        )
        private val EXIT_NOUNS = setOf(
            "house", "window", "door", "building", "room", "hut",
            "cave", "tent", "shed", "kitchen", "boat", "ship", "vehicle"
        )

        fun fromCode(code: Int): GueRoomCorner? = BY_CODE[code]

        fun fromCommand(rawCommand: String): GueRoomCorner? {
            var normalized = rawCommand.trim()
                .lowercase(Locale.ROOT)
                .replace(Regex("\\s+"), " ")
            if (normalized.isEmpty()) return null

            BY_COMMAND[normalized]?.let { return it }

            val prefix = MOVEMENT_PREFIXES.firstOrNull { normalized.startsWith(it) }
            if (prefix != null) {
                normalized = normalized.removePrefix(prefix).trim()
                BY_COMMAND[normalized]?.let { return it }
            }

            val words = normalized.split(' ').filter { it.isNotEmpty() && it !in ARTICLES }
            if (words.isEmpty()) return null
            if (words.size == 1) return BY_COMMAND[words[0]]

            val first = words[0]
            val second = words[1]
            return when {
                first == "enter" -> IN
                first == "inside" || first in IN_PREPOSITIONS -> IN
                first == "in" && second in IN_ENTRY_NOUNS -> IN
                first == "exit" || first == "outside" -> OUT
                first == "leave" && second in EXIT_NOUNS -> OUT
                first == "out" && (second == "of" || second in EXIT_NOUNS) -> OUT
                first == "get" && (second == "in" || second == "into" || second == "inside") -> IN
                first == "get" && (second == "out" || second == "outside") -> OUT
                first in CLIMB_VERBS && (second in IN_PREPOSITIONS || second == "in" || second == "window") -> IN
                first in CLIMB_VERBS && (second == "out" || second == "outside") -> OUT
                first in CLIMB_VERBS && second == "down" -> DOWN
                first in CLIMB_VERBS && (second == "up" || second in CLIMB_UP_NOUNS) -> UP
                first == "up" && prefix != null -> UP
                first == "down" && prefix != null -> DOWN
                else -> null
            }
        }
    }
}

object GueRoomFlags {
    const val BORDER = 0x01
    const val CORNER = 0x02
}

object GueEdgeFlags {
    const val NORMAL = 0x00
    const val UP = 0x01
    const val DOWN = 0x02
    const val IN = 0x03
    const val OUT = 0x04
    const val DIRECTION_MASK = 0x07
    const val OBSTRUCTED = 0x08
    const val NO_EXIT = 0x10
    const val UNEXPLORED = 0x20
    const val ONE_WAY = 0x40
    const val NO_ROOM2 = NO_EXIT or UNEXPLORED
}

/**
 * Room or bend node on GUEmap's integer grid.
 *
 * Disk coordinates store `col = pos.x / gridX` and `row = pos.y / -gridY` (bottom edge of the
 * room in GUEmap's Y-up `MM_HIMETRIC` space). In standard screen coordinates (+Y down):
 * `[leftGrid, rightGrid] = [col, col + widthGrid]` and `[topGrid, bottomGrid] = [row - heightGrid, row]`.
 */
data class GueMapRoom(
    val col: Int,
    val row: Int,
    val name: String = "",
    val note: String = "",
    val flags: Int = GueRoomFlags.BORDER
) {
    val isCorner: Boolean
        get() = (flags and GueRoomFlags.CORNER) != 0

    val hasBorder: Boolean
        get() = (flags and GueRoomFlags.BORDER) != 0

    val widthGrid: Int
        get() = if (isCorner) 1 else 3

    val heightGrid: Int
        get() = if (isCorner) 1 else 3

    val leftGrid: Int get() = col
    val rightGrid: Int get() = col + widthGrid
    val topGrid: Int get() = row - heightGrid
    val bottomGrid: Int get() = row

    val titleLines: List<String>
        get() = name.trim()
            .takeIf { it.isNotEmpty() }
            ?.split('\n')
            ?.take(3)
            ?: emptyList()

    val singleLineTitle: String
        get() = titleLines.joinToString(" ").trim()
}

data class GueMapEdge(
    val room1: Int,
    val room2: Int,
    val end1: GueRoomCorner,
    val end2: GueRoomCorner,
    val type1: Int = GueEdgeFlags.NORMAL,
    val type2: Int = GueEdgeFlags.NORMAL
) {
    val hasNoTarget: Boolean
        get() = (type1 and GueEdgeFlags.NO_ROOM2) != 0

    val isOneWay: Boolean
        get() = (type1 and GueEdgeFlags.ONE_WAY) != 0

    val isObstructed: Boolean
        get() = (type1 and GueEdgeFlags.OBSTRUCTED) != 0

    val isNoExit: Boolean
        get() = (type1 and GueEdgeFlags.NO_EXIT) != 0

    val isUnexplored: Boolean
        get() = (type1 and GueEdgeFlags.UNEXPLORED) != 0

    val specialDirection1: GueRoomCorner?
        get() = specialDirectionOf(type1)

    val specialDirection2: GueRoomCorner?
        get() = specialDirectionOf(type2)

    val effectiveDirection1: GueRoomCorner
        get() = specialDirection1 ?: end1

    val effectiveDirection2: GueRoomCorner
        get() = specialDirection2 ?: end2

    private fun specialDirectionOf(type: Int): GueRoomCorner? = when (type and GueEdgeFlags.DIRECTION_MASK) {
        GueEdgeFlags.UP -> GueRoomCorner.UP
        GueEdgeFlags.DOWN -> GueRoomCorner.DOWN
        GueEdgeFlags.IN -> GueRoomCorner.IN
        GueEdgeFlags.OUT -> GueRoomCorner.OUT
        else -> null
    }
}

data class GueMapPage(
    val col: Int,
    val row: Int
)

data class GueMapDocument(
    val name: String = "",
    val note: String = "",
    val rooms: List<GueMapRoom> = emptyList(),
    val edges: List<GueMapEdge> = emptyList(),
    val pages: List<GueMapPage> = emptyList()
)

/**
 * Pure-Kotlin reader and writer for GUEmap binary `.gmp` files (format versions 2–4).
 *
 * Compatible with maps created by desktop GUEmap 1.x / 2.0 rc 1 and archived on IF Archive.
 */
object GueMapCodec {
    private val FILE_HEADER = byteArrayOf(
        0xC7.toByte(), 0x55, 0xC5.toByte(), 0x6D,
        0xE1.toByte(), 0x70, 0x83.toByte(), 0x0D
    )

    private val CP1252: Charset = Charset.forName("windows-1252")

    private const val FC_SIZE_MASK = 0x07
    private const val FC_START_RECORD = 0x09 // octal 0011
    private const val FC_END_RECORD = 0x00   // octal 0000

    private const val REC_MAP = 1
    private const val REC_ROOM = 2
    private const val REC_EDGE = 3
    private const val REC_PAGE = 4

    // Map record field codes
    private const val FC_MAP_NUM_ROOMS = 0x12 // octal 0022
    private const val FC_MAP_NUM_EDGES = 0x1A // octal 0032
    private const val FC_MAP_NAME = 0x20      // octal 0040
    private const val FC_MAP_NOTE = 0x28      // octal 0050
    private const val FC_MAP_SIZE = 0x34      // octal 0064
    private const val FC_MAP_NUM_PAGES = 0x39 // octal 0071

    // Page record field codes
    private const val FC_PAGE_POSITION = 0x14 // octal 0024

    // Room record field codes
    private const val FC_ROOM_NAME = 0x10     // octal 0020
    private const val FC_ROOM_POSITION = 0x1C // octal 0034
    private const val FC_ROOM_NOTE = 0x20     // octal 0040
    private const val FC_ROOM_FLAGS = 0x29    // octal 0051

    // Edge record field codes
    private const val FC_EDGE_END1 = 0x12     // octal 0022
    private const val FC_EDGE_END1_L = 0x13   // octal 0023
    private const val FC_EDGE_END2 = 0x1A     // octal 0032
    private const val FC_EDGE_END2_L = 0x1B   // octal 0033
    private const val FC_EDGE_TYPE = 0x22     // octal 0042

    fun decode(bytes: ByteArray): GueMapDocument = read(ByteArrayInputStream(bytes))

    fun encode(doc: GueMapDocument): ByteArray {
        val baos = ByteArrayOutputStream(2048)
        write(doc, baos)
        return baos.toByteArray()
    }

    fun read(input: InputStream): GueMapDocument {
        val stream = DataInputStream(input.buffered())
        val magic = ByteArray(FILE_HEADER.size)
        stream.readFully(magic)
        if (!magic.contentEquals(FILE_HEADER)) {
            throw IOException("Not a valid GUEmap (.gmp) file")
        }

        val minVersion = readWordLE(stream)
        if (minVersion < 2 || minVersion > 4) {
            throw IOException("Unsupported GUEmap minimum version: $minVersion")
        }
        val writerVersion = readWordLE(stream)
        if (writerVersion < 2 || writerVersion > 4) {
            throw IOException("Unsupported GUEmap writer version: $writerVersion")
        }

        var mapName = ""
        var mapNote = ""
        var roomCount = 0
        var edgeCount = 0
        var pageCount = 0

        findRecord(stream, REC_MAP)
        while (true) {
            val code = readUByte(stream)
            if (code == FC_END_RECORD) break
            when (code) {
                FC_MAP_NAME -> mapName = normalizeNewlines(readGmpString(stream))
                FC_MAP_NOTE -> mapNote = normalizeNewlines(readGmpString(stream))
                FC_MAP_NUM_EDGES -> edgeCount = readWordLE(stream)
                FC_MAP_NUM_PAGES -> pageCount = readUByte(stream)
                FC_MAP_NUM_ROOMS -> roomCount = readWordLE(stream)
                else -> skipField(stream, code)
            }
        }
        if (readUByte(stream) != REC_MAP) {
            throw IOException("Corrupt GUEmap header record terminator")
        }

        val rooms = ArrayList<GueMapRoom>(roomCount)
        repeat(roomCount) {
            findRecord(stream, REC_ROOM)
            var col = 0
            var row = 3
            var name = ""
            var note = ""
            var flags = GueRoomFlags.BORDER
            while (true) {
                val code = readUByte(stream)
                if (code == FC_END_RECORD) break
                when (code) {
                    FC_ROOM_FLAGS -> flags = readUByte(stream)
                    FC_ROOM_NAME -> name = normalizeNewlines(readGmpString(stream))
                    FC_ROOM_NOTE -> note = normalizeNewlines(readGmpString(stream))
                    FC_ROOM_POSITION -> {
                        col = readWordLE(stream)
                        row = readWordLE(stream)
                    }
                    else -> skipField(stream, code)
                }
            }
            if (readUByte(stream) != REC_ROOM) {
                throw IOException("Corrupt GUEmap room record terminator")
            }
            rooms.add(GueMapRoom(col = col, row = row, name = name, note = note, flags = flags))
        }

        val edges = ArrayList<GueMapEdge>(edgeCount)
        repeat(edgeCount) {
            findRecord(stream, REC_EDGE)
            var end1 = GueRoomCorner.N
            var end2 = GueRoomCorner.N
            var room1 = 0
            var room2 = 0
            var type1 = 0
            var type2 = 0
            while (true) {
                val code = readUByte(stream)
                if (code == FC_END_RECORD) break
                when (code) {
                    FC_EDGE_END1 -> {
                        val c = readUByte(stream)
                        end1 = GueRoomCorner.fromCode(c) ?: throw IOException("Invalid edge corner: $c")
                        room1 = readUByte(stream)
                    }
                    FC_EDGE_END1_L -> {
                        val c = readUByte(stream)
                        end1 = GueRoomCorner.fromCode(c) ?: throw IOException("Invalid edge corner: $c")
                        room1 = readWordLE(stream)
                    }
                    FC_EDGE_END2 -> {
                        val c = readUByte(stream)
                        end2 = GueRoomCorner.fromCode(c) ?: throw IOException("Invalid edge corner: $c")
                        room2 = readUByte(stream)
                    }
                    FC_EDGE_END2_L -> {
                        val c = readUByte(stream)
                        end2 = GueRoomCorner.fromCode(c) ?: throw IOException("Invalid edge corner: $c")
                        room2 = readWordLE(stream)
                    }
                    FC_EDGE_TYPE -> {
                        type1 = readUByte(stream)
                        type2 = readUByte(stream)
                    }
                    else -> skipField(stream, code)
                }
            }
            if (readUByte(stream) != REC_EDGE) {
                throw IOException("Corrupt GUEmap edge record terminator")
            }
            if (room1 !in rooms.indices || !end1.isAttachableCorner) {
                throw IOException("Corrupt GUEmap edge room1 reference: $room1")
            }
            val noRoom2 = (type1 and GueEdgeFlags.NO_ROOM2) != 0
            if (!noRoom2 && (room2 !in rooms.indices || room2 == room1 || !end2.isAttachableCorner)) {
                throw IOException("Corrupt GUEmap edge room2 reference: $room2")
            }
            edges.add(GueMapEdge(room1 = room1, room2 = room2, end1 = end1, end2 = end2, type1 = type1, type2 = type2))
        }

        val pages = ArrayList<GueMapPage>(pageCount)
        repeat(pageCount) {
            findRecord(stream, REC_PAGE)
            var col = 0
            var row = 0
            while (true) {
                val code = readUByte(stream)
                if (code == FC_END_RECORD) break
                when (code) {
                    FC_PAGE_POSITION -> {
                        col = readWordLE(stream)
                        row = readWordLE(stream)
                    }
                    else -> skipField(stream, code)
                }
            }
            if (readUByte(stream) != REC_PAGE) {
                throw IOException("Corrupt GUEmap page record terminator")
            }
            pages.add(GueMapPage(col = col, row = row))
        }

        return GueMapDocument(name = mapName, note = mapNote, rooms = rooms, edges = edges, pages = pages)
    }

    fun write(doc: GueMapDocument, output: OutputStream) {
        val rooms = normalizeRoomCoordinates(doc.rooms)
        val gridWidth = max(42, rooms.maxOfOrNull { it.rightGrid } ?: 42)
        val gridHeight = max(53, rooms.maxOfOrNull { it.bottomGrid } ?: 53)
        val minVersion = if (rooms.size > 255 || gridWidth > 42 || gridHeight > 53 || doc.pages.size > 1) 4 else 3

        val out = output.buffered()
        out.write(FILE_HEADER)
        writeWordLE(out, minVersion)
        writeWordLE(out, 4) // writer version 4

        // Map header record
        out.write(FC_START_RECORD)
        out.write(REC_MAP)
        if (doc.name.isNotEmpty()) {
            out.write(FC_MAP_NAME)
            writeGmpString(out, toWindowsNewlines(doc.name))
        }
        if (doc.note.isNotEmpty()) {
            out.write(FC_MAP_NOTE)
            writeGmpString(out, toWindowsNewlines(doc.note))
        }
        out.write(FC_MAP_NUM_ROOMS)
        writeWordLE(out, rooms.size)
        out.write(FC_MAP_NUM_EDGES)
        writeWordLE(out, doc.edges.size)
        out.write(FC_MAP_NUM_PAGES)
        out.write(doc.pages.size.coerceAtMost(250))
        out.write(FC_MAP_SIZE)
        writeWordLE(out, gridWidth)
        writeWordLE(out, gridHeight)
        out.write(FC_END_RECORD)
        out.write(REC_MAP)

        // Room records
        for (room in rooms) {
            out.write(FC_START_RECORD)
            out.write(REC_ROOM)
            out.write(FC_ROOM_POSITION)
            writeWordLE(out, room.col.coerceIn(0, 0xFFFF))
            writeWordLE(out, room.row.coerceIn(room.heightGrid, 0xFFFF))
            if (room.name.isNotEmpty()) {
                out.write(FC_ROOM_NAME)
                writeGmpString(out, toWindowsNewlines(room.name))
            }
            if (room.note.isNotEmpty()) {
                out.write(FC_ROOM_NOTE)
                writeGmpString(out, toWindowsNewlines(room.note))
            }
            if (room.flags != GueRoomFlags.BORDER) {
                out.write(FC_ROOM_FLAGS)
                out.write(room.flags and 0xFF)
            }
            out.write(FC_END_RECORD)
            out.write(REC_ROOM)
        }

        // Edge records
        for (edge in doc.edges) {
            out.write(FC_START_RECORD)
            out.write(REC_EDGE)
            if (edge.room1 > 0xFF) {
                out.write(FC_EDGE_END1_L)
                out.write(edge.end1.code and 0xFF)
                writeWordLE(out, edge.room1)
            } else {
                out.write(FC_EDGE_END1)
                out.write(edge.end1.code and 0xFF)
                out.write(edge.room1 and 0xFF)
            }
            if (edge.type1 != 0 || edge.type2 != 0) {
                out.write(FC_EDGE_TYPE)
                out.write(edge.type1 and 0xFF)
                out.write(edge.type2 and 0xFF)
            }
            if (!edge.hasNoTarget) {
                if (edge.room2 > 0xFF) {
                    out.write(FC_EDGE_END2_L)
                    out.write(edge.end2.code and 0xFF)
                    writeWordLE(out, edge.room2)
                } else {
                    out.write(FC_EDGE_END2)
                    out.write(edge.end2.code and 0xFF)
                    out.write(edge.room2 and 0xFF)
                }
            }
            out.write(FC_END_RECORD)
            out.write(REC_EDGE)
        }

        // Page records
        for (page in doc.pages.take(250)) {
            out.write(FC_START_RECORD)
            out.write(REC_PAGE)
            out.write(FC_PAGE_POSITION)
            writeWordLE(out, page.col.coerceIn(0, 0xFFFF))
            writeWordLE(out, page.row.coerceIn(0, 0xFFFF))
            out.write(FC_END_RECORD)
            out.write(REC_PAGE)
        }
        out.flush()
    }

    private fun normalizeRoomCoordinates(rooms: List<GueMapRoom>): List<GueMapRoom> {
        if (rooms.isEmpty()) return rooms
        val minCol = rooms.minOf { it.col }
        val minTop = rooms.minOf { it.topGrid }
        val shiftCol = if (minCol < 0) -minCol else 0
        val shiftRow = if (minTop < 0) -minTop else 0
        if (shiftCol == 0 && shiftRow == 0) return rooms
        return rooms.map { it.copy(col = it.col + shiftCol, row = it.row + shiftRow) }
    }

    private fun findRecord(stream: DataInputStream, expectedType: Int) {
        while (true) {
            val start = readUByte(stream)
            if (start != FC_START_RECORD) {
                throw IOException("Expected GUEmap record marker, found 0x${start.toString(16)}")
            }
            val type = readUByte(stream)
            if (type == expectedType) return
            while (true) {
                val field = readUByte(stream)
                if (field == FC_END_RECORD) break
                skipField(stream, field)
            }
            val endType = readUByte(stream)
            if (endType != type) {
                throw IOException("Mismatched GUEmap skipped record terminator: $endType != $type")
            }
        }
    }

    private fun skipField(stream: DataInputStream, fieldCode: Int) {
        val len = when (fieldCode and FC_SIZE_MASK) {
            0 -> readStringLength(stream).toLong()
            1 -> 1L
            2 -> 2L
            3 -> 3L
            4 -> 4L
            5 -> 8L
            6 -> readUByte(stream).toLong()
            7 -> readWordLE(stream).toLong()
            else -> 0L
        }
        var remaining = len
        while (remaining > 0) {
            val skipped = stream.skip(remaining)
            if (skipped > 0) {
                remaining -= skipped
            } else {
                if (stream.read() < 0) throw EOFException("Unexpected EOF while skipping field")
                remaining--
            }
        }
    }

    private fun readStringLength(stream: DataInputStream): Int {
        val b = readUByte(stream)
        if (b != 0xFF) return b
        val w = readWordLE(stream)
        if (w != 0xFFFF) return w
        return readDwordLE(stream).toInt()
    }

    private fun readGmpString(stream: DataInputStream): String {
        val len = readStringLength(stream)
        if (len <= 0) return ""
        val buf = ByteArray(len)
        stream.readFully(buf)
        return String(buf, CP1252)
    }

    private fun writeGmpString(out: OutputStream, value: String) {
        val bytes = value.toByteArray(CP1252)
        val len = bytes.size
        when {
            len < 0xFF -> out.write(len)
            len < 0xFFFF -> {
                out.write(0xFF)
                writeWordLE(out, len)
            }
            else -> {
                out.write(0xFF)
                writeWordLE(out, 0xFFFF)
                writeDwordLE(out, len.toLong())
            }
        }
        if (len > 0) out.write(bytes)
    }

    private fun readUByte(stream: DataInputStream): Int {
        val b = stream.read()
        if (b < 0) throw EOFException("Unexpected EOF in GUEmap stream")
        return b and 0xFF
    }

    private fun readWordLE(stream: DataInputStream): Int {
        val b0 = readUByte(stream)
        val b1 = readUByte(stream)
        return b0 or (b1 shl 8)
    }

    private fun readDwordLE(stream: DataInputStream): Long {
        val b0 = readUByte(stream).toLong()
        val b1 = readUByte(stream).toLong()
        val b2 = readUByte(stream).toLong()
        val b3 = readUByte(stream).toLong()
        return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
    }

    private fun writeWordLE(out: OutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value ushr 8) and 0xFF)
    }

    private fun writeDwordLE(out: OutputStream, value: Long) {
        out.write((value and 0xFF).toInt())
        out.write(((value ushr 8) and 0xFF).toInt())
        out.write(((value ushr 16) and 0xFF).toInt())
        out.write(((value ushr 24) and 0xFF).toInt())
    }

    private fun normalizeNewlines(text: String): String =
        text.replace("\r\n", "\n").replace('\r', '\n')

    private fun toWindowsNewlines(text: String): String =
        normalizeNewlines(text).replace("\n", "\r\n")
}

/**
 * Graph navigation and shortest-path solver matching GUEmap's `FindPath.cpp` semantics:
 * intermediate `CORNER` bend waypoints have zero step cost and collapse cleanly into a single
 * interactive-fiction movement command between logical rooms.
 */
object GueMapPathfinder {

    data class ExitLink(
        val edgeIndex: Int,
        val fromRoom: Int,
        val toRoom: Int,
        val direction: GueRoomCorner,
        val isObstructed: Boolean
    )

    data class RouteStep(
        val fromRoom: Int,
        val toRoom: Int,
        val direction: GueRoomCorner,
        val isObstructed: Boolean
    ) {
        val command: String?
            get() = direction.commandWord
    }

    /**
     * Lists outgoing logical room exits from [roomIndex], resolving through any `CORNER` bends.
     * When [allowedRooms] is non-null, only exits terminating at a room in [allowedRooms] are returned.
     */
    fun outgoingExits(
        doc: GueMapDocument,
        roomIndex: Int,
        allowedRooms: Set<Int>? = null
    ): List<ExitLink> {
        if (roomIndex !in doc.rooms.indices) return emptyList()
        val results = mutableListOf<ExitLink>()

        doc.edges.forEachIndexed { idx, edge ->
            if (edge.hasNoTarget) return@forEachIndexed
            val (nextNode, dir) = when {
                edge.room1 == roomIndex -> edge.room2 to edge.effectiveDirection1
                edge.room2 == roomIndex && !edge.isOneWay -> edge.room1 to edge.effectiveDirection2
                else -> return@forEachIndexed
            }
            if (nextNode !in doc.rooms.indices) return@forEachIndexed
            if (dir == GueRoomCorner.CORNER) return@forEachIndexed

            val resolved = resolvePastCorners(doc, firstTarget = nextNode, firstEdgeIndex = idx)
            if (resolved != null &&
                resolved.destRoom != roomIndex &&
                (allowedRooms == null || resolved.destRoom in allowedRooms)
            ) {
                results.add(
                    ExitLink(
                        edgeIndex = idx,
                        fromRoom = roomIndex,
                        toRoom = resolved.destRoom,
                        direction = dir,
                        isObstructed = edge.isObstructed || resolved.hasObstruction
                    )
                )
            }
        }
        return results
    }

    /**
     * Returns the destination room index reached by issuing [command] (e.g. `"n"`, `"north"`, `"u"`)
     * from [fromRoom], or `null` if no unique exit matches that direction.
     */
    fun stepFromRoom(doc: GueMapDocument, fromRoom: Int, command: String): ExitLink? {
        val dir = GueRoomCorner.fromCommand(command) ?: return null
        val matches = outgoingExits(doc, fromRoom).filter { it.direction == dir }
        return if (matches.size == 1) matches.first() else null
    }

    /**
     * Finds the shortest route (minimum room transitions) from [startRoom] to [endRoom],
     * omitting corner bend hops so callers get actionable IF movement commands.
     * When [allowedRooms] is non-null, non-corner rooms outside [allowedRooms] are not traversed.
     */
    fun findShortestPath(
        doc: GueMapDocument,
        startRoom: Int,
        endRoom: Int,
        allowedRooms: Set<Int>? = null
    ): List<RouteStep> {
        val n = doc.rooms.size
        if (startRoom !in 0 until n || endRoom !in 0 until n || startRoom == endRoom) {
            return emptyList()
        }
        if (allowedRooms != null && (startRoom !in allowedRooms || endRoom !in allowedRooms)) {
            return emptyList()
        }

        val dist = IntArray(n) { Int.MAX_VALUE }
        val prevRoom = IntArray(n) { -1 }
        val prevDir = arrayOfNulls<GueRoomCorner>(n)
        val prevObs = BooleanArray(n)

        val deque = ArrayDeque<Int>()
        dist[startRoom] = 0
        deque.addFirst(startRoom)

        while (deque.isNotEmpty()) {
            val u = deque.removeFirst()
            if (u == endRoom) break
            val baseDist = dist[u]

            for (edge in doc.edges) {
                if (edge.hasNoTarget) continue
                val (v, dir) = when {
                    edge.room1 == u -> edge.room2 to edge.effectiveDirection1
                    edge.room2 == u && !edge.isOneWay -> edge.room1 to edge.effectiveDirection2
                    else -> continue
                }
                if (v !in 0 until n) continue
                if (allowedRooms != null && !doc.rooms[v].isCorner && v !in allowedRooms) continue
                val weight = if (dir == GueRoomCorner.CORNER) 0 else 1
                val cand = baseDist + weight
                if (cand < dist[v]) {
                    dist[v] = cand
                    prevRoom[v] = u
                    prevDir[v] = dir
                    prevObs[v] = edge.isObstructed
                    if (weight == 0) {
                        deque.addFirst(v)
                    } else {
                        deque.addLast(v)
                    }
                }
            }
        }

        if (dist[endRoom] == Int.MAX_VALUE) return emptyList()

        // Reconstruct node path and collapse corner-bend hops into direct room-to-room RouteSteps.
        val rawNodes = mutableListOf<Int>()
        var cur = endRoom
        while (cur != -1) {
            rawNodes.add(cur)
            if (cur == startRoom) break
            cur = prevRoom[cur]
        }
        rawNodes.reverse()
        if (rawNodes.firstOrNull() != startRoom) return emptyList()

        val collapsed = mutableListOf<RouteStep>()
        var activeFrom = startRoom
        var activeDir: GueRoomCorner? = null
        var activeObs = false

        for (i in 1 until rawNodes.size) {
            val node = rawNodes[i]
            val dir = prevDir[node]
            if (activeDir == null && dir != null && dir != GueRoomCorner.CORNER) {
                activeDir = dir
            }
            activeObs = activeObs || prevObs[node]
            if (!doc.rooms[node].isCorner && activeDir != null) {
                collapsed.add(
                    RouteStep(
                        fromRoom = activeFrom,
                        toRoom = node,
                        direction = activeDir,
                        isObstructed = activeObs
                    )
                )
                activeFrom = node
                activeDir = null
                activeObs = false
            }
        }
        return collapsed
    }

    private data class CornerResolution(val destRoom: Int, val hasObstruction: Boolean)

    private fun resolvePastCorners(
        doc: GueMapDocument,
        firstTarget: Int,
        firstEdgeIndex: Int
    ): CornerResolution? {
        var curRoom = firstTarget
        var prevEdgeIdx = firstEdgeIndex
        var obs = false
        val visitedCorners = HashSet<Int>()

        while (curRoom in doc.rooms.indices && doc.rooms[curRoom].isCorner) {
            if (!visitedCorners.add(curRoom)) return null
            var nextFound: Triple<Int, Int, Boolean>? = null
            doc.edges.forEachIndexed { idx, edge ->
                if (idx == prevEdgeIdx || edge.hasNoTarget) return@forEachIndexed
                val next = when {
                    edge.room1 == curRoom -> edge.room2
                    edge.room2 == curRoom && !edge.isOneWay -> edge.room1
                    else -> return@forEachIndexed
                }
                nextFound = Triple(next, idx, edge.isObstructed)
                return@forEachIndexed
            }
            val found = nextFound ?: return null
            curRoom = found.first
            prevEdgeIdx = found.second
            obs = obs || found.third
        }
        return if (curRoom in doc.rooms.indices) CornerResolution(curRoom, obs) else null
    }
}

/**
 * Computes spoiler-free visited-only subgraphs containing visited rooms plus any edges and
 * intermediate `CORNER` bend waypoints connecting two visited rooms.
 */
object GueMapFogHelper {

    data class VisibleGraph(
        val visibleRooms: Set<Int>,
        val visibleEdgeIndices: Set<Int>
    )

    fun computeVisibleGraph(doc: GueMapDocument, visitedRooms: Set<Int>): VisibleGraph {
        val validVisited = visitedRooms
            .filter { it in doc.rooms.indices && !doc.rooms[it].isCorner }
            .toSet()
        if (validVisited.isEmpty()) {
            return VisibleGraph(emptySet(), emptySet())
        }

        val visibleRooms = validVisited.toMutableSet()
        val visibleEdges = HashSet<Int>()

        doc.edges.forEachIndexed { idx, edge ->
            if (edge.hasNoTarget) return@forEachIndexed
            if (edge.room1 !in doc.rooms.indices || edge.room2 !in doc.rooms.indices) return@forEachIndexed
            val r1 = doc.rooms[edge.room1]
            val r2 = doc.rooms[edge.room2]
            if (!r1.isCorner && !r2.isCorner) {
                if (edge.room1 in validVisited && edge.room2 in validVisited) {
                    visibleEdges.add(idx)
                }
                return@forEachIndexed
            }

            // Walk corner chains originating from a visited non-corner room
            val startRoom = when {
                edge.room1 in validVisited && r2.isCorner -> edge.room1 to edge.room2
                edge.room2 in validVisited && r1.isCorner -> edge.room2 to edge.room1
                else -> null
            } ?: return@forEachIndexed

            traceVisibleCornerChain(
                doc = doc,
                validVisited = validVisited,
                startRoom = startRoom.first,
                firstCorner = startRoom.second,
                firstEdgeIdx = idx,
                outVisibleRooms = visibleRooms,
                outVisibleEdges = visibleEdges
            )
        }
        return VisibleGraph(visibleRooms = visibleRooms, visibleEdgeIndices = visibleEdges)
    }

    private fun traceVisibleCornerChain(
        doc: GueMapDocument,
        validVisited: Set<Int>,
        startRoom: Int,
        firstCorner: Int,
        firstEdgeIdx: Int,
        outVisibleRooms: MutableSet<Int>,
        outVisibleEdges: MutableSet<Int>
    ) {
        var curNode = firstCorner
        var prevEdgeIdx = firstEdgeIdx
        val seenCorners = HashSet<Int>()
        val chainCorners = mutableListOf(firstCorner)
        val chainEdges = mutableListOf(firstEdgeIdx)

        while (curNode in doc.rooms.indices && doc.rooms[curNode].isCorner) {
            if (!seenCorners.add(curNode)) return
            var nextStep: Pair<Int, Int>? = null
            doc.edges.forEachIndexed { idx, edge ->
                if (idx == prevEdgeIdx || edge.hasNoTarget) return@forEachIndexed
                val next = when (curNode) {
                    edge.room1 -> edge.room2
                    edge.room2 -> edge.room1
                    else -> return@forEachIndexed
                }
                nextStep = next to idx
                return@forEachIndexed
            }
            val found = nextStep ?: return
            curNode = found.first
            prevEdgeIdx = found.second
            chainEdges.add(prevEdgeIdx)
            if (curNode in doc.rooms.indices && doc.rooms[curNode].isCorner) {
                chainCorners.add(curNode)
            } else {
                if (curNode != startRoom && curNode in validVisited) {
                    outVisibleRooms.addAll(chainCorners)
                    outVisibleEdges.addAll(chainEdges)
                }
                return
            }
        }
    }
}
