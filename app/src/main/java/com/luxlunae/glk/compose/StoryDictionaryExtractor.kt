package com.luxlunae.glk.compose

import java.io.File
import java.io.RandomAccessFile
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

/**
 * Vocabulary parsed directly from the story binary (e.g., Z-machine dictionary table, TADS 2 `VOC`
 * resources, or TADS 3 `dictionary2` image objects) in pure Kotlin without touching native terps.
 *
 * For Z-machine formats whose dictionary truncates entries at [zcodeTruncLen] characters (`6` in
 * V1–V3, `9` in V4–V8), [zcodeTruncKeys] lets [matchesWord] recognize longer English or story
 * words (such as `"mailbox"` matching Zork V3's `"mailbo"` stem) without polluting candidate
 * chips with chopped stems.
 */
data class GameBuiltInDictionary(
    val words: Set<String> = emptySet(),
    val zcodeTruncKeys: Set<String> = emptySet(),
    val zcodeTruncLen: Int = 0
) {
    fun matchesWord(lowercaseWord: String): Boolean {
        if (words.contains(lowercaseWord)) return true
        if (zcodeTruncLen in 6..9 && lowercaseWord.length >= zcodeTruncLen) {
            return zcodeTruncKeys.contains(lowercaseWord.substring(0, zcodeTruncLen))
        }
        return false
    }

    val isEmpty: Boolean
        get() = words.isEmpty() && zcodeTruncKeys.isEmpty()
}

/**
 * Combined vocabulary and parser context supplied to [BuiltinGlideDecoder].
 */
data class StoryVocabularyContext(
    val builtInDict: GameBuiltInDictionary = GameBuiltInDictionary(),
    val liveScreenWords: Set<String> = emptySet(),
    val commandBigrams: Map<String, Map<String, Int>> = emptyMap(),
    val precedingWord: String = ""
) {
    val knownWordCount: Int
        get() = builtInDict.words.size + liveScreenWords.size
}

/**
 * Extracts built-in parser dictionaries from compiled IF story binaries (Z-machine V1–V8, Blorb
 * `ZCOD`, TADS 2 `.gam`/`.t2`, and TADS 3 `.t3`) using bounded pure-Kotlin readers.
 */
internal object StoryDictionaryExtractor {

    private const val MAX_STORY_READ_BYTES = 32 * 1024 * 1024
    private const val MAX_ZCODE_BYTES = 16 * 1024 * 1024
    private const val MAX_DICT_WORDS = 12000
    private val WORD_REGEX = Regex("[a-z]{2,20}")

    private val Z_DEFAULT_A0 = "abcdefghijklmnopqrstuvwxyz"
    private val Z_DEFAULT_A1 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    private val Z_DEFAULT_A2_V1 = " 0123456789.,!?_#'\"/\\<-:()"
    private val Z_DEFAULT_A2_V2_PLUS = " \n0123456789.,!?_#'\"/\\-:()"

    private val TADS2_FILE_HDR = "TADS2 bin\n\r\u001A\u0000".toByteArray(Charsets.US_ASCII)
    private val TADS2_VERSIONS = listOf(
        "v2.2.0\u0000".toByteArray(Charsets.US_ASCII),
        "v2.0.0\u0000".toByteArray(Charsets.US_ASCII),
        "v2.0.1\u0000".toByteArray(Charsets.US_ASCII)
    )
    private val TADS3_SIG = "T3-image\r\n\u001A".toByteArray(Charsets.US_ASCII)

    fun extractFromFile(filePath: String): GameBuiltInDictionary {
        if (filePath.isBlank()) return GameBuiltInDictionary()
        val file = File(filePath)
        if (!file.isFile || !file.canRead()) return GameBuiltInDictionary()
        val fileLen = file.length()
        if (fileLen < 32L || fileLen > MAX_STORY_READ_BYTES) return GameBuiltInDictionary()

        return runCatching {
            val head = ByteArray(min(fileLen.toInt(), 32))
            RandomAccessFile(file, "r").use { raf ->
                raf.readFully(head)
            }
            when {
                isBlorbHeader(head) -> {
                    val bytes = file.readBytes()
                    val zcode = extractBlorbZCode(bytes) ?: return@runCatching GameBuiltInDictionary()
                    extractZCodeDictionary(zcode)
                }
                startsWithBytes(head, TADS2_FILE_HDR) -> {
                    extractTads2Dictionary(file.readBytes())
                }
                startsWithBytes(head, TADS3_SIG) -> {
                    extractTads3Dictionary(file.readBytes())
                }
                looksLikeZCodeHeader(head, fileLen.toInt()) -> {
                    if (fileLen > MAX_ZCODE_BYTES) return@runCatching GameBuiltInDictionary()
                    extractZCodeDictionary(file.readBytes())
                }
                else -> GameBuiltInDictionary()
            }
        }.getOrDefault(GameBuiltInDictionary())
    }

