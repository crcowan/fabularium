package com.luxlunae.fabularium.storage

import android.content.ContentResolver
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.preference.PreferenceManager
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.luxlunae.fabularium.FabLogger
import com.luxlunae.fabularium.PreferencesActivity
import com.luxlunae.glk.GLKConstants
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

/**
 * Immutable metadata for a staged save, transcript, input record, or auxiliary Glk data file
 * residing in app-private storage so C/POSIX interpreters (`fopen`/`fread`/`fwrite`) and Java
 * interpreters have direct filesystem access under Android Scoped Storage.
 */
data class StagedSaveFile(
    val nameWithoutExtension: String,
    val fileName: String,
    val absolutePath: String,
    val extension: String,
    val fileType: Int,
    val sizeBytes: Long,
    val lastModifiedMs: Long
) {
    val file: File
        get() = File(absolutePath)
}

/**
 * Result of staging a single SAF URI into app-private storage.
 */
data class SafImportItemResult(
    val sourceUri: String,
    val displayName: String,
    val stagedFiles: List<File>,
    val errorMessage: String? = null
)

/**
 * Aggregated result of staging one or more SAF URIs into app-private storage.
 */
data class SafImportBatchResult(
    val importedFiles: List<File>,
    val itemResults: List<SafImportItemResult>
) {
    val failureCount: Int
        get() = itemResults.count { it.errorMessage != null }
}

/**
 * Manages app-private Fabularium directories and Storage Access Framework (SAF)
 * import/export staging so all C/POSIX and Java IF interpreters run without legacy
 * shared-storage permissions.
 */
object FabulariumStorageManager {

    private const val ROOT_FOLDER_NAME = "Fabularium"
    private const val DEFAULT_GAME_SUBDIR = "Games/"
    private const val DEFAULT_GAME_DATA_SUBDIR = "GameData/"
    private const val DEFAULT_PROJECTS_SUBDIR = "Projects/"
    private const val DEFAULT_LIB_SUBDIR = "Lib/"
    private const val DEFAULT_INCLUDE_SUBDIR = "Include/"
    private const val DEFAULT_FONTS_SUBDIR = "Fonts/"

    private const val INFORM_SUBDIR = "Inform/"
    private const val TADS3_SUBDIR = "Tads3/"
    private const val ADRIFT_SUBDIR = "Adrift/"

    private const val COPY_BUFFER_SIZE = 16 * 1024
    const val DEFAULT_MAX_ZIP_ENTRIES = 1024
    const val DEFAULT_MAX_ZIP_ENTRY_BYTES = 128L * 1024L * 1024L
    const val DEFAULT_MAX_ZIP_TOTAL_BYTES = 256L * 1024L * 1024L

    private val KNOWN_STORY_EXTENSIONS = setOf(
        "z1", "z2", "z3", "z4", "z5", "z6", "z7", "z8",
        "zblorb", "zlb", "ulx", "gblorb", "glb", "blb",
        "t2", "t3", "gam",
        "taf",
        "hugo", "hex",
        "agx", "d$$",
        "acd", "a3c",
        "l9", "sna", "mag",
        "dat", "saga", "cas", "adv", "adrift",
        "html", "htm"
    )

    @JvmStatic
    @Throws(IOException::class)
    fun getDefaultRootDir(context: Context): File {
        val root = File(context.applicationContext.filesDir, ROOT_FOLDER_NAME)
        if (!root.exists() && !root.mkdirs()) {
            throw IOException("Could not create app storage directory: ${root.absolutePath}")
        }
        return root
    }

