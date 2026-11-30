package com.luxlunae.fabularium.play

import android.content.Context
import android.net.Uri
import com.luxlunae.fabularium.FabLogger
import com.luxlunae.fabularium.storage.FabulariumStorageManager
import com.luxlunae.fabularium.storage.StagedSaveFile
import com.luxlunae.glk.GLKConstants
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.Charset
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

enum class LibrarySortField(val displayLabel: String) {
    TITLE("Title"),
    AUTHOR("Author"),
    FORMAT("Format"),
    RATING("Rating")
}

data class GameLibraryItem(
    val ifid: String,
    val title: String,
    val author: String,
    val format: String,
    val filePath: String,
    val description: String,
    val headline: String,
    val firstPublished: String,
    val genre: String,
    val forgiveness: String,
    val language: String,
    val series: String,
    val seriesNumber: Int,
    val starRating: Float,
    val ratingCount: Int,
    val coverPath: String?,
    val coverLastModified: Long = 0L,
    val stagedSaves: List<StagedSaveFile> = emptyList(),
    val extras: GameIfdbExtras = GameIfdbExtras(),
    val localDocs: List<LocalGameDoc> = emptyList()
)

data class GameLibraryUiState(
    val items: List<GameLibraryItem> = emptyList(),
    val isLoading: Boolean = false,
    val isImporting: Boolean = false,
    val isFetchingCovers: Boolean = false,
    val fetchCompletedCount: Int = 0,
    val fetchTotalCount: Int = 0,
    val downloadingResourceUrl: String? = null,
    val searchQuery: String = "",
    val sortField: LibrarySortField = LibrarySortField.TITLE,
    val sortAscending: Boolean = true,
    val selectedIfid: String? = null,
    val statusMessage: String? = null
) {
    val visibleItems: List<GameLibraryItem>
        get() {
            val q = searchQuery.trim().lowercase()
            val filtered = if (q.isEmpty()) {
                items
            } else {
                items.filter { item ->
                    item.title.lowercase().contains(q) ||
                        item.author.lowercase().contains(q) ||
                        item.format.lowercase().contains(q) ||
                        item.ifid.lowercase().contains(q) ||
                        item.genre.lowercase().contains(q)
                }
            }
            val comparator = when (sortField) {
                LibrarySortField.TITLE -> compareBy<GameLibraryItem> { it.title.lowercase() }
                LibrarySortField.AUTHOR -> compareBy<GameLibraryItem> { it.author.lowercase() }
                    .thenBy { it.title.lowercase() }
                LibrarySortField.FORMAT -> compareBy<GameLibraryItem> { it.format.lowercase() }
                    .thenBy { it.title.lowercase() }
                LibrarySortField.RATING -> compareBy<GameLibraryItem> { it.starRating }
                    .thenBy { it.title.lowercase() }
            }
            val sorted = filtered.sortedWith(comparator)
            return if (sortAscending) sorted else sorted.reversed()
        }

    val selectedGame: GameLibraryItem?
        get() = visibleItems.firstOrNull { it.ifid == selectedIfid } ?: items.firstOrNull { it.ifid == selectedIfid }
}

/**
 * Clean Kotlin repository over [IFictionDbHelper], [FabulariumStorageManager], and IFDB XML fetching,
 * emitting immutable [GameLibraryUiState] snapshots for adaptive Material 3 phone & tablet UIs.
 */
class GameLibraryRepository(context: Context) {

    private val appContext = context.applicationContext
    private val dbHelper = IFictionDbHelper(appContext)
    private val coverFetchMutex = Mutex()
    @Volatile
    private var activeFetchJob: Job? = null
    private val _state = MutableStateFlow(GameLibraryUiState(isLoading = true))
    val state: StateFlow<GameLibraryUiState> = _state.asStateFlow()

