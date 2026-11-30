package com.luxlunae.fabularium.play

import com.luxlunae.fabularium.storage.FabulariumStorageManager
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.File
import java.io.StringReader
import java.util.Locale

enum class GameDocCategory(val label: String) {
    MANUAL("Manual"),
    MAP("Map"),
    HINTS("Hints"),
    WALKTHROUGH("Walkthrough"),
    DOCS("Doc"),
    COLLECTION("Collection Doc")
}

data class LocalGameDoc(
    val filePath: String,
    val displayName: String,
    val relativePath: String,
    val category: GameDocCategory,
    val sizeBytes: Long,
    val isGameSpecific: Boolean
)

data class IfdbResourceLink(
    val url: String,
    val title: String,
    val description: String = "",
    val format: String = "",
    val category: GameDocCategory = GameDocCategory.DOCS,
    val isIfArchive: Boolean = false,
    val compression: String = "",
    val compressedPrimary: String = "",
    val cachedLocalPath: String? = null
)

data class GameIfdbExtras(
    val tuid: String = "",
    val ifdbUrl: String = "",
    val playTimeMinutes: Int? = null,
    val coverArtDescription: String = "",
    val tags: List<String> = emptyList(),
    val resources: List<IfdbResourceLink> = emptyList()
) {
    val isEmpty: Boolean
        get() = tuid.isBlank() &&
            ifdbUrl.isBlank() &&
            playTimeMinutes == null &&
            coverArtDescription.isBlank() &&
            tags.isEmpty() &&
            resources.isEmpty()
}

object HtmlEntityDecoder {
    private val NAMED = mapOf(
        "amp" to "&",
        "lt" to "<",
        "gt" to ">",
        "quot" to "\"",
        "apos" to "'",
        "nbsp" to " ",
        "ndash" to "\u2013",
        "mdash" to "\u2014",
        "lsquo" to "\u2018",
        "rsquo" to "\u2019",
        "ldquo" to "\u201C",
        "rdquo" to "\u201D",
        "hellip" to "\u2026",
        "copy" to "\u00A9"
    )
    private val ENTITY_REGEX = Regex("&(#x[0-9a-fA-F]+|#[0-9]+|[a-zA-Z]+);")

    @JvmStatic
    fun decode(raw: String): String {
        if (!raw.contains('&')) return raw
        return ENTITY_REGEX.replace(raw) { m ->
            val token = m.groupValues[1]
            when {
                token.startsWith("#x", ignoreCase = true) -> {
                    val code = token.substring(2).toIntOrNull(16)
                    if (code != null && code in 1..0x10FFFF) String(Character.toChars(code)) else m.value
                }
                token.startsWith("#") -> {
                    val code = token.substring(1).toIntOrNull()
                    if (code != null && code in 1..0x10FFFF) String(Character.toChars(code)) else m.value
                }
                else -> NAMED[token.lowercase(Locale.ROOT)] ?: m.value
            }
        }
    }
}

object IfdbXmlExtrasParser {