    @JvmStatic
    @Suppress("DEPRECATION")
    @Throws(IOException::class, SecurityException::class)
    fun resolveDir(context: Context, subdir: GLKConstants.SUBDIR?): File {
        val appContext = context.applicationContext
        val prefs = PreferenceManager.getDefaultSharedPreferences(appContext)

        if (subdir == null) {
            val overridePath = prefs.getString(PreferencesActivity.KEY_PREF_APP_PATH, "") ?: ""
            if (overridePath.isNotBlank()) {
                val overrideDir = File(overridePath)
                if (overrideDir.exists() && overrideDir.isDirectory && overrideDir.canWrite()) {
                    return overrideDir
                }
                FabLogger.warn("Ignoring unreachable root path override '$overridePath'; using app-private storage.")
            }
            return getDefaultRootDir(appContext)
        }

        return when (subdir) {
            GLKConstants.SUBDIR.LIB_INFORM -> ensureSubdir(resolveDir(appContext, GLKConstants.SUBDIR.LIB), INFORM_SUBDIR)
            GLKConstants.SUBDIR.LIB_TADS3 -> ensureSubdir(resolveDir(appContext, GLKConstants.SUBDIR.LIB), TADS3_SUBDIR)
            GLKConstants.SUBDIR.LIB_ADRIFT -> ensureSubdir(resolveDir(appContext, GLKConstants.SUBDIR.LIB), ADRIFT_SUBDIR)
            GLKConstants.SUBDIR.INCLUDE_INFORM -> ensureSubdir(resolveDir(appContext, GLKConstants.SUBDIR.INCLUDE), INFORM_SUBDIR)
            GLKConstants.SUBDIR.INCLUDE_TADS3 -> ensureSubdir(resolveDir(appContext, GLKConstants.SUBDIR.INCLUDE), TADS3_SUBDIR)
            else -> {
                val (prefKey, defaultSubdir) = when (subdir) {
                    GLKConstants.SUBDIR.GAME -> PreferencesActivity.KEY_PREF_GAME_PATH to DEFAULT_GAME_SUBDIR
                    GLKConstants.SUBDIR.GAMEDATA -> PreferencesActivity.KEY_PREF_GAME_DATA_PATH to DEFAULT_GAME_DATA_SUBDIR
                    GLKConstants.SUBDIR.PROJECTS -> PreferencesActivity.KEY_PREF_PROJECTS_PATH to DEFAULT_PROJECTS_SUBDIR
                    GLKConstants.SUBDIR.LIB -> PreferencesActivity.KEY_PREF_LIB_PATH to DEFAULT_LIB_SUBDIR
                    GLKConstants.SUBDIR.INCLUDE -> PreferencesActivity.KEY_PREF_INCLUDE_PATH to DEFAULT_INCLUDE_SUBDIR
                    GLKConstants.SUBDIR.FONTS -> PreferencesActivity.KEY_PREF_FONTS_PATH to DEFAULT_FONTS_SUBDIR
                    GLKConstants.SUBDIR.LIB_INFORM,
                    GLKConstants.SUBDIR.LIB_TADS3,
                    GLKConstants.SUBDIR.LIB_ADRIFT,
                    GLKConstants.SUBDIR.INCLUDE_INFORM,
                    GLKConstants.SUBDIR.INCLUDE_TADS3 -> throw IllegalArgumentException("Unexpected subdir: $subdir")
                }
                val overridePath = prefs.getString(prefKey, "") ?: ""
                if (overridePath.isNotBlank()) {
                    val overrideDir = File(overridePath)
                    if (overrideDir.exists() && overrideDir.isDirectory) {
                        return overrideDir
                    }
                    throw IOException("Configured directory does not exist: $overridePath")
                }
                ensureSubdir(resolveDir(appContext, null), defaultSubdir)
            }
        }
    }

    @JvmStatic
    @Throws(IOException::class, SecurityException::class)
    fun resolveDirPath(context: Context, subdir: GLKConstants.SUBDIR?): String {
        return ensureTrailingSlash(resolveDir(context, subdir).absolutePath)
    }

    @JvmStatic
    @Throws(IOException::class)
    fun resolveGameDataDir(context: Context, ifid: String): File {
        val gameDataRoot = resolveDir(context, GLKConstants.SUBDIR.GAMEDATA)
        val safeIfid = sanitizeIfid(ifid)
        val target = ensureChildInsideDir(gameDataRoot, safeIfid)
        if (!target.exists() && !target.mkdirs()) {
            throw IOException("Could not create game data directory: ${target.absolutePath}")
        }
        return target
    }

