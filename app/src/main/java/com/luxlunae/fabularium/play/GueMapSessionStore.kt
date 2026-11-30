package com.luxlunae.fabularium.play

import android.content.Context
import android.net.Uri
import com.luxlunae.fabularium.storage.FabulariumStorageManager
import com.luxlunae.glk.repository.GlkMapperTelemetry
import com.luxlunae.glk.repository.GlkStyledRun
import java.io.File
import java.io.IOException
import java.util.Locale

/**
 * Runtime follow-along state persisted alongside standard `.gmp` map files in a
 * lightweight sidecar (`GameData/<ifid>/maps/map_state.json`), keeping exported `.gmp`
 * files 100% compatible with GUEmap and IF Archive tools.
 */
data class GueMapFollowState(
    val activeMapPath: String = "",
    val currentRoomIndex: Int? = null,
    val visitedRooms: Set<Int> = emptySet(),
    val autoFollowEnabled: Boolean = true,
    val showFullMap: Boolean = false,
    val autoMapEnabled: Boolean = false,
    val roomKeyBindings: Map<String, Int> = emptyMap()
) {
    /**
     * Clears session-ephemeral room position and visited trail while preserving user preferences
     * and learned VM room-key bindings for the active map.
     */
    fun clearSessionProgress(): GueMapFollowState = copy(
        currentRoomIndex = null,
        visitedRooms = emptySet()
    )
}

/**
 * Per-save-file map snapshot stored in `GameData/<ifid>/maps/map_saves.json` so saving and
 * restoring a `.glksave` slot restores the exact active map, room, and visited set.
 */
data class GueMapSaveSlotSnapshot(
    val saveKey: String,
    val mapPath: String,
    val currentRoomIndex: Int?,
    val visitedRooms: Set<Int>,
    val roomKey: String = ""
)

/**
 * Pure-Kotlin JSON codec for [GueMapFollowState] (safe for JVM unit tests without Android org.json stubs).
 */
object GueMapFollowStateJson {

    fun encode(state: GueMapFollowState): String {
        val sb = StringBuilder(256)
        sb.append("{\n")
        sb.append("  \"activeMapPath\": \"").append(escapeJson(state.activeMapPath)).append("\",\n")
        sb.append("  \"currentRoomIndex\": ")
        if (state.currentRoomIndex == null) sb.append("null") else sb.append(state.currentRoomIndex)
        sb.append(",\n")
        sb.append("  \"autoFollowEnabled\": ").append(state.autoFollowEnabled).append(",\n")
        sb.append("  \"showFullMap\": ").append(state.showFullMap).append(",\n")
        sb.append("  \"autoMapEnabled\": ").append(state.autoMapEnabled).append(",\n")
        sb.append("  \"visitedRooms\": [")
        sb.append(state.visitedRooms.sorted().joinToString(", "))
        sb.append("],\n")
        sb.append("  \"roomKeyBindings\": {")
        if (state.roomKeyBindings.isNotEmpty()) {
            sb.append(
                state.roomKeyBindings.entries
                    .sortedBy { it.key }
                    .joinToString(", ") { (k, v) -> "\"${escapeJson(k)}\": $v" }
            )
        }
        sb.append("}\n}")
        return sb.toString()
    }

    fun decode(raw: String): GueMapFollowState {
        if (raw.isBlank()) return GueMapFollowState()
        val activeMapPath = extractJsonString(raw, "activeMapPath") ?: ""
        val currentRoomIndex = extractJsonIntOrNull(raw, "currentRoomIndex")
        val autoFollow = extractJsonBoolean(raw, "autoFollowEnabled") ?: true
        val showFullMap = extractJsonBoolean(raw, "showFullMap") ?: false
        val autoMap = extractJsonBoolean(raw, "autoMapEnabled") ?: false
        val visited = extractJsonIntArray(raw, "visitedRooms").toSet()
        val roomKeyBindings = extractJsonIntMap(raw, "roomKeyBindings")
        return GueMapFollowState(
            activeMapPath = activeMapPath,
            currentRoomIndex = currentRoomIndex,
            visitedRooms = visited,
            autoFollowEnabled = autoFollow,
            showFullMap = showFullMap,
            autoMapEnabled = autoMap,
            roomKeyBindings = roomKeyBindings
        )
    }