    fun parse(xml: String?): GameIfdbExtras {
        if (xml.isNullOrBlank()) return GameIfdbExtras()
        return try {
            val db = SecureXmlParserFactory.newSecureDocumentBuilder()
            val doc = db.parse(InputSource(StringReader(xml)))
            val ifdbList = doc.getElementsByTagName("ifdb")
            if (ifdbList.length == 0) return GameIfdbExtras()
            val ifdbElem = ifdbList.item(0) as? Element ?: return GameIfdbExtras()

            val tuid = directChildText(ifdbElem, "tuid")
            val ifdbUrl = directChildText(ifdbElem, "link")
            val playTimeMinutes = directChildText(ifdbElem, "playTimeInMinutes").toIntOrNull()?.takeIf { it > 0 }
            val coverArtDesc = firstElementByTag(ifdbElem, "coverart")
                ?.let { HtmlEntityDecoder.decode(directChildText(it, "coverArtDescription")) }
                .orEmpty()

            val tags = mutableListOf<String>()
            val seenTags = mutableSetOf<String>()
            val tagsContainer = firstElementByTag(ifdbElem, "tags")
            if (tagsContainer != null) {
                val tagNodes = tagsContainer.childNodes
                for (i in 0 until tagNodes.length) {
                    val tagElem = tagNodes.item(i) as? Element ?: continue
                    if (!tagElem.tagName.equals("tag", ignoreCase = true)) continue
                    val name = HtmlEntityDecoder.decode(directChildText(tagElem, "name").trim())
                    if (name.isNotEmpty() && seenTags.add(name.lowercase(Locale.ROOT))) {
                        tags.add(name)
                        if (tags.size >= 14) break
                    }
                }
            }

            val resources = mutableListOf<IfdbResourceLink>()
            val seenUrls = mutableSetOf<String>()
            val linksContainer = firstElementByTag(ifdbElem, "downloads")
                ?.let { firstElementByTag(it, "links") }
            if (linksContainer != null) {
                val linkNodes = linksContainer.childNodes
                for (i in 0 until linkNodes.length) {
                    val linkElem = linkNodes.item(i) as? Element ?: continue
                    if (!linkElem.tagName.equals("link", ignoreCase = true)) continue
                    if (firstElementByTag(linkElem, "isGame") != null) continue
                    val rawUrl = directChildText(linkElem, "url").trim()
                    if (rawUrl.isBlank() || !seenUrls.add(rawUrl)) continue
                    val title = HtmlEntityDecoder.decode(directChildText(linkElem, "title").trim())
                    val desc = HtmlEntityDecoder.decode(directChildText(linkElem, "desc").trim())
                    val format = directChildText(linkElem, "format").trim()
                    val compression = directChildText(linkElem, "compression").trim()
                    val compressedPrimary = directChildText(linkElem, "compressedPrimary").trim()
                    val playOnlineUrl = directChildText(linkElem, "playOnlineUrl").trim()
                    if (playOnlineUrl.isNotBlank() &&
                        playOnlineUrl == rawUrl &&
                        title.contains("play online", ignoreCase = true)
                    ) {
                        continue
                    }

                    val resolvedTitle = title.ifBlank {
                        rawUrl.substringAfterLast('/').substringBefore('?').ifBlank { "Resource" }
                    }
                    val category = classifyDocCategory(
                        nameOrTitle = resolvedTitle,
                        extraContext = "$desc $compressedPrimary",
                        fallbackContext = rawUrl
                    )
                    val isArchive = rawUrl.contains("ifarchive.org", ignoreCase = true)
                    resources.add(
                        IfdbResourceLink(
                            url = rawUrl,
                            title = resolvedTitle,
                            description = desc,
                            format = format,
                            category = category,
                            isIfArchive = isArchive,
                            compression = compression,
                            compressedPrimary = compressedPrimary
                        )
                    )
                }
            }

            GameIfdbExtras(
                tuid = tuid,
                ifdbUrl = ifdbUrl,
                playTimeMinutes = playTimeMinutes,
                coverArtDescription = coverArtDesc,
                tags = tags,
                resources = resources
            )
        } catch (_: Exception) {
            GameIfdbExtras()
        }
    }

    private fun firstElementByTag(parent: Element, tagName: String): Element? {
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType == Node.ELEMENT_NODE && node is Element && node.tagName == tagName) {
                return node
            }
        }
        return null
    }

    private fun directChildText(parent: Element, tagName: String): String {
        return firstElementByTag(parent, tagName)?.textContent?.trim().orEmpty()
    }
}

internal fun classifyDocCategory(
    nameOrTitle: String,
    extraContext: String = "",
    fallbackContext: String = ""
): GameDocCategory {
    val primary = classifyDocCategoryText("$nameOrTitle $extraContext")
    return if (primary != GameDocCategory.DOCS || fallbackContext.isBlank()) {
        primary
    } else {
        classifyDocCategoryText(fallbackContext)
    }
}