    suspend fun loadFromDb(serverUrl: String? = null) {
        _state.update { it.copy(isLoading = true) }
        var loaded = readLibraryItemsFromDisk()
        _state.update { prev ->
            val selectedStillExists = prev.selectedIfid != null && loaded.any { it.ifid == prev.selectedIfid }
            prev.copy(
                items = loaded,
                isLoading = false,
                selectedIfid = if (selectedStillExists) prev.selectedIfid else loaded.firstOrNull()?.ifid
            )
        }

        if (extractMissingEmbeddedCovers(loaded) > 0) {
            loaded = readLibraryItemsFromDisk()
            _state.update { it.copy(items = loaded) }
        }

        if (!serverUrl.isNullOrBlank()) {
            fetchMissingMetadataAndCovers(serverUrl = serverUrl, forceAllMissing = false)
        }
    }

    suspend fun rescanGamesDirectory(serverUrl: String? = null) {
        _state.update { it.copy(isLoading = true) }
        withContext(Dispatchers.IO) {
            try {
                val gameDir = FabulariumStorageManager.resolveDir(appContext, GLKConstants.SUBDIR.GAME)
                dbHelper.refresh(appContext, gameDir)
            } catch (e: Exception) {
                FabLogger.error("GameLibraryRepository: rescan failed: ${e.message}")
            }
        }
        val loaded = readLibraryItemsFromDisk()
        _state.update { prev ->
            prev.copy(
                items = loaded,
                isLoading = false,
                statusMessage = "Library scanned (${loaded.size} story files)"
            )
        }
        if (!serverUrl.isNullOrBlank()) {
            fetchMissingMetadataAndCovers(serverUrl = serverUrl, forceAllMissing = false)
        }
    }

    suspend fun importStories(uris: List<Uri>, serverUrl: String? = null) {
        if (uris.isEmpty()) return
        _state.update { it.copy(isImporting = true) }
        val batch = FabulariumStorageManager.importStoriesFromUris(appContext, uris)
        var addedCount = 0
        withContext(Dispatchers.IO) {
            val buf = java.nio.ByteBuffer.allocateDirect(2_000_000)
            for (file in batch.importedFiles) {
                if (file.isFile) {
                    buf.clear()
                    IFictionDbHelper.addGameMetaData(appContext, file, dbHelper, buf, null)
                    addedCount++
                }
            }
        }
        val loaded = readLibraryItemsFromDisk()
        val msg = if (batch.failureCount == 0) {
            "Imported $addedCount story file(s)"
        } else {
            "Imported $addedCount file(s); ${batch.failureCount} failed"
        }
        _state.update { prev ->
            prev.copy(
                items = loaded,
                isImporting = false,
                statusMessage = msg,
                selectedIfid = loaded.firstOrNull { item ->
                    batch.importedFiles.any { f -> f.absolutePath == item.filePath }
                }?.ifid ?: prev.selectedIfid
            )
        }
        if (!serverUrl.isNullOrBlank()) {
            fetchMissingMetadataAndCovers(serverUrl = serverUrl, forceAllMissing = false)
        }
    }

    suspend fun importFolder(treeUri: Uri, serverUrl: String? = null) {
        _state.update { it.copy(isImporting = true) }
        val batch = FabulariumStorageManager.importStoryTree(appContext, treeUri)
        withContext(Dispatchers.IO) {
            val buf = java.nio.ByteBuffer.allocateDirect(2_000_000)
            for (file in batch.importedFiles) {
                if (file.isFile) {
                    buf.clear()
                    IFictionDbHelper.addGameMetaData(appContext, file, dbHelper, buf, null)
                }
            }
        }
        val loaded = readLibraryItemsFromDisk()
        _state.update { prev ->
            prev.copy(
                items = loaded,
                isImporting = false,
                statusMessage = "Imported folder (${batch.importedFiles.size} file(s))"
            )
        }
        if (!serverUrl.isNullOrBlank()) {
            fetchMissingMetadataAndCovers(serverUrl = serverUrl, forceAllMissing = false)
        }
    }