    internal fun escapeJson(value: String): String = buildString(value.length + 8) {
        for (ch in value) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(ch)
            }
        }
    }

    internal fun extractJsonString(json: String, key: String): String? {
        val marker = "\"$key\""
        val keyIdx = json.indexOf(marker)
        if (keyIdx < 0) return null
        val colonIdx = json.indexOf(':', keyIdx + marker.length)
        if (colonIdx < 0) return null
        var i = colonIdx + 1
        while (i < json.length && json[i].isWhitespace()) i++
        if (i >= json.length || json[i] != '"') return null
        i++
        val sb = StringBuilder()
        while (i < json.length) {
            val ch = json[i++]
            if (ch == '"') return sb.toString()
            if (ch == '\\' && i < json.length) {
                when (val esc = json[i++]) {
                    '\\', '"', '/' -> sb.append(esc)
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    else -> sb.append(esc)
                }
            } else {
                sb.append(ch)
            }
        }
        return null
    }

    internal fun extractJsonIntOrNull(json: String, key: String): Int? {
        val marker = "\"$key\""
        val keyIdx = json.indexOf(marker)
        if (keyIdx < 0) return null
        val colonIdx = json.indexOf(':', keyIdx + marker.length)
        if (colonIdx < 0) return null
        var i = colonIdx + 1
        while (i < json.length && json[i].isWhitespace()) i++
        if (i >= json.length) return null
        if (json.startsWith("null", startIndex = i)) return null
        val start = i
        if (json[i] == '-') i++
        while (i < json.length && json[i].isDigit()) i++
        return json.substring(start, i).toIntOrNull()
    }

    internal fun extractJsonBoolean(json: String, key: String): Boolean? {
        val marker = "\"$key\""
        val keyIdx = json.indexOf(marker)
        if (keyIdx < 0) return null
        val colonIdx = json.indexOf(':', keyIdx + marker.length)
        if (colonIdx < 0) return null
        var i = colonIdx + 1
        while (i < json.length && json[i].isWhitespace()) i++
        return when {
            json.startsWith("true", startIndex = i) -> true
            json.startsWith("false", startIndex = i) -> false
            else -> null
        }
    }

    internal fun extractJsonIntArray(json: String, key: String): List<Int> {
        val marker = "\"$key\""
        val keyIdx = json.indexOf(marker)
        if (keyIdx < 0) return emptyList()
        val openIdx = json.indexOf('[', keyIdx + marker.length)
        if (openIdx < 0) return emptyList()
        val closeIdx = json.indexOf(']', openIdx + 1)
        if (closeIdx < 0) return emptyList()
        val slice = json.substring(openIdx + 1, closeIdx).trim()
        if (slice.isEmpty()) return emptyList()
        return slice.split(',').mapNotNull { it.trim().toIntOrNull() }
    }

    internal fun extractJsonIntMap(json: String, key: String): Map<String, Int> {
        val marker = "\"$key\""
        val keyIdx = json.indexOf(marker)
        if (keyIdx < 0) return emptyMap()
        val openIdx = json.indexOf('{', keyIdx + marker.length)
        if (openIdx < 0) return emptyMap()
        val closeIdx = json.indexOf('}', openIdx + 1)
        if (closeIdx < 0) return emptyMap()
        val body = json.substring(openIdx + 1, closeIdx)
        val result = LinkedHashMap<String, Int>()
        var i = 0
        while (i < body.length) {
            while (i < body.length && (body[i].isWhitespace() || body[i] == ',')) i++
            if (i >= body.length || body[i] != '"') break
            i++
            val keySb = StringBuilder()
            while (i < body.length) {
                val ch = body[i++]
                if (ch == '"') break
                if (ch == '\\' && i < body.length) {
                    keySb.append(body[i++])
                } else {
                    keySb.append(ch)
                }
            }
            while (i < body.length && body[i] != ':') i++
            if (i >= body.length) break
            i++
            while (i < body.length && body[i].isWhitespace()) i++
            val numStart = i
            if (i < body.length && body[i] == '-') i++
            while (i < body.length && body[i].isDigit()) i++
            val value = body.substring(numStart, i).toIntOrNull()
            if (value != null && keySb.isNotEmpty()) {
                result[keySb.toString()] = value
            }
        }
        return result
    }
}

/**
 * Pure-Kotlin JSON codec for per-`.glksave` [GueMapSaveSlotSnapshot] records.
 */
object GueMapSaveSlotsJson {

    fun normalizeSaveKey(saveFilePath: String): String {
        val trimmed = saveFilePath.trim()
        if (trimmed.isEmpty()) return ""
        return File(trimmed).name.ifBlank { trimmed }.lowercase(Locale.ROOT)
    }

    fun encode(slots: List<GueMapSaveSlotSnapshot>): String {
        val sb = StringBuilder(256)
        sb.append("[\n")
        slots.forEachIndexed { idx, slot ->
            sb.append("  {\n")
            sb.append("    \"saveKey\": \"").append(GueMapFollowStateJson.escapeJson(slot.saveKey)).append("\",\n")
            sb.append("    \"mapPath\": \"").append(GueMapFollowStateJson.escapeJson(slot.mapPath)).append("\",\n")
            sb.append("    \"currentRoomIndex\": ")
            if (slot.currentRoomIndex == null) sb.append("null") else sb.append(slot.currentRoomIndex)
            sb.append(",\n")
            sb.append("    \"visitedRooms\": [").append(slot.visitedRooms.sorted().joinToString(", ")).append("],\n")
            sb.append("    \"roomKey\": \"").append(GueMapFollowStateJson.escapeJson(slot.roomKey)).append("\"\n")
            sb.append("  }")
            if (idx < slots.lastIndex) sb.append(",")
            sb.append("\n")
        }
        sb.append("]")
        return sb.toString()
    }