    internal fun extractBlorbZCode(bytes: ByteArray): ByteArray? {
        if (!isBlorbHeader(bytes)) return null
        var pos = 12
        while (pos + 8 <= bytes.size) {
            val tag = asciiTag(bytes, pos)
            val len = readUInt32BE(bytes, pos + 4)
            val payloadStart = pos + 8
            if (len < 0 || payloadStart + len > bytes.size) break
            if (tag == "ZCOD") {
                return bytes.copyOfRange(payloadStart, payloadStart + len.toInt())
            }
            val padded = (len + 1L) and 1L.inv()
            pos = (payloadStart + padded).toInt()
        }
        return null
    }

    internal fun extractZCodeDictionary(bytes: ByteArray): GameBuiltInDictionary {
        if (bytes.size < 64) return GameBuiltInDictionary()
        val version = bytes[0].toInt() and 0xFF
        if (version !in 1..8) return GameBuiltInDictionary()

        val dictAddr = readUInt16BE(bytes, 8)
        if (dictAddr <= 0 || dictAddr + 4 > bytes.size) return GameBuiltInDictionary()

        val sepCount = bytes[dictAddr].toInt() and 0xFF
        val headerBase = dictAddr + 1 + sepCount
        if (headerBase + 3 > bytes.size) return GameBuiltInDictionary()

        val entryLen = bytes[headerBase].toInt() and 0xFF
        val wordCount = if (version <= 3) 2 else 3
        val encodedByteLen = wordCount * 2
        if (entryLen < encodedByteLen) return GameBuiltInDictionary()

        val rawEntryCount = readInt16BE(bytes, headerBase + 1)
        val entryCount = abs(rawEntryCount).coerceAtMost(MAX_DICT_WORDS)
        val entriesStart = headerBase + 3
        if (entryCount == 0 || entriesStart + entryLen > bytes.size) {
            return GameBuiltInDictionary()
        }

        val alphabetAddr = if (version >= 5) readUInt16BE(bytes, 0x34) else 0
        val alphabets = loadZAlphabets(bytes, version, alphabetAddr)
        val maxDecodedChars = wordCount * 3

        val exactWords = LinkedHashSet<String>(min(entryCount, 4096))
        val truncKeys = LinkedHashSet<String>(min(entryCount, 4096))

        var cursor = entriesStart
        for (i in 0 until entryCount) {
            if (cursor + encodedByteLen > bytes.size) break
            val decoded = decodeZDictWord(bytes, cursor, wordCount, version, alphabets)
            collectZDictTokens(decoded, maxDecodedChars, exactWords, truncKeys)
            cursor += entryLen
        }

        return GameBuiltInDictionary(
            words = exactWords,
            zcodeTruncKeys = truncKeys,
            zcodeTruncLen = maxDecodedChars
        )
    }