    suspend fun addManualStory(
        file: File,
        title: String,
        author: String,
        format: String
    ) {
        withContext(Dispatchers.IO) {
            val record = IFictionRecord().apply {
                file_path = file.absolutePath
                ifids = arrayOf(
                    "FAB-${file.nameWithoutExtension.replace(Regex("[^A-Za-z0-9_-]"), "")}-${System.currentTimeMillis()}"
                )
                this.title = title.ifBlank { file.nameWithoutExtension }
                this.author = author
                this.format = format
            }
            synchronized(dbHelper) {
                val db = dbHelper.writableDatabase
                IFictionDbHelper.putRecord(record, db)
            }
            FabulariumStorageManager.resolveGameDataDir(appContext, record.ifids[0])
        }
        loadFromDb()
    }

    suspend fun removeGame(ifid: String, alsoDeleteStagedFile: Boolean = false) {
        val targetPath = _state.value.items.firstOrNull { it.ifid == ifid }?.filePath
        withContext(Dispatchers.IO) {
            dbHelper.deleteGameMetaData(ifid)
            if (alsoDeleteStagedFile && targetPath != null) {
                File(targetPath).takeIf { it.exists() }?.delete()
            }
        }
        loadFromDb()
    }

    suspend fun downloadMetadataFromIfdb(ifid: String, serverUrl: String) {
        _state.update { it.copy(isLoading = true) }
        val outcome = withContext(Dispatchers.IO) {
            fetchAndStoreIfdbMetadata(ifid, serverUrl).also {
                if (it.xmlFetched) markIfdbChecked(ifid)
            }
        }
        val loaded = readLibraryItemsFromDisk()
        val resHint = if (outcome.resourceCount > 0) " (${outcome.resourceCount} links)" else ""
        val msg = when {
            outcome.errorMessage != null -> "Metadata lookup failed: ${outcome.errorMessage}"
            outcome.updated && !outcome.title.isNullOrBlank() -> "Updated IFDB metadata for ${outcome.title}$resHint"
            outcome.updated -> "Updated IFDB metadata for $ifid$resHint"
            outcome.xmlFetched -> "Refreshed IFDB entry for $ifid$resHint"
            else -> "Could not reach IFDB for $ifid"
        }
        _state.update { it.copy(items = loaded, isLoading = false, statusMessage = msg) }
    }

    fun cancelMetadataFetch() {
        activeFetchJob?.cancel()
        _state.update {
            it.copy(
                isFetchingCovers = false,
                fetchCompletedCount = 0,
                fetchTotalCount = 0,
                statusMessage = "IFDB metadata fetch canceled"
            )
        }
    }

    suspend fun fetchMissingMetadataAndCovers(serverUrl: String, forceAllMissing: Boolean = false) {
        if (serverUrl.isBlank()) return
        if (!coverFetchMutex.tryLock()) return
        try {
            val candidates = _state.value.items.filter { item ->
                !item.ifid.startsWith("FAB-") &&
                    (forceAllMissing && (item.coverPath == null || item.extras.isEmpty) ||
                        (!forceAllMissing && !hasIfdbExtrasCheckedMarker(item.ifid)))
            }
            if (candidates.isEmpty()) {
                if (forceAllMissing) {
                    _state.update { it.copy(statusMessage = "All stories already have IFDB metadata and covers") }
                }
                return
            }

            _state.update {
                it.copy(
                    isFetchingCovers = true,
                    fetchCompletedCount = 0,
                    fetchTotalCount = candidates.size
                )
            }
            val updatedCovers = AtomicInteger(0)
            val completedCount = AtomicInteger(0)
            val semaphore = Semaphore(3)

            coroutineScope {
                activeFetchJob = coroutineContext[Job]
                candidates.map { item ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            val outcome = fetchAndStoreIfdbMetadata(item.ifid, serverUrl)
                            if (outcome.xmlFetched) {
                                markIfdbChecked(item.ifid)
                            }
                            val doneNow = completedCount.incrementAndGet()
                            if (outcome.savedCover || outcome.updated) {
                                val count = updatedCovers.incrementAndGet()
                                if (count % 3 == 0) {
                                    val refreshed = readLibraryItemsFromDisk()
                                    _state.update {
                                        it.copy(items = refreshed, fetchCompletedCount = doneNow)
                                    }
                                    return@withPermit
                                }
                            }
                            _state.update { it.copy(fetchCompletedCount = doneNow) }
                        }
                    }
                }.awaitAll()
            }