    fun decode(raw: String): List<GueMapSaveSlotSnapshot> {
        if (raw.isBlank()) return emptyList()
        val result = ArrayList<GueMapSaveSlotSnapshot>()
        var i = 0
        while (i < raw.length) {
            val objStart = raw.indexOf('{', i)
            if (objStart < 0) break
            var depth = 0
            var inString = false
            var escaped = false
            var j = objStart
            var objEnd = -1
            while (j < raw.length) {
                val ch = raw[j]
                if (inString) {
                    if (escaped) {
                        escaped = false
                    } else if (ch == '\\') {
                        escaped = true
                    } else if (ch == '"') {
                        inString = false
                    }
                } else {
                    when (ch) {
                        '"' -> inString = true
                        '{' -> depth++
                        '}' -> {
                            depth--
                            if (depth == 0) {
                                objEnd = j
                                break
                            }
                        }
                    }
                }
                j++
            }
            if (objEnd < 0) break
            val slice = raw.substring(objStart, objEnd + 1)
            val saveKey = GueMapFollowStateJson.extractJsonString(slice, "saveKey").orEmpty()
            val mapPath = GueMapFollowStateJson.extractJsonString(slice, "mapPath").orEmpty()
            if (saveKey.isNotEmpty() && mapPath.isNotEmpty()) {
                result += GueMapSaveSlotSnapshot(
                    saveKey = saveKey,
                    mapPath = mapPath,
                    currentRoomIndex = GueMapFollowStateJson.extractJsonIntOrNull(slice, "currentRoomIndex"),
                    visitedRooms = GueMapFollowStateJson.extractJsonIntArray(slice, "visitedRooms").toSet(),
                    roomKey = GueMapFollowStateJson.extractJsonString(slice, "roomKey").orEmpty()
                )
            }
            i = objEnd + 1
        }
        return result
    }
}

object GueMapSessionStore {

    private const val MAPS_SUBDIR = "maps"
    private const val STATE_FILE = "map_state.json"
    private const val SAVES_FILE = "map_saves.json"
    private const val MAX_SAVE_SLOTS = 64
    private const val MAX_CACHED_MAP_DOCS = 32

    private data class CachedParsedMap(
        val lastModifiedMs: Long,
        val sizeBytes: Long,
        val document: GueMapDocument
    )