private fun classifyDocCategoryText(text: String): GameDocCategory {
    val combined = text.lowercase(Locale.ROOT)
    return when {
        "invisiclue" in combined || "hint" in combined || "clue" in combined -> GameDocCategory.HINTS
        "walkthrough" in combined || "solution" in combined || combined.endsWith(".sol") -> GameDocCategory.WALKTHROUGH
        combined.endsWith(".gmp") || ".gmp" in combined || "guemap" in combined ||
            "map" in combined || "feelie" in combined -> GameDocCategory.MAP
        "manual" in combined || "novella" in combined || "booklet" in combined ||
            "guide" in combined || "instruction" in combined || "reference" in combined -> GameDocCategory.MANUAL
        else -> GameDocCategory.DOCS
    }
}

object LocalGameDocsScanner {

    private val DOC_DIR_NAMES = setOf(
        "doc", "docs", "documentation",
        "manual", "manuals",
        "map", "maps",
        "hint", "hints", "invisiclues",
        "feelies", "feelie",
        "walkthrough", "walkthroughs", "solution", "solutions",
        "extras", "info"
    )

    private val DIRECT_COMPANION_EXTENSIONS = setOf(
        "pdf", "txt", "md", "rtf", "png", "jpg", "jpeg", "gif", "webp", "gmp"
    )

    private val SUBDIR_DOC_EXTENSIONS = DIRECT_COMPANION_EXTENSIONS + setOf("html", "htm")

    private val IGNORED_EXTENSIONS = setOf(
        "glksave", "sav", "scr", "rec", "glkdata", "db", "zip"
    )

    private val TITLE_STOP_WORDS = setOf(
        "the", "and", "for", "with", "from", "into", "that", "this",
        "story", "game", "part", "infocom", "release", "edition", "masterpieces"
    )

    data class CachedCompanionFile(
        val file: File,
        val canonicalPath: String,
        val relativePath: String,
        val isDirectSibling: Boolean
    )

    data class ParentDirSnapshot(
        val files: List<CachedCompanionFile>
    )

    fun scanForGame(storyFilePath: String, gameTitle: String, gameDataDir: File?): List<LocalGameDoc> =
        scanForGame(storyFilePath, gameTitle, listOfNotNull(gameDataDir), parentCache = null)

    fun scanForGame(
        storyFilePath: String,
        gameTitle: String,
        gameDataDirs: List<File>,
        parentCache: MutableMap<String, ParentDirSnapshot>? = null
    ): List<LocalGameDoc> {
        val seenPaths = mutableSetOf<String>()
        val results = mutableListOf<LocalGameDoc>()
        val tokens = buildMatchTokens(storyFilePath, gameTitle)

        // 1. Offline-cached docs and imported .gmp maps saved inside GameData/<ifid>/{docs,maps}/
        for (gameDataDir in gameDataDirs) {
            for (subName in listOf("docs", "maps")) {
                val subDir = File(gameDataDir, subName)
                if (subDir.isDirectory) {
                    collectFromDir(
                        root = subDir,
                        dir = subDir,
                        depth = 0,
                        maxDepth = 3,
                        allowedExtensions = SUBDIR_DOC_EXTENSIONS,
                        forceGameSpecific = true,
                        tokens = tokens,
                        seenPaths = seenPaths,
                        out = results
                    )
                }
            }
        }

        // 2. Companion files and DOCS/ folders alongside the imported story file (indexed once per folder when parentCache is provided)
        val storyFile = File(storyFilePath)
        val parentDir = storyFile.parentFile
        if (parentDir != null && parentDir.isDirectory) {
            val snapshot = if (parentCache != null) {
                val key = parentDir.canonicalPathOrAbs()
                parentCache[key] ?: buildParentDirSnapshot(parentDir).also { parentCache[key] = it }
            } else {
                buildParentDirSnapshot(parentDir)
            }
            val storyCanonical = storyFile.canonicalPathOrAbs()
            for (item in snapshot.files) {
                if (item.isDirectSibling && item.canonicalPath == storyCanonical) continue
                if (!seenPaths.add(item.canonicalPath)) continue

                val isSpecific = matchesTokens(
                    if (item.isDirectSibling) item.file.nameWithoutExtension else item.relativePath,
                    tokens
                )
                val rawCategory = classifyDocCategory(item.file.name, item.relativePath)
                val category = if (!isSpecific && rawCategory == GameDocCategory.DOCS) {
                    GameDocCategory.COLLECTION
                } else {
                    rawCategory
                }

                results.add(
                    LocalGameDoc(
                        displayName = item.file.name,
                        relativePath = item.relativePath,
                        filePath = item.file.absolutePath,
                        sizeBytes = item.file.length(),
                        category = category,
                        isGameSpecific = isSpecific
                    )
                )
            }
        }

        return results.sortedWith(
            compareByDescending<LocalGameDoc> { it.isGameSpecific }
                .thenBy { it.category.ordinal }
                .thenBy { it.relativePath.lowercase(Locale.ROOT) }
        )
    }