            val finalItems = readLibraryItemsFromDisk()
            val downloadedCount = updatedCovers.get()
            val statusMsg = when {
                downloadedCount > 0 -> "Updated IFDB info & covers for $downloadedCount story(s)"
                forceAllMissing -> "No additional IFDB metadata or cover art found"
                else -> null
            }
            _state.update {
                it.copy(
                    items = finalItems,
                    isFetchingCovers = false,
                    fetchCompletedCount = 0,
                    fetchTotalCount = 0,
                    statusMessage = statusMsg ?: it.statusMessage
                )
            }
        } catch (ce: CancellationException) {
            val partialItems = runCatching { readLibraryItemsFromDisk() }.getOrNull()
            _state.update {
                it.copy(
                    items = partialItems ?: it.items,
                    isFetchingCovers = false,
                    fetchCompletedCount = 0,
                    fetchTotalCount = 0
                )
            }
            throw ce
        } finally {
            activeFetchJob = null
            _state.update {
                it.copy(isFetchingCovers = false, fetchCompletedCount = 0, fetchTotalCount = 0)
            }
            coverFetchMutex.unlock()
        }
    }

    suspend fun downloadResourceForGame(ifid: String, resource: IfdbResourceLink): File? {
        _state.update { it.copy(downloadingResourceUrl = resource.url) }
        return try {
            val savedFile = withContext(Dispatchers.IO) {
                val dataDir = FabulariumStorageManager.resolveGameDataDir(appContext, ifid)
                val docsDir = File(dataDir, "docs")
                if (!docsDir.exists() && !docsDir.mkdirs()) {
                    return@withContext null
                }

                val rawUrlName = resource.url.substringBefore('?').substringAfterLast('/', "")
                val isZip = rawUrlName.lowercase(Locale.ROOT).endsWith(".zip") ||
                    resource.compression.equals("zip", ignoreCase = true)

                if (isZip) {
                    val stem = FabulariumStorageManager.sanitizeFileName(
                        rawUrlName.substringBeforeLast('.', rawUrlName.ifBlank { resource.title }),
                        fallback = "docs"
                    )
                    val unpackDir = File(docsDir, stem)
                    if (!unpackDir.exists() && !unpackDir.mkdirs()) {
                        return@withContext null
                    }
                    val tempZip = File.createTempFile(".dl_", ".zip", docsDir)
                    try {
                        if (!downloadUrlToFile(resource.url, tempZip)) {
                            return@withContext null
                        }
                        val extracted = FileInputStream(tempZip).use { fis ->
                            FabulariumStorageManager.extractZipSafely(fis, unpackDir)
                        }
                        val primaryNames = resource.compressedPrimary
                            .split(',')
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                        var matched: File? = null
                        for (wanted in primaryNames) {
                            matched = extracted.firstOrNull { it.name.equals(wanted, ignoreCase = true) }
                            if (matched != null) break
                        }
                        matched ?: extracted.firstOrNull()
                    } finally {
                        tempZip.delete()
                    }
                } else {
                    val targetName = safeCachedNameForResource(resource)
                    val outFile = FabulariumStorageManager.ensureChildInsideDir(docsDir, targetName)
                    if (!downloadUrlToFile(resource.url, outFile)) {
                        return@withContext null
                    }
                    outFile
                }
            }
            val refreshed = readLibraryItemsFromDisk()
            _state.update {
                it.copy(
                    items = refreshed,
                    downloadingResourceUrl = null,
                    statusMessage = if (savedFile != null) "Saved ${savedFile.name} offline" else "Could not download ${resource.title}"
                )
            }
            savedFile
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    downloadingResourceUrl = null,
                    statusMessage = "Download failed: ${e.message}"
                )
            }
            null
        }
    }

    private suspend fun extractMissingEmbeddedCovers(items: List<GameLibraryItem>): Int = withContext(Dispatchers.IO) {
        val candidates = items.filter { item ->
            item.coverPath == null &&
                supportsEmbeddedCover(item) &&
                !hasEmbeddedCheckedMarker(item.ifid)
        }
        if (candidates.isEmpty()) return@withContext 0

        var extracted = 0
        val buf = java.nio.ByteBuffer.allocateDirect(2_000_000)
        for (item in candidates) {
            buf.clear()
            if (IFictionDbHelper.extractEmbeddedCoverIfMissing(appContext, item.filePath, item.ifid, buf)) {
                extracted++
            }
            markEmbeddedChecked(item.ifid)
        }
        extracted
    }

    private fun supportsEmbeddedCover(item: GameLibraryItem): Boolean {
        val ext = File(item.filePath).extension.lowercase(Locale.ROOT)
        val fmt = item.format.lowercase(Locale.ROOT)
        return ext in setOf("blorb", "zblorb", "gblorb", "blb", "zlb", "glb", "t3", "t2", "gam") ||
            fmt.contains("blorb") || fmt.contains("tads")
    }

    private data class IfdbFetchOutcome(
        val updated: Boolean = false,
        val savedCover: Boolean = false,
        val xmlFetched: Boolean = false,
        val resourceCount: Int = 0,
        val title: String? = null,
        val errorMessage: String? = null
    )

    private fun fetchAndStoreIfdbMetadata(ifid: String, serverUrl: String): IfdbFetchOutcome {
        return try {
            val record = synchronized(dbHelper) {
                val db = dbHelper.readableDatabase
                IFictionDbHelper.getByIfid(ifid, db)
            } ?: return IfdbFetchOutcome(errorMessage = "Could not find story $ifid in database")

            val savedFormat = record.format
            val encodedIfid = URLEncoder.encode(ifid, "UTF-8")
            val xml = fetchTextUrl(serverUrl + encodedIfid)
                ?: return IfdbFetchOutcome(xmlFetched = false)

            val parsed = runCatching { IFictionRecord.loadMetadataFromXML(record, xml) }.getOrDefault(false)
            record.format = savedFormat

            val extras = IfdbXmlExtrasParser.parse(xml)
            var savedExtras = false
            if (!extras.isEmpty) {
                val dataDir = FabulariumStorageManager.resolveGameDataDir(appContext, ifid)
                File(dataDir, "ifdb_extras.json").writeText(IfdbExtrasJsonCodec.encode(extras), Charsets.UTF_8)
                savedExtras = true
            }

            val gameDataRoot = runCatching {
                FabulariumStorageManager.resolveDir(appContext, GLKConstants.SUBDIR.GAMEDATA)
            }.getOrNull()
            var savedCover = false
            if (findExistingCoverFile(gameDataRoot, ifid) == null && !record.coverURL.isNullOrBlank()) {
                val imgBytes = fetchBytesUrl(record.coverURL)
                if (imgBytes != null && imgBytes.isNotEmpty()) {
                    IFictionRecord.saveCoverToDisk(appContext, imgBytes, 0, imgBytes.size, ifid)
                    savedCover = true
                }
            }

            if (parsed || savedCover) {
                synchronized(dbHelper) {
                    val db = dbHelper.writableDatabase
                    IFictionDbHelper.putRecord(record, db)
                }
            }

            IfdbFetchOutcome(
                updated = parsed || savedCover || savedExtras,
                savedCover = savedCover,
                xmlFetched = true,
                resourceCount = extras.resources.size,
                title = record.title
            )
        } catch (e: Exception) {
            IfdbFetchOutcome(errorMessage = e.message)
        }
    }

    private fun hasIfdbExtrasCheckedMarker(ifid: String): Boolean =
        markerFile(ifid, ".ifdb_v2_checked")?.exists() == true

    private fun markIfdbChecked(ifid: String) {
        runCatching {
            markerFile(ifid, ".ifdb_checked", createDir = true)?.createNewFile()
            markerFile(ifid, ".ifdb_v2_checked", createDir = true)?.createNewFile()
        }
    }

    private fun hasEmbeddedCheckedMarker(ifid: String): Boolean = markerFile(ifid, ".embedded_cover_checked")?.exists() == true

    private fun markEmbeddedChecked(ifid: String) {
        runCatching { markerFile(ifid, ".embedded_cover_checked", createDir = true)?.createNewFile() }
    }

    private fun markerFile(ifid: String, name: String, createDir: Boolean = false): File? {
        return try {
            if (createDir) {
                File(FabulariumStorageManager.resolveGameDataDir(appContext, ifid), name)
            } else {
                val root = FabulariumStorageManager.resolveDir(appContext, GLKConstants.SUBDIR.GAMEDATA)
                File(File(root, FabulariumStorageManager.sanitizeIfid(ifid)), name)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun findExistingCoverFile(gameDataRoot: File?, ifid: String): File? {
        if (gameDataRoot == null) return null
        val folderNames = linkedSetOf(
            FabulariumStorageManager.sanitizeIfid(ifid),
            ifid,
            ifid.lowercase(Locale.ROOT)
        )
        for (folder in folderNames) {
            if (folder.isBlank()) continue
            val candidate = File(File(gameDataRoot, folder), "cover.png")
            if (candidate.isFile && candidate.length() > 0L) {
                return candidate
            }
        }
        return null
    }

    private fun safeCachedNameForResource(resource: IfdbResourceLink): String {
        val fromUrl = resource.url.substringBefore('?').substringAfterLast('/', "")
        val base = fromUrl.ifBlank { resource.title }
        return FabulariumStorageManager.sanitizeFileName(base, fallback = "resource.dat")
    }

    private fun resolveCachedResourcePath(dataDirs: List<File>, resource: IfdbResourceLink): String? {
        for (dataDir in dataDirs) {
            val docsDir = File(dataDir, "docs")
            if (!docsDir.isDirectory) continue
            val direct = File(docsDir, safeCachedNameForResource(resource))
            if (direct.isFile && direct.length() > 0L) return direct.absolutePath
            val urlName = resource.url.substringBefore('?').substringAfterLast('/', "")
            if (urlName.lowercase(Locale.ROOT).endsWith(".zip") || resource.compression.equals("zip", ignoreCase = true)) {
                val stem = FabulariumStorageManager.sanitizeFileName(
                    urlName.substringBeforeLast('.', urlName.ifBlank { resource.title }),
                    fallback = "docs"
                )
                val unpackDir = File(docsDir, stem)
                if (unpackDir.isDirectory) {
                    val files = unpackDir.walkTopDown().filter { it.isFile }.toList()
                    val primaryNames = resource.compressedPrimary
                        .split(',')
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                    for (wanted in primaryNames) {
                        val hit = files.firstOrNull { it.name.equals(wanted, ignoreCase = true) }
                        if (hit != null) return hit.absolutePath
                    }
                    files.firstOrNull()?.let { return it.absolutePath }
                }
            }
        }
        return null
    }

    suspend fun importSaveForGame(ifid: String, fileType: Int, uri: Uri) {
        val dir = withContext(Dispatchers.IO) {
            FabulariumStorageManager.resolveGameDataDir(appContext, ifid)
        }
        val staged = FabulariumStorageManager.stageSaveFromUri(appContext, dir, fileType, uri)
        val loaded = readLibraryItemsFromDisk()
        _state.update {
            it.copy(
                items = loaded,
                statusMessage = "Imported ${staged.name}"
            )
        }
    }

    suspend fun exportSaveForGame(sourceFile: File, destUri: Uri) {
        FabulariumStorageManager.exportFileToUri(appContext, sourceFile, destUri)
        _state.update { it.copy(statusMessage = "Exported ${sourceFile.name}") }
    }

    suspend fun deleteSaveForGame(sourceFile: File) {
        val deleted = withContext(Dispatchers.IO) { FabulariumStorageManager.deleteStagedFile(sourceFile) }
        if (deleted) {
            val loaded = readLibraryItemsFromDisk()
            _state.update { it.copy(items = loaded, statusMessage = "Deleted ${sourceFile.name}") }
        }
    }

    fun selectGame(ifid: String?) {
        _state.update { it.copy(selectedIfid = ifid) }
    }

    fun setSearchQuery(query: String) {
        _state.update { it.copy(searchQuery = query) }
    }

    fun setSort(field: LibrarySortField, ascending: Boolean) {
        _state.update { it.copy(sortField = field, sortAscending = ascending) }
    }

    fun clearStatusMessage() {
        _state.update { it.copy(statusMessage = null) }
    }

    private suspend fun readLibraryItemsFromDisk(): List<GameLibraryItem> = withContext(Dispatchers.IO) {
        val records = synchronized(dbHelper) {
            val db = dbHelper.readableDatabase
            IFictionDbHelper.loadAll(db)
        }
        val gameDataRoot = try {
            FabulariumStorageManager.resolveDir(appContext, GLKConstants.SUBDIR.GAMEDATA)
        } catch (_: Exception) {
            null
        }
        val parentDocCache = HashMap<String, LocalGameDocsScanner.ParentDirSnapshot>()
        records.mapNotNull { rec ->
            val ifid = rec.ifids?.firstOrNull()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val dataDirs = FabulariumStorageManager.listExistingGameDataDirs(gameDataRoot, ifid)
            val coverFile = findExistingCoverFile(gameDataRoot, ifid)
            val saves = dataDirs.flatMap { dir ->
                FabulariumStorageManager.listStagedFiles(dir, GLKConstants.fileusage_SavedGame) +
                    FabulariumStorageManager.listStagedFiles(dir, GLKConstants.fileusage_Transcript)
            }.distinctBy { it.absolutePath }
            val rawExtras = dataDirs.firstNotNullOfOrNull { dir ->
                File(dir, "ifdb_extras.json")
                    .takeIf { it.isFile }
                    ?.let { f -> runCatching { IfdbExtrasJsonCodec.decode(f.readText(Charsets.UTF_8)) }.getOrNull() }
            } ?: GameIfdbExtras()
            val resolvedExtras = if (rawExtras.resources.isEmpty()) {
                rawExtras
            } else {
                rawExtras.copy(
                    resources = rawExtras.resources.map { link ->
                        link.copy(cachedLocalPath = resolveCachedResourcePath(dataDirs, link))
                    }
                )
            }
            val storyPath = rec.file_path ?: ""
            val rawTitle = rec.title?.takeIf { it.isNotBlank() } ?: File(storyPath).name
            val resolvedTitle = HtmlEntityDecoder.decode(rawTitle)
            val resolvedAuthor = HtmlEntityDecoder.decode(rec.author?.takeIf { it.isNotBlank() } ?: "Unknown author")
            val resolvedHeadline = HtmlEntityDecoder.decode(rec.headline ?: "")
            val resolvedGenre = HtmlEntityDecoder.decode(rec.genre ?: "")
            val resolvedSeries = HtmlEntityDecoder.decode(rec.series ?: "")
            val localDocs = LocalGameDocsScanner.scanForGame(storyPath, resolvedTitle, dataDirs, parentDocCache)

            GameLibraryItem(
                ifid = ifid,
                title = resolvedTitle,
                author = resolvedAuthor,
                format = rec.format?.takeIf { it.isNotBlank() } ?: "unknown",
                filePath = storyPath,
                description = rec.description ?: "",
                headline = resolvedHeadline,
                firstPublished = rec.firstpublished ?: "",
                genre = resolvedGenre,
                forgiveness = rec.forgiveness ?: "",
                language = rec.language ?: "",
                series = resolvedSeries,
                seriesNumber = rec.seriesnumber,
                starRating = rec.starrating,
                ratingCount = rec.ratingcounttot,
                coverPath = coverFile?.absolutePath,
                coverLastModified = coverFile?.lastModified() ?: 0L,
                stagedSaves = saves,
                extras = resolvedExtras,
                localDocs = localDocs
            )
        }
    }

    private fun fetchTextUrl(urlStr: String): String? {
        val result = fetchUrlBytesWithType(urlStr, maxBytes = 4L * 1024L * 1024L) ?: return null
        val charset = parseCharsetFromContentType(result.second)
        return result.first.toString(charset)
    }

    private fun fetchBytesUrl(urlStr: String): ByteArray? =
        fetchUrlBytesWithType(urlStr, maxBytes = 16L * 1024L * 1024L)?.first

    private fun parseCharsetFromContentType(contentType: String?): Charset {
        if (contentType.isNullOrBlank()) return Charsets.UTF_8
        for (part in contentType.split(';')) {
            val trimmed = part.trim()
            if (trimmed.startsWith("charset=", ignoreCase = true)) {
                val rawName = trimmed.substring(8).trim().trim('"', '\'')
                if (rawName.isNotEmpty()) {
                    return runCatching { Charset.forName(rawName) }.getOrDefault(Charsets.UTF_8)
                }
            }
        }
        return Charsets.UTF_8
    }

    private fun openResolvedConnection(urlStr: String): HttpURLConnection? {
        var curUrl = urlStr
        repeat(6) {
            val base = URL(curUrl)
            val proto = base.protocol.lowercase(Locale.ROOT)
            if (proto != "http" && proto != "https") return null
            val conn = (base.openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 15000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Fabularium/1.5.1 (Android)")
            }
            val code = runCatching { conn.responseCode }.getOrElse {
                conn.disconnect()
                return null
            }
            if (code == HttpURLConnection.HTTP_MOVED_PERM ||
                code == HttpURLConnection.HTTP_MOVED_TEMP ||
                code == HttpURLConnection.HTTP_SEE_OTHER ||
                code == 307 ||
                code == 308
            ) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) return null
                curUrl = URL(base, loc).toString()
                return@repeat
            }
            if (code != HttpURLConnection.HTTP_OK) {
                conn.disconnect()
                return null
            }
            return conn
        }
        return null
    }

    private fun fetchUrlBytesWithType(urlStr: String, maxBytes: Long): Pair<ByteArray, String?>? {
        val conn = openResolvedConnection(urlStr) ?: return null
        return try {
            val contentType = conn.contentType
            BufferedInputStream(conn.inputStream, 8192).use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0L
                var read = input.read(buf)
                while (read != -1) {
                    total += read
                    if (total > maxBytes) {
                        throw IOException("Response exceeds maximum allowed size ($maxBytes bytes)")
                    }
                    out.write(buf, 0, read)
                    read = input.read(buf)
                }
                out.toByteArray() to contentType
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun downloadUrlToFile(urlStr: String, destFile: File, maxBytes: Long = 256L * 1024L * 1024L): Boolean {
        val conn = openResolvedConnection(urlStr) ?: return false
        val parent = destFile.parentFile ?: run {
            conn.disconnect()
            return false
        }
        val partFile = File.createTempFile(".dlpart_", ".tmp", parent)
        return try {
            BufferedInputStream(conn.inputStream, 16384).use { input ->
                BufferedOutputStream(FileOutputStream(partFile), 16384).use { output ->
                    val buf = ByteArray(16384)
                    var total = 0L
                    var read = input.read(buf)
                    while (read != -1) {
                        total += read
                        if (total > maxBytes) {
                            throw IOException("Download exceeds maximum allowed size ($maxBytes bytes)")
                        }
                        output.write(buf, 0, read)
                        read = input.read(buf)
                    }
                    output.flush()
                }
            }
            if (destFile.exists() && !destFile.delete()) {
                BufferedOutputStream(FileOutputStream(destFile), 16384).use { output ->
                    BufferedInputStream(FileInputStream(partFile), 16384).use { input ->
                        input.copyTo(output, 16384)
                    }
                    output.flush()
                }
                partFile.delete()
            } else if (!partFile.renameTo(destFile)) {
                BufferedOutputStream(FileOutputStream(destFile), 16384).use { output ->
                    BufferedInputStream(FileInputStream(partFile), 16384).use { input ->
                        input.copyTo(output, 16384)
                    }
                    output.flush()
                }
                partFile.delete()
            }
            true
        } catch (e: Exception) {
            partFile.delete()
            throw e
        } finally {
            conn.disconnect()
        }
    }
}