    private val parsedMapCache = object : LinkedHashMap<String, CachedParsedMap>(MAX_CACHED_MAP_DOCS, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedParsedMap>?): Boolean {
            return size > MAX_CACHED_MAP_DOCS
        }
    }

    private fun readMapCached(file: File): GueMapDocument? {
        val path = file.absolutePath
        val mtime = file.lastModified()
        val len = file.length()
        synchronized(parsedMapCache) {
            val cached = parsedMapCache[path]
            if (cached != null && cached.lastModifiedMs == mtime && cached.sizeBytes == len) {
                return cached.document
            }
        }
        val decoded = runCatching { file.inputStream().use { GueMapCodec.read(it) } }.getOrNull() ?: return null
        synchronized(parsedMapCache) {
            parsedMapCache[path] = CachedParsedMap(mtime, len, decoded)
        }
        return decoded
    }

    fun resolveMapsDir(context: Context, ifid: String, createIfMissing: Boolean = false): File? {
        val safeIfid = ifid.trim()
        if (safeIfid.isEmpty()) return null
        val existingDirs = FabulariumStorageManager.listExistingGameDataDirs(context, safeIfid)
        val gameDataDir = existingDirs.firstOrNull { File(it, MAPS_SUBDIR).isDirectory }
            ?: existingDirs.firstOrNull { File(it, "ifdb_extras.json").isFile || File(it, "cover.png").isFile }
            ?: existingDirs.firstOrNull()
            ?: if (createIfMissing) FabulariumStorageManager.resolveGameDataDir(context, safeIfid) else return null
        val dir = File(gameDataDir, MAPS_SUBDIR)
        if (createIfMissing && !dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun loadState(context: Context, ifid: String): GueMapFollowState {
        val existingDirs = FabulariumStorageManager.listExistingGameDataDirs(context, ifid.trim())
        val stateFile = existingDirs
            .asSequence()
            .map { File(File(it, MAPS_SUBDIR), STATE_FILE) }
            .firstOrNull { it.isFile }
            ?: return GueMapFollowState()
        return runCatching {
            GueMapFollowStateJson.decode(stateFile.readText(Charsets.UTF_8))
        }.getOrDefault(GueMapFollowState())
    }

    fun saveState(context: Context, ifid: String, state: GueMapFollowState) {
        val dir = resolveMapsDir(context, ifid, createIfMissing = true) ?: return
        val file = File(dir, STATE_FILE)
        runCatching {
            file.writeText(GueMapFollowStateJson.encode(state), Charsets.UTF_8)
        }
    }

    fun loadAllSaveSlots(context: Context, ifid: String): List<GueMapSaveSlotSnapshot> {
        val existingDirs = FabulariumStorageManager.listExistingGameDataDirs(context, ifid.trim())
        val slotsFile = existingDirs
            .asSequence()
            .map { File(File(it, MAPS_SUBDIR), SAVES_FILE) }
            .firstOrNull { it.isFile }
            ?: return emptyList()
        return runCatching {
            GueMapSaveSlotsJson.decode(slotsFile.readText(Charsets.UTF_8))
        }.getOrDefault(emptyList())
    }

    fun saveSlotSnapshot(
        context: Context,
        ifid: String,
        saveFilePath: String,
        snapshot: GueMapSaveSlotSnapshot
    ) {
        val key = GueMapSaveSlotsJson.normalizeSaveKey(saveFilePath)
        if (key.isEmpty() || snapshot.mapPath.isBlank()) return
        val dir = resolveMapsDir(context, ifid, createIfMissing = true) ?: return
        val file = File(dir, SAVES_FILE)
        runCatching {
            val existing = if (file.isFile) {
                GueMapSaveSlotsJson.decode(file.readText(Charsets.UTF_8))
            } else {
                loadAllSaveSlots(context, ifid)
            }
            val updated = buildList {
                add(snapshot.copy(saveKey = key))
                existing.filterTo(this) { it.saveKey != key }
            }.take(MAX_SAVE_SLOTS)
            file.writeText(GueMapSaveSlotsJson.encode(updated), Charsets.UTF_8)
        }
    }

    fun loadSlotSnapshot(context: Context, ifid: String, saveFilePath: String): GueMapSaveSlotSnapshot? {
        val key = GueMapSaveSlotsJson.normalizeSaveKey(saveFilePath)
        if (key.isEmpty()) return null
        return loadAllSaveSlots(context, ifid).firstOrNull { it.saveKey == key }
    }

    data class MatchedGmpMap(
        val mapDocInfo: LocalGameDoc,
        val file: File,
        val document: GueMapDocument,
        val matchedRoomIndex: Int,
        val isExactMatch: Boolean
    )

    fun discoverMapsForGame(
        context: Context,
        ifid: String,
        storyFilePath: String,
        gameTitle: String
    ): List<LocalGameDoc> {
        val gameDataDirs = ifid.trim().takeIf { it.isNotEmpty() }?.let {
            FabulariumStorageManager.listExistingGameDataDirs(context, it)
        }.orEmpty()
        val rawMaps = LocalGameDocsScanner.scanForGame(
            storyFilePath = storyFilePath,
            gameTitle = gameTitle,
            gameDataDirs = gameDataDirs
        ).filter { File(it.filePath).extension.equals("gmp", ignoreCase = true) }

        val storyStem = File(storyFilePath).nameWithoutExtension.lowercase(Locale.ROOT)
        val storyDigits = Regex("\\d+").find(storyStem)?.value
        return rawMaps.sortedWith(
            compareBy<LocalGameDoc> { scoreMapRelevance(it.displayName.lowercase(Locale.ROOT), storyStem, storyDigits) }
                .thenBy { startingAreaPriority(it.displayName.lowercase(Locale.ROOT)) }
                .thenBy { it.relativePath.lowercase(Locale.ROOT) }
        )
    }

    fun findBestMapMatchForStatus(
        maps: List<LocalGameDoc>,
        statusLines: List<String>,
        excludePath: String? = null,
        telemetry: GlkMapperTelemetry = GlkMapperTelemetry()
    ): MatchedGmpMap? {
        val signals = GueMapAutoFollowEngine.buildStatusSignals(statusLines, telemetry)
        if (maps.isEmpty() || signals.isEmpty()) return null
        var bestFallback: MatchedGmpMap? = null
        for (item in maps) {
            if (excludePath != null && item.filePath == excludePath) continue
            val file = File(item.filePath)
            if (!file.isFile) continue
            val doc = readMapCached(file) ?: continue
            val match = GueMapAutoFollowEngine.matchRoomFromStatus(doc, signals) ?: continue
            val candidate = MatchedGmpMap(
                mapDocInfo = item,
                file = file,
                document = doc,
                matchedRoomIndex = match.roomIndex,
                isExactMatch = match.isExact
            )
            if (match.isExact && !match.isConnectorStub) return candidate
            if (bestFallback == null || (match.isExact && !bestFallback.isExactMatch)) {
                bestFallback = candidate
            }
        }
        return bestFallback
    }

    private fun scoreMapRelevance(mapName: String, storyStem: String, storyDigits: String?): Int {
        if (storyStem.isNotBlank() && mapName.contains(storyStem)) return 0
        if (storyDigits != null) {
            val mapDigitMatch = Regex("\\d+").find(mapName)?.value
            if (mapDigitMatch != null) {
                return if (mapDigitMatch == storyDigits) 0 else 2
            }
        }
        return 1
    }

    private fun startingAreaPriority(mapName: String): Int = when {
        "house" in mapName || "above" in mapName || "overworld" in mapName ||
            "main" in mapName || "start" in mapName -> 0
        "maze" in mapName || "puzzle" in mapName || "end" in mapName -> 2
        else -> 1
    }

    fun importGmpFromUri(
        context: Context,
        ifid: String,
        uri: Uri,
        fallbackName: String = "map.gmp"
    ): File {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IOException("Unable to open selected .gmp file")
        // Validate format eagerly before saving to disk.
        GueMapCodec.decode(bytes)

        val targetDir = resolveMapsDir(context, ifid, createIfMissing = true)
            ?: throw IOException("Missing IFID for game map directory")
        val rawName = resolveDisplayName(context, uri) ?: fallbackName
        val baseSanitized = FabulariumStorageManager.sanitizeFileName(rawName, "map.gmp")
        val finalName = if (baseSanitized.lowercase(Locale.ROOT).endsWith(".gmp")) {
            baseSanitized
        } else {
            "$baseSanitized.gmp"
        }
        val destFile = FabulariumStorageManager.ensureChildInsideDir(targetDir, finalName)
        destFile.writeBytes(bytes)
        return destFile
    }

    /**
     * Creates a new standard `.gmp` map file inside `GameData/<ifid>/maps/` and writes [initialDoc].
     */
    fun createNewMapFile(
        context: Context,
        ifid: String,
        title: String,
        initialDoc: GueMapDocument = GueMapDocument(name = title)
    ): Pair<File, GueMapDocument> {
        val targetDir = resolveMapsDir(context, ifid, createIfMissing = true)
            ?: throw IOException("Missing IFID for game map directory")
        val cleanTitle = title.trim().ifBlank { "Custom Map" }
        return writeUniqueMapFileInDir(
            targetDir = targetDir,
            requestedName = cleanTitle,
            mapTitle = cleanTitle,
            initialDoc = initialDoc,
            defaultStem = "custom_map"
        )
    }

    /**
     * Saves a copy of [doc] under a new unique `.gmp` filename inside `GameData/<ifid>/maps/`
     * so edits to downloaded or external maps never overwrite the original file.
     */
    fun saveMapAsNewFile(
        context: Context,
        ifid: String,
        mapTitle: String,
        fileName: String,
        doc: GueMapDocument
    ): Pair<File, GueMapDocument> {
        val targetDir = resolveMapsDir(context, ifid, createIfMissing = true)
            ?: throw IOException("Missing IFID for game map directory")
        val cleanTitle = mapTitle.trim().ifBlank { doc.name.trim().ifBlank { "Custom Map" } }
        val requestedFile = fileName.trim().ifBlank { cleanTitle }
        return writeUniqueMapFileInDir(
            targetDir = targetDir,
            requestedName = requestedFile,
            mapTitle = cleanTitle,
            initialDoc = doc,
            defaultStem = "custom_map"
        )
    }

    internal fun writeUniqueMapFileInDir(
        targetDir: File,
        requestedName: String,
        mapTitle: String,
        initialDoc: GueMapDocument,
        defaultStem: String = "custom_map"
    ): Pair<File, GueMapDocument> {
        if (!targetDir.exists() && !targetDir.mkdirs()) {
            throw IOException("Could not create maps directory: ${targetDir.absolutePath}")
        }
        val baseStem = FabulariumStorageManager.sanitizeFileName(requestedName, defaultStem)
            .removeSuffix(".gmp")
            .removeSuffix(".GMP")
            .ifBlank { defaultStem }
        var candidate = FabulariumStorageManager.ensureChildInsideDir(targetDir, "$baseStem.gmp")
        var counter = 2
        while (candidate.exists()) {
            candidate = FabulariumStorageManager.ensureChildInsideDir(targetDir, "${baseStem}_$counter.gmp")
            counter++
        }
        val normalizedDoc = GueMapEditor.normalizePositiveCoords(initialDoc.copy(name = mapTitle))
        saveMapDocument(candidate, normalizedDoc)
        return candidate to normalizedDoc
    }

    /**
     * Returns a suggested `Save As` filename (without overwriting the original file).
     */
    fun suggestSaveAsFileName(file: File?, doc: GueMapDocument, fallbackTitle: String): String {
        val base = (file?.nameWithoutExtension ?: doc.name.ifBlank { fallbackTitle })
            .trim()
            .ifBlank { "custom_map" }
        val sanitized = FabulariumStorageManager.sanitizeFileName(base, "custom_map")
            .removeSuffix(".gmp")
            .removeSuffix(".GMP")
            .ifBlank { "custom_map" }
        val stem = if (sanitized.endsWith("_custom", ignoreCase = true)) {
            sanitized
        } else {
            "${sanitized}_custom"
        }
        return "$stem.gmp"
    }

    /**
     * Returns true when [file] lives inside the game's writable `maps/` directory rather than
     * a downloaded `docs/` cache or companion folder, so edits can auto-save directly to it.
     */
    fun isUserCustomMapFile(context: Context, ifid: String, file: File?): Boolean {
        if (file == null) return false
        val safeIfid = ifid.trim()
        if (safeIfid.isEmpty()) return false
        val mapsDirs = buildList {
            resolveMapsDir(context, safeIfid, createIfMissing = false)?.let(::add)
            FabulariumStorageManager.listExistingGameDataDirs(context, safeIfid).forEach { dir ->
                add(File(dir, MAPS_SUBDIR))
            }
        }
        return isMapFileInsideMapsDirs(file, mapsDirs)
    }

    internal fun isMapFileInsideMapsDirs(file: File?, mapsDirs: List<File>): Boolean {
        if (!isMapFileEditable(file) || mapsDirs.isEmpty()) return false
        val targetCanon = runCatching { file!!.canonicalFile }.getOrElse { file!! }
        return mapsDirs.any { mapsDir ->
            val dirCanon = runCatching { mapsDir.canonicalFile }.getOrElse { mapsDir }
            val prefix = dirCanon.path.trimEnd(File.separatorChar) + File.separatorChar
            targetCanon.path.startsWith(prefix)
        }
    }

    /**
     * Returns true when [file] (or its parent directory for a new map) is writable on disk.
     */
    fun isMapFileEditable(file: File?): Boolean {
        if (file == null) return false
        val parent = file.parentFile
        return if (file.exists()) {
            file.isFile && file.canWrite() && (parent == null || parent.canWrite())
        } else {
            parent != null && parent.isDirectory && parent.canWrite()
        }
    }

    /**
     * Atomically writes [doc] to [file] as a standard GUEmap v2–v4 binary stream.
     */
    fun saveMapDocument(file: File, doc: GueMapDocument): GueMapDocument {
        val normalized = GueMapEditor.normalizePositiveCoords(doc)
        val bytes = GueMapCodec.encode(normalized)
        file.parentFile?.let { parent ->
            if (!parent.exists()) parent.mkdirs()
        }
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeBytes(bytes)
        if (file.exists() && !file.delete()) {
            file.writeBytes(bytes)
            tmp.delete()
        } else if (!tmp.renameTo(file)) {
            file.writeBytes(bytes)
            tmp.delete()
        }
        synchronized(parsedMapCache) {
            parsedMapCache[file.absolutePath] = CachedParsedMap(file.lastModified(), file.length(), normalized)
        }
        return normalized
    }

    /**
     * Exports [doc] as a standard desktop-compatible `.gmp` file to a user-selected SAF URI.
     */
    fun exportGmpToUri(context: Context, doc: GueMapDocument, destinationUri: Uri) {
        val bytes = GueMapCodec.encode(GueMapEditor.normalizePositiveCoords(doc))
        context.contentResolver.openOutputStream(destinationUri, "wt")?.use { out ->
            out.write(bytes)
            out.flush()
        } ?: context.contentResolver.openOutputStream(destinationUri)?.use { out ->
            out.write(bytes)
            out.flush()
        } ?: throw IOException("Unable to open destination URI for .gmp export")
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String? {
        runCatching {
            context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return c.getString(idx)
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }
}

/**
 * Turn-by-turn movement & room-title matcher for following an interactive fiction session
 * against an open [GueMapDocument].
 */
object GueMapAutoFollowEngine {

    sealed interface FollowDecision {
        data object Ignored : FollowDecision
        data object Blocked : FollowDecision
        data class Moved(val newRoomIndex: Int, val direction: GueRoomCorner) : FollowDecision
    }

    private val BLOCKED_HINTS = listOf(
        "you can't go that way",
        "you cannot go that way",
        "can't go that way",
        "cannot go that way",
        "there is no exit",
        "you can't go there",
        "you cannot go there",
        "is locked",
        "is closed",
        "won't budge",
        "pitch dark",
        "too dark to see",
        "way is shut",
        "window is shut",
        "is shut",
        "way is blocked",
        "you can't walk into"
    )

    private val VEHICLE_COMMA_REGEX = Regex(
        ",\\s+(?:in|on|inside|aboard|atop|sitting|standing|lying|riding|kneeling|crouching)\\b.*$",
        RegexOption.IGNORE_CASE
    )
    private val VEHICLE_PAREN_REGEX = Regex(
        "\\s+\\((?:in|on|inside|aboard|atop|sitting|standing|lying|riding|kneeling|crouching)\\b[^)]*\\)\\s*$",
        RegexOption.IGNORE_CASE
    )

    internal fun stripVehiclePostureSuffix(raw: String): String {
        var current = raw.trim()
        repeat(2) {
            val next = current
                .replace(VEHICLE_PAREN_REGEX, "")
                .replace(VEHICLE_COMMA_REGEX, "")
                .trim()
            if (next == current) return current
            current = next
        }
        return current
    }

    internal fun buildStatusSignals(
        statusLines: List<String>,
        telemetry: GlkMapperTelemetry = GlkMapperTelemetry()
    ): List<String> {
        if (!telemetry.hasRoomName) return statusLines
        val roomName = telemetry.roomName.trim()
        if (roomName.isEmpty()) return statusLines
        if (statusLines.any { it.trim().equals(roomName, ignoreCase = true) }) return statusLines
        return statusLines + roomName
    }

    fun isBlockedOutput(transcriptDelta: String): Boolean {
        val lower = transcriptDelta.lowercase(Locale.ROOT)
        if (lower.isBlank()) return false
        return BLOCKED_HINTS.any { it in lower }
    }

    fun evaluateTurn(
        doc: GueMapDocument,
        currentRoomIndex: Int,
        command: String,
        transcriptDelta: String,
        statusLines: List<String> = emptyList(),
        deltaRuns: List<GlkStyledRun> = emptyList(),
        telemetry: GlkMapperTelemetry = GlkMapperTelemetry(),
        roomKeyToIndex: Map<String, Int> = emptyMap(),
        previousRoomKey: String = ""
    ): FollowDecision {
        if (currentRoomIndex !in doc.rooms.indices) return FollowDecision.Ignored
        val dir = GueRoomCorner.fromCommand(command)
        val exits = GueMapPathfinder.outgoingExits(doc, currentRoomIndex)

        val combinedStatus = buildStatusSignals(statusLines, telemetry)
        val statusMatch = matchRoomFromTurnSignals(doc, combinedStatus, deltaRuns)
        val statusMovedElsewhere = statusMatch != null &&
            statusMatch.isExact &&
            !statusMatch.isConnectorStub &&
            statusMatch.roomIndex != currentRoomIndex

        // Only treat unchanged VM roomKey as an authoritative block when the visible status bar /
        // heading did NOT clearly transition to a different room (guards against Z4/v5+ stories
        // whose Global 0 does not track room IDs).
        val vmConfirmedSameRoom = telemetry.hasRoomId &&
            previousRoomKey.isNotEmpty() &&
            telemetry.roomKey == previousRoomKey &&
            !statusMovedElsewhere
        if (vmConfirmedSameRoom) {
            if (dir != null) {
                val selfLoop = exits.firstOrNull { it.direction == dir && it.toRoom == currentRoomIndex }
                if (selfLoop != null) {
                    return FollowDecision.Moved(currentRoomIndex, dir)
                }
                return FollowDecision.Blocked
            }
            return FollowDecision.Ignored
        }

        val vmConfirmedMove = telemetry.hasRoomId &&
            previousRoomKey.isNotEmpty() &&
            telemetry.roomKey != previousRoomKey

        if (telemetry.hasRoomId && (previousRoomKey.isEmpty() || telemetry.roomKey != previousRoomKey)) {
            val boundTargetIdx = roomKeyToIndex[telemetry.roomKey]?.takeIf { it in doc.rooms.indices }
            if (boundTargetIdx != null &&
                boundTargetIdx != currentRoomIndex &&
                (!statusMovedElsewhere || statusMatch.roomIndex == boundTargetIdx)
            ) {
                val exactDir = dir?.let { d -> exits.firstOrNull { it.direction == d && it.toRoom == boundTargetIdx } }
                if (exactDir != null) return FollowDecision.Moved(boundTargetIdx, exactDir.direction)
                val adjMatches = exits.filter { it.toRoom == boundTargetIdx }
                if (adjMatches.size == 1) return FollowDecision.Moved(boundTargetIdx, adjMatches.first().direction)
                return FollowDecision.Moved(boundTargetIdx, dir ?: GueRoomCorner.CORNER)
            }
        }

        val blocked = if (vmConfirmedMove || statusMovedElsewhere) false else isBlockedOutput(transcriptDelta)
        if (dir != null && blocked) return FollowDecision.Blocked

        if (dir != null) {
            val dirMatches = exits.filter { it.direction == dir }
            if (dirMatches.size == 1) {
                val targetRoom = dirMatches.first().toRoom
                val curTitle = normalizeTitle(doc.rooms[currentRoomIndex].singleLineTitle)
                val targetTitle = normalizeTitle(doc.rooms[targetRoom].singleLineTitle)

                // If the game has a status line showing we remained in the exact same distinctly
                // named room, treat an unlisted refusal message as a blocked move rather than advancing.
                if (!vmConfirmedMove &&
                    statusMatch != null &&
                    statusMatch.isExact &&
                    statusMatch.roomIndex == currentRoomIndex &&
                    targetRoom != currentRoomIndex &&
                    curTitle.isNotEmpty() &&
                    curTitle != targetTitle
                ) {
                    return FollowDecision.Blocked
                }

                // If status points cleanly to another directly connected neighbor (e.g. W vs IN alias),
                // prefer the neighbor that matches where the player actually arrived.
                if (statusMatch != null &&
                    statusMatch.isExact &&
                    statusMatch.roomIndex != currentRoomIndex &&
                    statusMatch.roomIndex != targetRoom
                ) {
                    val adjStatusMatches = exits.filter { it.toRoom == statusMatch.roomIndex }
                    if (adjStatusMatches.size == 1) {
                        val adj = adjStatusMatches.first()
                        return FollowDecision.Moved(adj.toRoom, adj.direction)
                    }
                }
                return FollowDecision.Moved(targetRoom, dir)
            }
            if (dirMatches.size > 1 && statusMatch != null) {
                val matchedExit = dirMatches.filter { it.toRoom == statusMatch.roomIndex }
                if (matchedExit.size == 1) {
                    return FollowDecision.Moved(matchedExit.first().toRoom, dir)
                }
            }
        }

        if (blocked) return FollowDecision.Ignored

        // Adjacent neighbor match via status line, styled subheader, or leading transcript heading
        // (handles e.g. Zork 1 "enter window" / "in" when the .gmp edge is labeled West or vice versa).
        val adjBySignal = findUniqueAdjacentMatch(
            doc = doc,
            currentRoomIndex = currentRoomIndex,
            exits = exits,
            statusMatch = statusMatch,
            transcriptDelta = transcriptDelta
        )
        if (adjBySignal != null) {
            return FollowDecision.Moved(adjBySignal.toRoom, adjBySignal.direction)
        }

        // Unambiguous non-adjacent status bar room change (teleports, trapdoors, boats, missing edge)
        if (combinedStatus.isNotEmpty() &&
            statusMatch != null &&
            statusMatch.isExact &&
            !statusMatch.isConnectorStub &&
            statusMatch.roomIndex != currentRoomIndex
        ) {
            val matchedRoom = doc.rooms[statusMatch.roomIndex]
            val matchedNorm = normalizeTitle(matchedRoom.singleLineTitle)
            val matchedFirstNorm = normalizeTitle(matchedRoom.titleLines.firstOrNull().orEmpty())
            val duplicateCount = doc.rooms.count { r ->
                !r.isCorner &&
                    !isConnectorStubTitle(normalizeTitle(r.singleLineTitle)) &&
                    (normalizeTitle(r.singleLineTitle) == matchedNorm ||
                        (matchedFirstNorm.isNotEmpty() && normalizeTitle(r.titleLines.firstOrNull().orEmpty()) == matchedFirstNorm))
            }
            if (duplicateCount == 1) {
                return FollowDecision.Moved(statusMatch.roomIndex, dir ?: GueRoomCorner.CORNER)
            }
        }

        return FollowDecision.Ignored
    }

    private fun matchRoomFromTurnSignals(
        doc: GueMapDocument,
        statusLines: List<String>,
        deltaRuns: List<GlkStyledRun>
    ): StatusRoomMatch? {
        matchRoomFromStatus(doc, statusLines)?.let { return it }
        if (deltaRuns.isEmpty()) return null
        val heading = GueMapEditor.extractRoomTitle(emptyList(), deltaRuns) ?: return null
        return matchRoomFromStatus(doc, listOf(heading))
    }

    private fun findUniqueAdjacentMatch(
        doc: GueMapDocument,
        currentRoomIndex: Int,
        exits: List<GueMapPathfinder.ExitLink>,
        statusMatch: StatusRoomMatch?,
        transcriptDelta: String
    ): GueMapPathfinder.ExitLink? {
        if (statusMatch != null && statusMatch.roomIndex != currentRoomIndex) {
            val matched = exits.filter { it.toRoom == statusMatch.roomIndex }
            if (matched.size == 1) return matched.first()
        }

        // Fallback to leading standalone lines in transcript output (skipping echoed >command line)
        val leadingLines = transcriptDelta.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith(">") }
            .take(3)
            .flatMap { line ->
                val stripped = stripVehiclePostureSuffix(line)
                if (stripped != line && stripped.isNotEmpty()) sequenceOf(line, stripped) else sequenceOf(line)
            }
            .map(::normalizeTitle)
            .filter { it.length >= 3 }
            .toSet()
        if (leadingLines.isEmpty()) return null

        val distinctByRoom = exits
            .filter { it.toRoom != currentRoomIndex }
            .distinctBy { it.toRoom }
            .filter { exit ->
                val room = doc.rooms[exit.toRoom]
                val titleNorm = normalizeTitle(room.singleLineTitle)
                val firstLineNorm = normalizeTitle(room.titleLines.firstOrNull().orEmpty())
                (titleNorm.length >= 3 && titleNorm in leadingLines) ||
                    (firstLineNorm.length >= 3 && firstLineNorm in leadingLines)
            }
        return if (distinctByRoom.size == 1) distinctByRoom.first() else null
    }

    data class StatusRoomMatch(
        val roomIndex: Int,
        val isExact: Boolean,
        val isConnectorStub: Boolean = false
    )

    /**
     * Suggests a matching room index in [doc] from status bar lines (typically Infocom/Inform row 0)
     * or recent subheader text so players can anchor "You Are Here" with one tap.
     */
    fun suggestRoomFromStatus(doc: GueMapDocument, statusLines: List<String>): Int? =
        matchRoomFromStatus(doc, statusLines)?.roomIndex

    fun matchRoomFromStatus(doc: GueMapDocument, statusLines: List<String>): StatusRoomMatch? {
        if (doc.rooms.isEmpty() || statusLines.isEmpty()) return null
        val candidates = buildList {
            for (line in statusLines) {
                val trimmed = line.trim()
                if (trimmed.isEmpty()) continue
                add(trimmed)
                // Infocom/Inform status bars place Score/Moves/Time on the right side
                val leftChunk = trimmed.split(Regex("\\s{2,}|\\s+(?=(?:Score|Moves|Time|Turns)\\s*:)", RegexOption.IGNORE_CASE))
                    .firstOrNull()?.trim()
                if (!leftChunk.isNullOrEmpty() && leftChunk != trimmed) {
                    add(leftChunk)
                }
                val baseForStrip = leftChunk?.takeIf { it.isNotEmpty() } ?: trimmed
                val stripped = stripVehiclePostureSuffix(baseForStrip)
                if (stripped.isNotEmpty() && stripped != baseForStrip) {
                    add(stripped)
                }
            }
        }
        val normalizedCandidates = candidates.map(::normalizeTitle).filter { it.length >= 3 }.distinct()
        if (normalizedCandidates.isEmpty()) return null

        // Pass 1a: Exact normalized full title match on primary (non-connector) rooms
        for (cand in normalizedCandidates) {
            val primaryIdx = doc.rooms.indexOfFirst { room ->
                val title = normalizeTitle(room.singleLineTitle)
                !room.isCorner && !isConnectorStubTitle(title) && title == cand
            }
            if (primaryIdx >= 0) return StatusRoomMatch(primaryIdx, isExact = true, isConnectorStub = false)
        }
        // Pass 1b: Exact match against line 1 of multi-line GUEmap boxes (e.g. "West of House\n(Mailbox)")
        for (cand in normalizedCandidates) {
            val line1Idx = doc.rooms.indexOfFirst { room ->
                val full = normalizeTitle(room.singleLineTitle)
                val line1 = normalizeTitle(room.titleLines.firstOrNull().orEmpty())
                !room.isCorner && !isConnectorStubTitle(full) && line1.isNotEmpty() && line1 == cand
            }
            if (line1Idx >= 0) return StatusRoomMatch(line1Idx, isExact = true, isConnectorStub = false)
        }
        // Pass 1c: Exact match on connector rooms
        for (cand in normalizedCandidates) {
            val anyIdx = doc.rooms.indexOfFirst { room ->
                if (room.isCorner) return@indexOfFirst false
                val full = normalizeTitle(room.singleLineTitle)
                val line1 = normalizeTitle(room.titleLines.firstOrNull().orEmpty())
                full == cand || (line1.isNotEmpty() && line1 == cand)
            }
            if (anyIdx >= 0) return StatusRoomMatch(anyIdx, isExact = true, isConnectorStub = true)
        }

        // Pass 2: Safe prefix/contains match when candidate is reasonably specific (handles short names >= 4 too if unique)
        for (cand in normalizedCandidates) {
            if (cand.length < 4) continue
            val partialMatches = doc.rooms.withIndex().filter { (_, room) ->
                val title = normalizeTitle(room.singleLineTitle)
                val line1 = normalizeTitle(room.titleLines.firstOrNull().orEmpty())
                !room.isCorner && !isConnectorStubTitle(title) && title.length >= 4 &&
                    ((cand.length >= 6 && (title.contains(cand) || cand.contains(title))) ||
                        title.startsWith(cand) || line1.startsWith(cand))
            }
            if (partialMatches.size == 1) {
                return StatusRoomMatch(partialMatches.first().index, isExact = false, isConnectorStub = false)
            }
        }
        return null
    }

    private fun isConnectorStubTitle(normalizedTitle: String): Boolean =
        normalizedTitle.startsWith("to ") || normalizedTitle.startsWith("from ")

    private fun normalizeTitle(raw: String): String =
        raw.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
}