    private fun buildParentDirSnapshot(parentDir: File): ParentDirSnapshot {
        val collected = mutableListOf<CachedCompanionFile>()
        val seen = mutableSetOf<String>()
        val siblings = parentDir.listFiles() ?: emptyArray()
        for (entry in siblings) {
            if (entry.name.startsWith(".")) continue
            if (entry.isFile) {
                if (entry.name.equals("cover.png", ignoreCase = true)) continue
                val ext = entry.extension.lowercase(Locale.ROOT)
                if (ext in IGNORED_EXTENSIONS || FabulariumStorageManager.isKnownStoryExtension(ext)) continue
                if (ext in DIRECT_COMPANION_EXTENSIONS) {
                    val canonical = entry.canonicalPathOrAbs()
                    if (seen.add(canonical)) {
                        val rel = runCatching { entry.toRelativeString(parentDir).replace('\\', '/') }
                            .getOrDefault(entry.name)
                        collected.add(
                            CachedCompanionFile(
                                file = entry,
                                canonicalPath = canonical,
                                relativePath = rel,
                                isDirectSibling = true
                            )
                        )
                    }
                }
            } else if (entry.isDirectory && isDocSubdirectory(entry.name)) {
                collectParentSubdir(
                    root = parentDir,
                    dir = entry,
                    depth = 0,
                    maxDepth = 3,
                    allowedExtensions = SUBDIR_DOC_EXTENSIONS,
                    seenPaths = seen,
                    out = collected
                )
            }
        }
        return ParentDirSnapshot(collected)
    }

    private fun collectParentSubdir(
        root: File,
        dir: File,
        depth: Int,
        maxDepth: Int,
        allowedExtensions: Set<String>,
        seenPaths: MutableSet<String>,
        out: MutableList<CachedCompanionFile>
    ) {
        if (depth > maxDepth) return
        val children = dir.listFiles() ?: return
        for (child in children) {
            if (child.name.startsWith(".")) continue
            if (child.isDirectory) {
                collectParentSubdir(root, child, depth + 1, maxDepth, allowedExtensions, seenPaths, out)
            } else if (child.isFile) {
                val ext = child.extension.lowercase(Locale.ROOT)
                if (ext in allowedExtensions && !child.name.equals("cover.png", ignoreCase = true)) {
                    val canonical = child.canonicalPathOrAbs()
                    if (seenPaths.add(canonical)) {
                        val rel = runCatching { child.toRelativeString(root).replace('\\', '/') }
                            .getOrDefault(child.name)
                        out.add(
                            CachedCompanionFile(
                                file = child,
                                canonicalPath = canonical,
                                relativePath = rel,
                                isDirectSibling = false
                            )
                        )
                    }
                }
            }
        }
    }