    internal fun extractTads2Dictionary(bytes: ByteArray): GameBuiltInDictionary {
        val minHeader = TADS2_FILE_HDR.size + 7 + 2 + 26
        if (bytes.size < minHeader || !startsWithBytes(bytes, TADS2_FILE_HDR)) {
            return GameBuiltInDictionary()
        }
        val vsnOffset = TADS2_FILE_HDR.size
        if (TADS2_VERSIONS.none { startsWithBytes(bytes, it, vsnOffset) }) {
            return GameBuiltInDictionary()
        }
        val flagsOffset = vsnOffset + 7
        val gameFlags = readUInt16LE(bytes, flagsOffset)
        val encrypted = (gameFlags and 0x08) != 0
        var pos = flagsOffset + 2 + 26

        var xorSeed = 17
        var xorInc = 29
        val words = LinkedHashSet<String>(1024)

        while (pos < bytes.size) {
            val nameLen = bytes[pos].toInt() and 0xFF
            val ptrOffset = pos + 1 + nameLen
            if (ptrOffset + 4 > bytes.size) break
            val name = String(bytes, pos + 1, nameLen, Charsets.US_ASCII)
            val endPos = readUInt32LE(bytes, ptrOffset).toInt()
            val payloadStart = ptrOffset + 4
            if (name == "\$EOF") break
            if (endPos < payloadStart || endPos > bytes.size) break

            when (name) {
                "XSI" -> if (endPos - payloadStart >= 2) {
                    xorSeed = bytes[payloadStart].toInt() and 0xFF
                    xorInc = bytes[payloadStart + 1].toInt() and 0xFF
                }
                "VOC" -> {
                    var p = payloadStart
                    while (p + 10 <= endPos && words.size < MAX_DICT_WORDS) {
                        val len1 = readUInt16LE(bytes, p)
                        val len2 = readUInt16LE(bytes, p + 2)
                        val textLen = len1 + len2
                        val textStart = p + 10
                        if (len1 < 0 || len2 < 0 || textStart + textLen > endPos) break
                        if (textLen > 0) {
                            val decoded = ByteArray(textLen)
                            var s = xorSeed
                            for (i in 0 until textLen) {
                                val b = bytes[textStart + i].toInt() and 0xFF
                                decoded[i] = (if (encrypted) (b xor (s and 0xFF)) else b).toByte()
                                if (encrypted) s += xorInc
                            }
                            if (len1 > 0) {
                                extractAlphabeticTokens(
                                    String(decoded, 0, len1, Charsets.ISO_8859_1),
                                    words
                                )
                            }
                            if (len2 > 0) {
                                extractAlphabeticTokens(
                                    String(decoded, len1, len2, Charsets.ISO_8859_1),
                                    words
                                )
                            }
                        }
                        p = textStart + textLen
                    }
                }
            }
            pos = endPos
        }

        return GameBuiltInDictionary(words = words)
    }

    internal fun extractTads3Dictionary(bytes: ByteArray): GameBuiltInDictionary {
        val headerLen = TADS3_SIG.size + 2 + 32 + 24
        if (bytes.size < headerLen || !startsWithBytes(bytes, TADS3_SIG)) {
            return GameBuiltInDictionary()
        }
        val ver = readUInt16LE(bytes, TADS3_SIG.size)
        if (ver > 1) return GameBuiltInDictionary()

        var dictMetaIdx = -1
        val words = LinkedHashSet<String>(1024)
        var pos = headerLen

        while (pos + 10 <= bytes.size) {
            val tag = asciiTag(bytes, pos)
            val blockSize = readUInt32LE(bytes, pos + 4)
            val payloadStart = pos + 10
            if (blockSize < 0 || payloadStart + blockSize > bytes.size) break
            val payloadEnd = (payloadStart + blockSize).toInt()
            if (tag == "EOF ") break

            when (tag) {
                "MCLD" -> {
                    if (payloadStart + 2 <= payloadEnd) {
                        val count = readUInt16LE(bytes, payloadStart)
                        var mp = payloadStart + 2
                        for (idx in 0 until count) {
                            if (mp + 3 > payloadEnd) break
                            val recSize = readUInt16LE(bytes, mp)
                            if (recSize < 3 || mp + recSize > payloadEnd) break
                            val nameLen = bytes[mp + 2].toInt() and 0xFF
                            if (mp + 3 + nameLen <= payloadEnd) {
                                val name = String(bytes, mp + 3, nameLen, Charsets.UTF_8)
                                if (name.startsWith("dictionary")) {
                                    dictMetaIdx = idx
                                }
                            }
                            mp += recSize
                        }
                    }
                }
                "OBJS" -> {
                    if (dictMetaIdx >= 0 && payloadStart + 6 <= payloadEnd) {
                        val objCount = readUInt16LE(bytes, payloadStart)
                        val metaIdx = readUInt16LE(bytes, payloadStart + 2)
                        val flags = readUInt16LE(bytes, payloadStart + 4)
                        if (metaIdx == dictMetaIdx) {
                            val largeObjs = (flags and 1) != 0
                            val hdrSize = if (largeObjs) 8 else 6
                            var op = payloadStart + 6
                            for (o in 0 until objCount) {
                                if (op + hdrSize > payloadEnd || words.size >= MAX_DICT_WORDS) break
                                val objSize = if (largeObjs) {
                                    readUInt32LE(bytes, op + 4).toInt()
                                } else {
                                    readUInt16LE(bytes, op + 4)
                                }
                                val dataStart = op + hdrSize
                                val dataEnd = dataStart + objSize
                                if (objSize < 0 || dataEnd > payloadEnd) break
                                parseTads3DictObject(bytes, dataStart, dataEnd, words)
                                op = dataEnd
                            }
                        }
                    }
                }
            }
            pos = payloadEnd
        }

        return GameBuiltInDictionary(words = words)
    }