    /**
     * Returns all existing `GameData/<ifid>` folders matching [ifid] across case variations
     * (because `GLKModel` lowercases `mIFID` on Android's case-sensitive filesystem while
     * `IFictionDbHelper` stores Babel's original uppercase IFID).
     */
    @JvmStatic
    fun listExistingGameDataDirs(gameDataRoot: File?, ifid: String): List<File> {
        if (gameDataRoot == null || ifid.isBlank()) return emptyList()
        val safe = sanitizeIfid(ifid)
        val candidates = linkedSetOf(
            safe,
            sanitizeIfid(ifid.uppercase(Locale.ROOT)),
            sanitizeIfid(ifid.lowercase(Locale.ROOT)),
            ifid
        )
        val seenCanonical = HashSet<String>()
        val result = ArrayList<File>()
        for (name in candidates) {
            if (name.isBlank()) continue
            val dir = runCatching { ensureChildInsideDir(gameDataRoot, name) }.getOrNull() ?: continue
            if (dir.isDirectory) {
                val canonical = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
                if (seenCanonical.add(canonical)) {
                    result.add(dir)
                }
            }
        }
        return result
    }

    @JvmStatic
    fun listExistingGameDataDirs(context: Context, ifid: String): List<File> {
        val root = runCatching { resolveDir(context, GLKConstants.SUBDIR.GAMEDATA) }.getOrNull()
        return listExistingGameDataDirs(root, ifid)
    }

    @JvmStatic
    fun resolveDisplayName(context: Context, uri: Uri): String {
        val cr = context.contentResolver
        var cursor: Cursor? = null
        try {
            cursor = cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            if (cursor != null && cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) {
                    val raw = cursor.getString(idx)
                    if (!raw.isNullOrBlank()) {
                        return sanitizeFileName(raw)
                    }
                }
            }
        } catch (e: Exception) {
            FabLogger.warn("Could not query SAF display name for $uri: ${e.message}")
        } finally {
            cursor?.close()
        }