    private fun collectFromDir(
        root: File,
        dir: File,
        depth: Int,
        maxDepth: Int,
        allowedExtensions: Set<String>,
        forceGameSpecific: Boolean,
        tokens: Set<String>,
        seenPaths: MutableSet<String>,
        out: MutableList<LocalGameDoc>
    ) {
        if (depth > maxDepth) return
        val children = dir.listFiles() ?: return
        for (child in children) {
            if (child.name.startsWith(".")) continue
            if (child.isDirectory) {
                collectFromDir(root, child, depth + 1, maxDepth, allowedExtensions, forceGameSpecific, tokens, seenPaths, out)
            } else if (child.isFile) {
                val ext = child.extension.lowercase(Locale.ROOT)
                if (ext in allowedExtensions && !child.name.equals("cover.png", ignoreCase = true)) {
                    addCandidate(root, child, forceGameSpecific, tokens, seenPaths, out)
                }
            }
        }
    }

    private fun addCandidate(
        baseDir: File,
        file: File,
        forceGameSpecific: Boolean,
        tokens: Set<String>,
        seenPaths: MutableSet<String>,
        out: MutableList<LocalGameDoc>
    ) {
        val canonical = file.canonicalPathOrAbs()
        if (!seenPaths.add(canonical)) return

        val rel = runCatching {
            file.toRelativeString(baseDir).replace('\\', '/')
        }.getOrDefault(file.name)

        val isSpecific = forceGameSpecific || matchesTokens(rel, tokens)
        val rawCategory = classifyDocCategory(file.name, rel)
        val category = if (!isSpecific && rawCategory == GameDocCategory.DOCS) {
            GameDocCategory.COLLECTION
        } else {
            rawCategory
        }

        out.add(
            LocalGameDoc(
                filePath = file.absolutePath,
                displayName = file.name,
                relativePath = rel,
                category = category,
                sizeBytes = file.length(),
                isGameSpecific = isSpecific
            )
        )
    }

    private fun isDocSubdirectory(name: String): Boolean {
        val lower = name.lowercase(Locale.ROOT)
        return lower in DOC_DIR_NAMES ||
            lower.startsWith("doc") ||
            lower.startsWith("manual") ||
            lower.startsWith("hint")
    }

    private fun buildMatchTokens(storyFilePath: String, gameTitle: String): Set<String> {
        val raw = "${File(storyFilePath).nameWithoutExtension} $gameTitle"
        return Regex("[a-z0-9]{4,}")
            .findAll(raw.lowercase(Locale.ROOT))
            .map { it.value }
            .filterNot { it in TITLE_STOP_WORDS }
            .toSet()
    }

    private fun matchesTokens(text: String, tokens: Set<String>): Boolean {
        if (tokens.isEmpty()) return false
        val lower = text.lowercase(Locale.ROOT)
        return tokens.any { token -> lower.contains(token) }
    }

    private fun File.canonicalPathOrAbs(): String = runCatching { canonicalPath }.getOrDefault(absolutePath)
}

/**
 * Self-contained pure-Kotlin JSON serializer/parser for [GameIfdbExtras] stored in
 * `GameData/<ifid>/ifdb_extras.json` so unit tests run identically on pure JVM without `org.json`.
 */
object IfdbExtrasJsonCodec {

    fun encode(extras: GameIfdbExtras): String {
        val sb = StringBuilder(512)
        sb.append("{\"tuid\":")
        appendJsonString(sb, extras.tuid)
        sb.append(",\"ifdbUrl\":")
        appendJsonString(sb, extras.ifdbUrl)
        sb.append(",\"playTimeMinutes\":")
        sb.append(extras.playTimeMinutes ?: "null")
        sb.append(",\"coverArtDescription\":")
        appendJsonString(sb, extras.coverArtDescription)
        sb.append(",\"tags\":[")
        extras.tags.forEachIndexed { idx, tag ->
            if (idx > 0) sb.append(',')
            appendJsonString(sb, tag)
        }
        sb.append("],\"resources\":[")
        extras.resources.forEachIndexed { idx, res ->
            if (idx > 0) sb.append(',')
            sb.append("{\"url\":")
            appendJsonString(sb, res.url)
            sb.append(",\"title\":")
            appendJsonString(sb, res.title)
            sb.append(",\"description\":")
            appendJsonString(sb, res.description)
            sb.append(",\"format\":")
            appendJsonString(sb, res.format)
            sb.append(",\"category\":")
            appendJsonString(sb, res.category.name)
            sb.append(",\"isIfArchive\":")
            sb.append(res.isIfArchive)
            sb.append(",\"compression\":")
            appendJsonString(sb, res.compression)
            sb.append(",\"compressedPrimary\":")
            appendJsonString(sb, res.compressedPrimary)
            sb.append('}')
        }
        sb.append("]}")
        return sb.toString()
    }