    private fun parseTads3DictObject(
        bytes: ByteArray,
        start: Int,
        end: Int,
        dest: MutableSet<String>
    ) {
        // 4 bytes comparator object ID + 2 bytes entry count.
        if (start + 6 > end) return
        val entryCount = readUInt16LE(bytes, start + 4)
        var p = start + 6
        val buf = ByteArray(256)
        for (i in 0 until entryCount) {
            if (p >= end || dest.size >= MAX_DICT_WORDS) break
            val keyLen = bytes[p++].toInt() and 0xFF
            if (p + keyLen + 2 > end) break
            for (k in 0 until keyLen) {
                buf[k] = ((bytes[p + k].toInt() and 0xFF) xor 0xBD).toByte()
            }
            extractAlphabeticTokens(String(buf, 0, keyLen, Charsets.UTF_8), dest)
            p += keyLen
            val itemCount = readUInt16LE(bytes, p)
            val skipBytes = itemCount.toLong() * 6L
            p += 2
            if (skipBytes < 0 || p + skipBytes > end) break
            p += skipBytes.toInt()
        }
    }

    private fun loadZAlphabets(bytes: ByteArray, version: Int, alphabetAddr: Int): Array<CharArray> {
        val defaultA2 = if (version == 1) Z_DEFAULT_A2_V1 else Z_DEFAULT_A2_V2_PLUS
        if (alphabetAddr <= 0 || alphabetAddr + 78 > bytes.size) {
            return arrayOf(Z_DEFAULT_A0.toCharArray(), Z_DEFAULT_A1.toCharArray(), defaultA2.toCharArray())
        }
        return Array(3) { set ->
            CharArray(26) { idx ->
                if (version > 1 && set == 2 && idx == 1) {
                    '\n'
                } else {
                    val code = bytes[alphabetAddr + set * 26 + idx].toInt() and 0xFF
                    zsciiToChar(code)
                }
            }
        }
    }

    private fun decodeZDictWord(
        bytes: ByteArray,
        offset: Int,
        wordCount: Int,
        version: Int,
        alphabets: Array<CharArray>
    ): String {
        val zchars = IntArray(wordCount * 3)
        var zCount = 0
        for (w in 0 until wordCount) {
            val packed = readUInt16BE(bytes, offset + w * 2)
            zchars[zCount++] = (packed ushr 10) and 0x1F
            zchars[zCount++] = (packed ushr 5) and 0x1F
            zchars[zCount++] = packed and 0x1F
            if ((packed and 0x8000) != 0) break
        }

        val sb = StringBuilder(zCount)
        var lockedAlphabet = 0
        var currentAlphabet = 0
        var i = 0
        while (i < zCount) {
            val zc = zchars[i++]
            when {
                zc == 0 -> {
                    sb.append(' ')
                    currentAlphabet = lockedAlphabet
                }
                version <= 2 && zc == 1 -> {
                    // Abbreviations never appear in valid dictionary words; skip synonym index safely.
                    if (i < zCount) i++
                    currentAlphabet = lockedAlphabet
                }
                version <= 2 && (zc == 2 || zc == 3) -> {
                    currentAlphabet = (currentAlphabet + (zc - 1)) % 3
                }
                version <= 2 && (zc == 4 || zc == 5) -> {
                    lockedAlphabet = (currentAlphabet + (zc - 3)) % 3
                    currentAlphabet = lockedAlphabet
                }
                version >= 3 && zc in 1..3 -> {
                    if (i < zCount) i++
                    currentAlphabet = lockedAlphabet
                }
                version >= 3 && zc == 4 -> {
                    currentAlphabet = 1
                }
                version >= 3 && zc == 5 -> {
                    currentAlphabet = 2
                }
                zc == 6 && currentAlphabet == 2 -> {
                    if (i + 1 < zCount) {
                        val hi = zchars[i++]
                        val lo = zchars[i++]
                        val zscii = (hi shl 5) or lo
                        val mapped = zsciiToChar(zscii)
                        if (mapped != '\u0000') sb.append(mapped)
                    }
                    currentAlphabet = lockedAlphabet
                }
                zc in 6..31 -> {
                    val idx = zc - 6
                    if (idx < 26) {
                        sb.append(alphabets[currentAlphabet][idx])
                    }
                    currentAlphabet = lockedAlphabet
                }
                else -> currentAlphabet = lockedAlphabet
            }
        }
        return sb.toString()
    }