        val lastSegment = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':')
        return sanitizeFileName(lastSegment ?: "imported_file")
    }

    /**
     * Stages story files or `.zip` archives selected via SAF `OpenDocument` / `OpenMultipleDocuments`
     * into app-private `Games/`. `.zip` archives are safely unpacked into their own subdirectory so
     * companion assets (`.blb`, graphics, HTML/JS files) remain co-located for C/POSIX interpreters.
     */
    suspend fun importStoriesFromUris(
        context: Context,
        uris: List<Uri>
    ): SafImportBatchResult = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val gamesDir = resolveDir(appContext, GLKConstants.SUBDIR.GAME)
        importStoriesIntoDir(appContext, gamesDir, uris)
    }

    internal fun importStoriesIntoDir(
        context: Context,
        gamesDir: File,
        uris: List<Uri>
    ): SafImportBatchResult {
        val cr = context.contentResolver
        val imported = mutableListOf<File>()
        val results = mutableListOf<SafImportItemResult>()

        for (uri in uris) {
            val displayName = resolveDisplayName(context, uri)
            try {
                val staged = if (isArchiveFileName(displayName)) {
                    val baseFolder = sanitizeFileName(
                        displayName.substringBeforeLast('.', displayName),
                        fallback = "archive"
                    )
                    val targetDir = resolveUniqueFile(gamesDir, baseFolder)
                    if (!targetDir.mkdirs()) {
                        throw IOException("Failed to create folder ${targetDir.absolutePath}")
                    }
                    try {
                        cr.openInputStream(uri)?.use { input ->
                            val extracted = extractZipSafely(input, targetDir)
                            selectPlayableOrAllFiles(extracted)
                        } ?: throw IOException("Could not open SAF input stream for $displayName")
                    } catch (e: Exception) {
                        targetDir.deleteRecursively()
                        throw e
                    }
                } else {
                    val targetFile = resolveUniqueFile(gamesDir, displayName)
                    cr.openInputStream(uri)?.use { input ->
                        copyStreamAtomically(input, targetFile)
                    } ?: throw IOException("Could not open SAF input stream for $displayName")
                    listOf(targetFile)
                }

                imported.addAll(staged)
                results.add(
                    SafImportItemResult(
                        sourceUri = uri.toString(),
                        displayName = displayName,
                        stagedFiles = staged
                    )
                )
            } catch (e: Exception) {
                FabLogger.error("SAF import failed for '$displayName': ${e.message}")
                results.add(
                    SafImportItemResult(
                        sourceUri = uri.toString(),
                        displayName = displayName,
                        stagedFiles = emptyList(),
                        errorMessage = e.message ?: "Import failed"
                    )
                )
            }
        }

        return SafImportBatchResult(importedFiles = imported, itemResults = results)
    }

    /**
     * Stages an entire folder chosen via SAF `OpenDocumentTree` into `Games/<folderName>/`,
     * preserving subdirectories for multi-file HTML, TADS, or Blorb games.
     */
    suspend fun importStoryTree(
        context: Context,
        treeUri: Uri
    ): SafImportBatchResult = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val gamesDir = resolveDir(appContext, GLKConstants.SUBDIR.GAME)
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
        val rootName = sanitizeFileName(resolveDisplayName(appContext, rootDocUri), fallback = "ImportedStories")
        val targetRoot = resolveUniqueFile(gamesDir, rootName)
        if (!targetRoot.mkdirs()) {
            throw IOException("Failed to create folder ${targetRoot.absolutePath}")
        }

        val stagedFiles = mutableListOf<File>()
        copyDocumentTreeRecursive(appContext, appContext.contentResolver, treeUri, rootDocId, targetRoot, stagedFiles)
        val storyFiles = selectPlayableOrAllFiles(stagedFiles)

        SafImportBatchResult(
            importedFiles = storyFiles,
            itemResults = listOf(
                SafImportItemResult(
                    sourceUri = treeUri.toString(),
                    displayName = rootName,
                    stagedFiles = storyFiles
                )
            )
        )
    }

    private fun copyDocumentTreeRecursive(
        context: Context,
        cr: ContentResolver,
        treeUri: Uri,
        parentDocId: String,
        targetDir: File,
        outFiles: MutableList<File>
    ) {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        cr.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
            while (cursor.moveToNext()) {
                val docId = cursor.getString(idIdx)
                val rawName = cursor.getString(nameIdx) ?: continue
                val mime = cursor.getString(mimeIdx)
                val safeName = sanitizeFileName(rawName)
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    val subDir = ensureChildInsideDir(targetDir, safeName)
                    if (!subDir.exists() && !subDir.mkdirs()) {
                        throw IOException("Could not create subdirectory ${subDir.absolutePath}")
                    }
                    copyDocumentTreeRecursive(context, cr, treeUri, docId, subDir, outFiles)
                } else {
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    val destFile = resolveUniqueFile(targetDir, safeName)
                    cr.openInputStream(docUri)?.use { input ->
                        copyStreamAtomically(input, destFile)
                    }
                    outFiles.add(destFile)
                }
            }
        }
    }

    /**
     * Stages a user-selected save, transcript, input record, or Glk data file from SAF into
     * app-private `GameData/<ifid>/` so interpreters can read it directly via POSIX `fopen`/`RandomAccessFile`.
     */
    suspend fun stageSaveFromUri(
        context: Context,
        targetDir: File,
        fileType: Int,
        uri: Uri,
        customBaseName: String? = null
    ): File = withContext(Dispatchers.IO) {
        if (!targetDir.exists() && !targetDir.mkdirs()) {
            throw IOException("Cannot create target save directory: ${targetDir.absolutePath}")
        }
        val ext = fileTypeToExtension(fileType)
        val rawName = customBaseName?.takeIf { it.isNotBlank() } ?: resolveDisplayName(context, uri)
        val normalizedName = resolveSaveFileName(rawName, ext)
        val destFile = resolveUniqueFile(targetDir, normalizedName)

        context.contentResolver.openInputStream(uri)?.use { input ->
            copyStreamAtomically(input, destFile)
        } ?: throw IOException("Could not open selected document for import")

        destFile
    }

    /**
     * Exports a staged save, transcript, input record, or Glk data file from app-private storage
     * to a SAF destination URI created via `CreateDocument`.
     */
    suspend fun exportFileToUri(
        context: Context,
        sourceFile: File,
        destinationUri: Uri
    ): Unit = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || !sourceFile.isFile) {
            throw IOException("Source file does not exist: ${sourceFile.absolutePath}")
        }
        val cr = context.contentResolver
        val out = try {
            cr.openOutputStream(destinationUri, "wt") ?: cr.openOutputStream(destinationUri)
        } catch (_: Exception) {
            cr.openOutputStream(destinationUri)
        } ?: throw IOException("Could not open SAF output stream for export")

        out.use { output ->
            BufferedInputStream(FileInputStream(sourceFile), COPY_BUFFER_SIZE).use { input ->
                input.copyTo(output, COPY_BUFFER_SIZE)
                output.flush()
            }
        }
    }

    @JvmStatic
    fun listStagedFiles(dirPath: String, fileType: Int): List<StagedSaveFile> {
        val dir = File(dirPath)
        return listStagedFiles(dir, fileType)
    }

    @JvmStatic
    fun listStagedFiles(dir: File, fileType: Int): List<StagedSaveFile> {
        val ext = fileTypeToExtension(fileType)
        if (!dir.exists() || !dir.isDirectory || ext.isEmpty()) {
            return emptyList()
        }
        val files = dir.listFiles() ?: return emptyList()
        return files.asSequence()
            .filter { it.isFile && it.name.endsWith(ext) }
            .map { f ->
                val baseName = f.name.substring(0, f.name.length - ext.length)
                StagedSaveFile(
                    nameWithoutExtension = baseName,
                    fileName = f.name,
                    absolutePath = f.absolutePath,
                    extension = ext,
                    fileType = fileType,
                    sizeBytes = f.length(),
                    lastModifiedMs = f.lastModified()
                )
            }
            .sortedByDescending { it.lastModifiedMs }
            .toList()
    }

    @JvmStatic
    fun findNextFreeSaveSlot(dir: File, ext: String): String {
        var slot = 1
        while (true) {
            val candidateName = "$slot$ext"
            if (!File(dir, candidateName).exists()) {
                return candidateName
            }
            slot++
        }
    }

    @JvmStatic
    fun renameStagedFile(sourceFile: File, newBaseName: String, ext: String): File? {
        val parent = sourceFile.parentFile ?: return null
        val cleaned = sanitizeFileName(newBaseName.replace(".", ""), fallback = "")
        if (cleaned.isEmpty()) {
            return null
        }
        val target = ensureChildInsideDir(parent, cleaned + ext)
        if (target.exists()) {
            return null
        }
        return if (sourceFile.renameTo(target)) target else null
    }

    @JvmStatic
    fun deleteStagedFile(sourceFile: File): Boolean {
        return sourceFile.exists() && sourceFile.delete()
    }

    @JvmStatic
    fun fileTypeToExtension(fileType: Int): String {
        return when (fileType and GLKConstants.fileusage_TypeMask) {
            GLKConstants.fileusage_SavedGame -> GLKConstants.GLK_SAVE_EXT
            GLKConstants.fileusage_Transcript -> GLKConstants.GLK_TRANSCRIPT_EXT
            GLKConstants.fileusage_InputRecord -> GLKConstants.GLK_INPUT_RECORD_EXT
            GLKConstants.fileusage_Data -> GLKConstants.GLK_DATA_EXT
            else -> ""
        }
    }

    @JvmStatic
    fun fileTypeToMimeType(fileType: Int): String {
        return when (fileType and GLKConstants.fileusage_TypeMask) {
            GLKConstants.fileusage_Transcript,
            GLKConstants.fileusage_InputRecord -> "text/plain"
            else -> "application/octet-stream"
        }
    }

    @JvmStatic
    fun ensureTrailingSlash(path: String): String {
        return if (path.endsWith(File.separator) || path.endsWith("/")) path else "$path/"
    }

    @JvmStatic
    fun sanitizeFileName(rawName: String, fallback: String = "unnamed"): String {
        val leaf = rawName
            .replace('\u0000', '_')
            .replace('\\', '/')
            .substringAfterLast('/')
            .trim()
            .trimStart('.')
            .replace("..", "_")
            .replace(Regex("[/:*?\"<>|\\p{Cntrl}]"), "_")
            .trim()
        return if (leaf.isEmpty() || leaf == "." || leaf == "..") fallback else leaf
    }

    @JvmStatic
    fun sanitizeIfid(rawIfid: String): String {
        val cleaned = sanitizeFileName(rawIfid, fallback = "unknown")
        return cleaned.replace(Regex("\\s+"), "_")
    }

    @JvmStatic
    fun resolveSaveFileName(rawName: String, expectedExt: String): String {
        val safe = sanitizeFileName(rawName, fallback = "save")
        if (expectedExt.isBlank()) {
            return safe
        }
        return if (safe.lowercase(Locale.ROOT).endsWith(expectedExt.lowercase(Locale.ROOT))) {
            safe
        } else {
            val stem = safe.substringBeforeLast('.', safe).ifBlank { "save" }
            "$stem$expectedExt"
        }
    }

    @JvmStatic
    fun isArchiveFileName(fileName: String): Boolean {
        return fileName.lowercase(Locale.ROOT).endsWith(".zip")
    }

    @JvmStatic
    fun isKnownStoryExtension(ext: String): Boolean {
        return KNOWN_STORY_EXTENSIONS.contains(ext.lowercase(Locale.ROOT).trimStart('.'))
    }

    @JvmStatic
    @Throws(IOException::class)
    fun ensureChildInsideDir(parentDir: File, relativeName: String): File {
        val child = File(parentDir, relativeName)
        val canonicalParent = parentDir.canonicalPath
        val canonicalChild = child.canonicalPath
        val prefix = if (canonicalParent.endsWith(File.separator)) {
            canonicalParent
        } else {
            canonicalParent + File.separator
        }
        if (!canonicalChild.startsWith(prefix)) {
            throw IOException("Refusing path outside target directory: $relativeName")
        }
        return child
    }

    @JvmStatic
    fun resolveUniqueFile(dir: File, desiredName: String): File {
        val safeName = sanitizeFileName(desiredName)
        val first = ensureChildInsideDir(dir, safeName)
        if (!first.exists()) {
            return first
        }
        val dotIdx = safeName.lastIndexOf('.')
        val stem = if (dotIdx > 0) safeName.substring(0, dotIdx) else safeName
        val ext = if (dotIdx > 0) safeName.substring(dotIdx) else ""
        var counter = 1
        while (true) {
            val candidate = ensureChildInsideDir(dir, "${stem}_$counter$ext")
            if (!candidate.exists()) {
                return candidate
            }
            counter++
        }
    }

    @JvmStatic
    @JvmOverloads
    @Throws(IOException::class)
    fun extractZipSafely(
        zipInput: InputStream,
        destinationDir: File,
        maxEntries: Int = DEFAULT_MAX_ZIP_ENTRIES,
        maxTotalBytes: Long = DEFAULT_MAX_ZIP_TOTAL_BYTES,
        maxEntryBytes: Long = DEFAULT_MAX_ZIP_ENTRY_BYTES
    ): List<File> {
        val extracted = mutableListOf<File>()
        val createdDirs = mutableListOf<File>()
        val canonicalDestPrefix = destinationDir.canonicalPath.let {
            if (it.endsWith(File.separator)) it else it + File.separator
        }

        try {
            ZipInputStream(BufferedInputStream(zipInput, COPY_BUFFER_SIZE)).use { zis ->
                val buffer = ByteArray(COPY_BUFFER_SIZE)
                var entry: ZipEntry? = zis.nextEntry
                var entryCount = 0
                var totalBytes = 0L

                while (entry != null) {
                    entryCount++
                    if (entryCount > maxEntries) {
                        throw IOException("Archive exceeds maximum allowed entries ($maxEntries)")
                    }
                    val entryName = entry.name.replace('\\', '/').trimStart('/')
                    if (entryName.isEmpty()) {
                        zis.closeEntry()
                        entry = zis.nextEntry
                        continue
                    }
                    val outFile = File(destinationDir, entryName)
                    if (!outFile.canonicalPath.startsWith(canonicalDestPrefix)) {
                        throw IOException("Blocked unsafe zip entry: ${entry.name}")
                    }
                    if (entry.isDirectory) {
                        if (!outFile.exists()) {
                            if (!outFile.mkdirs()) {
                                throw IOException("Could not create zip directory: ${outFile.absolutePath}")
                            }
                            createdDirs.add(outFile)
                        }
                    } else {
                        val parent = outFile.parentFile
                        if (parent != null && !parent.exists()) {
                            if (!parent.mkdirs()) {
                                throw IOException("Could not create parent directory: ${parent.absolutePath}")
                            }
                            createdDirs.add(parent)
                        }
                        var entryBytes = 0L
                        extracted.add(outFile)
                        BufferedOutputStream(FileOutputStream(outFile), COPY_BUFFER_SIZE).use { bos ->
                            var read = zis.read(buffer)
                            while (read != -1) {
                                entryBytes += read
                                totalBytes += read
                                if (entryBytes > maxEntryBytes) {
                                    throw IOException("Archive entry exceeds size limit (${entry.name})")
                                }
                                if (totalBytes > maxTotalBytes) {
                                    throw IOException("Archive exceeds uncompressed size limit ($maxTotalBytes bytes)")
                                }
                                bos.write(buffer, 0, read)
                                read = zis.read(buffer)
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
            return extracted
        } catch (t: Throwable) {
            extracted.asReversed().forEach { it.delete() }
            createdDirs.asReversed().forEach { it.delete() }
            throw t
        }
    }

    private fun selectPlayableOrAllFiles(files: List<File>): List<File> {
        val playable = files.filter { file ->
            val ext = file.name.substringAfterLast('.', "")
            isKnownStoryExtension(ext)
        }
        return playable.ifEmpty { files }
    }

    @Throws(IOException::class)
    private fun copyStreamAtomically(input: InputStream, destFile: File) {
        val parent = destFile.parentFile ?: throw IOException("Destination has no parent directory")
        if (!parent.exists() && !parent.mkdirs()) {
            throw IOException("Failed to create parent directory: ${parent.absolutePath}")
        }
        val tempFile = File.createTempFile(".stage_", ".part", parent)
        try {
            BufferedOutputStream(FileOutputStream(tempFile), COPY_BUFFER_SIZE).use { output ->
                BufferedInputStream(input, COPY_BUFFER_SIZE).use { buffered ->
                    buffered.copyTo(output, COPY_BUFFER_SIZE)
                }
                output.flush()
            }
            if (!tempFile.renameTo(destFile)) {
                BufferedOutputStream(FileOutputStream(destFile), COPY_BUFFER_SIZE).use { output ->
                    BufferedInputStream(FileInputStream(tempFile), COPY_BUFFER_SIZE).use { buffered ->
                        buffered.copyTo(output, COPY_BUFFER_SIZE)
                    }
                    output.flush()
                }
                tempFile.delete()
            }
        } catch (e: Exception) {
            tempFile.delete()
            throw e
        }
    }

    private fun ensureSubdir(parent: File, relative: String): File {
        val dir = File(parent, relative)
        if (!dir.exists() && !dir.mkdirs()) {
            throw IOException("Could not create subdirectory: ${dir.absolutePath}")
        }
        return dir
    }
}