    fun decode(raw: String?): GameIfdbExtras {
        if (raw.isNullOrBlank()) return GameIfdbExtras()
        return try {
            JsonParser(raw).parseRoot()
        } catch (_: Exception) {
            GameIfdbExtras()
        }
    }

    private fun appendJsonString(sb: StringBuilder, value: String) {
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) {
                    sb.append(String.format(Locale.ROOT, "\\u%04x", ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
        sb.append('"')
    }

    private class JsonParser(private val src: String) {
        private var pos = 0

        fun parseRoot(): GameIfdbExtras {
            skipWs()
            expect('{')
            skipWs()
            var tuid = ""
            var ifdbUrl = ""
            var playTime: Int? = null
            var coverDesc = ""
            var tags: List<String> = emptyList()
            var resources: List<IfdbResourceLink> = emptyList()

            if (peek() != '}') {
                while (true) {
                    skipWs()
                    val key = readString()
                    skipWs()
                    expect(':')
                    skipWs()
                    when (key) {
                        "tuid" -> tuid = readStringOrNull().orEmpty()
                        "ifdbUrl" -> ifdbUrl = readStringOrNull().orEmpty()
                        "playTimeMinutes" -> playTime = readIntOrNull()
                        "coverArtDescription" -> coverDesc = readStringOrNull().orEmpty()
                        "tags" -> tags = readStringArray()
                        "resources" -> resources = readResourceArray()
                        else -> skipValue()
                    }
                    skipWs()
                    when (val ch = peek()) {
                        ',' -> pos++
                        '}' -> {
                            pos++
                            break
                        }
                        else -> throw IllegalArgumentException("Unexpected '$ch' at $pos")
                    }
                }
            } else {
                pos++
            }
            return GameIfdbExtras(
                tuid = tuid,
                ifdbUrl = ifdbUrl,
                playTimeMinutes = playTime,
                coverArtDescription = coverDesc,
                tags = tags,
                resources = resources
            )
        }

        private fun readStringArray(): List<String> {
            expect('[')
            skipWs()
            if (peek() == ']') {
                pos++
                return emptyList()
            }
            val list = mutableListOf<String>()
            while (true) {
                skipWs()
                readStringOrNull()?.takeIf { it.isNotBlank() }?.let { list.add(it) }
                skipWs()
                when (val ch = peek()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> throw IllegalArgumentException("Unexpected '$ch' in array at $pos")
                }
            }
        }

        private fun readResourceArray(): List<IfdbResourceLink> {
            expect('[')
            skipWs()
            if (peek() == ']') {
                pos++
                return emptyList()
            }
            val list = mutableListOf<IfdbResourceLink>()
            while (true) {
                skipWs()
                readResourceObject()?.let { list.add(it) }
                skipWs()
                when (val ch = peek()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> throw IllegalArgumentException("Unexpected '$ch' in resources at $pos")
                }
            }
        }

        private fun readResourceObject(): IfdbResourceLink? {
            expect('{')
            skipWs()
            var url = ""
            var title = ""
            var desc = ""
            var format = ""
            var category = GameDocCategory.DOCS
            var isArchive = false
            var compression = ""
            var compressedPrimary = ""

            if (peek() != '}') {
                while (true) {
                    skipWs()
                    val key = readString()
                    skipWs()
                    expect(':')
                    skipWs()
                    when (key) {
                        "url" -> url = readStringOrNull().orEmpty()
                        "title" -> title = readStringOrNull().orEmpty()
                        "description" -> desc = readStringOrNull().orEmpty()
                        "format" -> format = readStringOrNull().orEmpty()
                        "category" -> {
                            val name = readStringOrNull().orEmpty()
                            category = GameDocCategory.entries.firstOrNull { it.name == name } ?: GameDocCategory.DOCS
                        }
                        "isIfArchive" -> isArchive = readBoolean()
                        "compression" -> compression = readStringOrNull().orEmpty()
                        "compressedPrimary" -> compressedPrimary = readStringOrNull().orEmpty()
                        else -> skipValue()
                    }
                    skipWs()
                    when (val ch = peek()) {
                        ',' -> pos++
                        '}' -> {
                            pos++
                            break
                        }
                        else -> throw IllegalArgumentException("Unexpected '$ch' in resource object at $pos")
                    }
                }
            } else {
                pos++
            }
            if (url.isBlank()) return null
            return IfdbResourceLink(
                url = url,
                title = title.ifBlank { url },
                description = desc,
                format = format,
                category = category,
                isIfArchive = isArchive,
                compression = compression,
                compressedPrimary = compressedPrimary
            )
        }

        private fun readStringOrNull(): String? {
            skipWs()
            if (src.startsWith("null", pos)) {
                pos += 4
                return null
            }
            return readString()
        }

        private fun readIntOrNull(): Int? {
            skipWs()
            if (src.startsWith("null", pos)) {
                pos += 4
                return null
            }
            val start = pos
            if (pos < src.length && src[pos] == '-') pos++
            while (pos < src.length && src[pos] in '0'..'9') pos++
            return src.substring(start, pos).toIntOrNull()
        }

        private fun readBoolean(): Boolean {
            return when {
                src.startsWith("true", pos) -> {
                    pos += 4
                    true
                }
                src.startsWith("false", pos) -> {
                    pos += 5
                    false
                }
                else -> throw IllegalArgumentException("Expected boolean at $pos")
            }
        }

        private fun readString(): String {
            expect('"')
            val out = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                when (ch) {
                    '"' -> return out.toString()
                    '\\' -> {
                        require(pos < src.length) { "Unterminated escape" }
                        when (val esc = src[pos++]) {
                            '"', '\\', '/' -> out.append(esc)
                            'b' -> out.append('\b')
                            'f' -> out.append('\u000C')
                            'n' -> out.append('\n')
                            'r' -> out.append('\r')
                            't' -> out.append('\t')
                            'u' -> {
                                require(pos + 4 <= src.length) { "Bad unicode escape" }
                                out.append(src.substring(pos, pos + 4).toInt(16).toChar())
                                pos += 4
                            }
                            else -> throw IllegalArgumentException("Bad escape \\$esc")
                        }
                    }
                    else -> out.append(ch)
                }
            }
            throw IllegalArgumentException("Unterminated string")
        }

        private fun skipValue() {
            skipWs()
            when (peek()) {
                '"' -> readString()
                '{' -> {
                    pos++
                    skipWs()
                    if (peek() == '}') { pos++; return }
                    while (true) {
                        skipWs(); readString(); skipWs(); expect(':'); skipValue(); skipWs()
                        when (peek()) {
                            ',' -> pos++
                            '}' -> { pos++; return }
                            else -> throw IllegalArgumentException("Malformed skipped object")
                        }
                    }
                }
                '[' -> {
                    pos++
                    skipWs()
                    if (peek() == ']') { pos++; return }
                    while (true) {
                        skipValue(); skipWs()
                        when (peek()) {
                            ',' -> pos++
                            ']' -> { pos++; return }
                            else -> throw IllegalArgumentException("Malformed skipped array")
                        }
                    }
                }
                't', 'f' -> readBoolean()
                'n' -> { require(src.startsWith("null", pos)); pos += 4 }
                else -> while (pos < src.length && src[pos] in "-0123456789.eE+") pos++
            }
        }

        private fun skipWs() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        private fun peek(): Char {
            require(pos < src.length) { "Unexpected EOF" }
            return src[pos]
        }

        private fun expect(expected: Char) {
            val actual = peek()
            require(actual == expected) { "Expected '$expected' at $pos, got '$actual'" }
            pos++
        }
    }
}