    private fun collectZDictTokens(
        decoded: String,
        maxDecodedChars: Int,
        exactWords: MutableSet<String>,
        truncKeys: MutableSet<String>
    ) {
        if (decoded.isBlank()) return
        val lower = decoded.lowercase(Locale.US)
        for (match in WORD_REGEX.findAll(lower)) {
            val token = match.value
            if (token.length >= maxDecodedChars) {
                truncKeys.add(token)
            } else {
                exactWords.add(token)
            }
        }
    }

    private fun extractAlphabeticTokens(text: String, dest: MutableSet<String>) {
        if (text.isBlank()) return
        val lower = text.lowercase(Locale.US)
        for (match in WORD_REGEX.findAll(lower)) {
            if (dest.size >= MAX_DICT_WORDS) return
            dest.add(match.value)
        }
    }

    private fun zsciiToChar(code: Int): Char = when (code) {
        in 32..126 -> code.toChar()
        13 -> '\n'
        else -> '\u0000'
    }

    private fun isBlorbHeader(bytes: ByteArray): Boolean {
        return bytes.size >= 12 &&
            asciiTag(bytes, 0) == "FORM" &&
            asciiTag(bytes, 8) == "IFRS"
    }

    private fun looksLikeZCodeHeader(head: ByteArray, fileSize: Int): Boolean {
        if (head.size < 32 || fileSize < 64) return false
        val version = head[0].toInt() and 0xFF
        if (version !in 1..8) return false
        val dictAddr = readUInt16BE(head, 8)
        return dictAddr in 64 until min(fileSize, 65536)
    }

    private fun startsWithBytes(haystack: ByteArray, prefix: ByteArray, offset: Int = 0): Boolean {
        if (offset + prefix.size > haystack.size) return false
        for (i in prefix.indices) {
            if (haystack[offset + i] != prefix[i]) return false
        }
        return true
    }

    private fun asciiTag(bytes: ByteArray, offset: Int): String =
        String(bytes, offset, 4, Charsets.US_ASCII)

    private fun readUInt16BE(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)

    private fun readInt16BE(bytes: ByteArray, offset: Int): Int =
        readUInt16BE(bytes, offset).toShort().toInt()

    private fun readUInt32BE(bytes: ByteArray, offset: Int): Long =
        ((bytes[offset].toLong() and 0xFF) shl 24) or
            ((bytes[offset + 1].toLong() and 0xFF) shl 16) or
            ((bytes[offset + 2].toLong() and 0xFF) shl 8) or
            (bytes[offset + 3].toLong() and 0xFF)

    private fun readUInt16LE(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)

    private fun readUInt32LE(bytes: ByteArray, offset: Int): Long =
        (bytes[offset].toLong() and 0xFF) or
            ((bytes[offset + 1].toLong() and 0xFF) shl 8) or
            ((bytes[offset + 2].toLong() and 0xFF) shl 16) or
            ((bytes[offset + 3].toLong() and 0xFF) shl 24)
}
