package com.luxlunae.glk.compose

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream

class StoryDictionaryExtractorTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    private fun encodeZWordV3(word: String): ByteArray {
        val zchars = IntArray(6) { 5 }
        val a0 = "abcdefghijklmnopqrstuvwxyz"
        var count = 0
        for (ch in word.lowercase()) {
            if (count >= 6) break
            val idx = a0.indexOf(ch)
            if (idx >= 0) {
                zchars[count++] = idx + 6
            }
        }
        val w0 = (zchars[0] shl 10) or (zchars[1] shl 5) or zchars[2]
        val w1 = 0x8000 or (zchars[3] shl 10) or (zchars[4] shl 5) or zchars[5]
        return byteArrayOf(
            ((w0 ushr 8) and 0xFF).toByte(), (w0 and 0xFF).toByte(),
            ((w1 ushr 8) and 0xFF).toByte(), (w1 and 0xFF).toByte()
        )
    }

    private fun buildMinimalZCodeV3(words: List<String>): ByteArray {
        val headerSize = 64
        val sepCount = 3
        val entryLen = 7 // 4 encoded bytes + 3 metadata bytes
        val totalLen = headerSize + 1 + sepCount + 3 + words.size * entryLen
        val out = ByteArray(totalLen)
        out[0] = 3 // Z-machine version 3
        out[8] = ((headerSize ushr 8) and 0xFF).toByte()
        out[9] = (headerSize and 0xFF).toByte()

        var pos = headerSize
        out[pos++] = sepCount.toByte()
        out[pos++] = '.'.code.toByte()
        out[pos++] = ','.code.toByte()
        out[pos++] = '"'.code.toByte()
        out[pos++] = entryLen.toByte()
        out[pos++] = ((words.size ushr 8) and 0xFF).toByte()
        out[pos++] = (words.size and 0xFF).toByte()
        for (w in words) {
            val enc = encodeZWordV3(w)
            System.arraycopy(enc, 0, out, pos, 4)
            pos += entryLen
        }
        return out
    }

    @Test
    fun extractZCodeDictionary_decodesV3WordsAndTruncatedPrefixMatching() {
        val zcode = buildMinimalZCodeV3(listOf("lamp", "xyzzy", "mailbo", "gnusto"))
        val dict = StoryDictionaryExtractor.extractZCodeDictionary(zcode)

        assertTrue(dict.words.contains("lamp"))
        assertTrue(dict.words.contains("xyzzy"))
        // 6-char V3 stems stay out of raw words unless checked via prefix/promotion, avoiding chopped "mailbo" pills.
        assertFalse(dict.words.contains("mailbo"))
        assertTrue(dict.matchesWord("lamp"))
        assertTrue(dict.matchesWord("xyzzy"))
        assertTrue(dict.matchesWord("mailbox"))
    }

    @Test
    fun extractFromFile_unwrapsBlorbZCodeChunk() {
        val zcode = buildMinimalZCodeV3(listOf("frotz", "sword", "cyclop"))
        val paddedZcodeSize = (zcode.size + 1) and 1.inv()
        val formPayloadLen = 4 + 8 + paddedZcodeSize

        val baos = ByteArrayOutputStream()
        fun writeTag(tag: String) = baos.write(tag.toByteArray(Charsets.US_ASCII))
        fun writeU32BE(v: Int) {
            baos.write((v ushr 24) and 0xFF)
            baos.write((v ushr 16) and 0xFF)
            baos.write((v ushr 8) and 0xFF)
            baos.write(v and 0xFF)
        }

        writeTag("FORM")
        writeU32BE(formPayloadLen)
        writeTag("IFRS")
        writeTag("ZCOD")
        writeU32BE(zcode.size)
        baos.write(zcode)
        if (zcode.size % 2 != 0) baos.write(0)

        val blorbFile = tempFolder.newFile("zork_sample.zblorb")
        blorbFile.writeBytes(baos.toByteArray())

        val dict = StoryDictionaryExtractor.extractFromFile(blorbFile.absolutePath)
        assertTrue(dict.matchesWord("frotz"))
        assertTrue(dict.matchesWord("sword"))
        assertTrue(dict.matchesWord("cyclops"))
    }

    @Test
    fun extractTads2Dictionary_decodesEncryptedVocBlock() {
        val baos = ByteArrayOutputStream()
        fun writeU16LE(v: Int) {
            baos.write(v and 0xFF)
            baos.write((v ushr 8) and 0xFF)
        }
        fun writeU32LE(v: Int) {
            baos.write(v and 0xFF)
            baos.write((v ushr 8) and 0xFF)
            baos.write((v ushr 16) and 0xFF)
            baos.write((v ushr 24) and 0xFF)
        }

        baos.write("TADS2 bin\n\r\u001A\u0000".toByteArray(Charsets.US_ASCII))
        baos.write("v2.2.0\u0000".toByteArray(Charsets.US_ASCII))
        writeU16LE(0x08) // FIOFCRYPT enabled
        baos.write(ByteArray(26)) // compilation timestamp

        // Build encrypted VOC block with two entries ("brass", "lantern" compound, "troll")
        val vocabEntries = listOf("brass" to "lantern", "troll" to "")
        val vocPayload = ByteArrayOutputStream()
        val seed = 17
        val inc = 29
        for ((w1, w2) in vocabEntries) {
            val b1 = w1.toByteArray(Charsets.ISO_8859_1)
            val b2 = w2.toByteArray(Charsets.ISO_8859_1)
            vocPayload.write(b1.size and 0xFF); vocPayload.write((b1.size ushr 8) and 0xFF)
            vocPayload.write(b2.size and 0xFF); vocPayload.write((b2.size ushr 8) and 0xFF)
            vocPayload.write(byteArrayOf(3, 0, 1, 0, 0, 0)) // prop, obj, flags
            val combined = b1 + b2
            var s = seed
            for (chByte in combined) {
                vocPayload.write((chByte.toInt() and 0xFF) xor (s and 0xFF))
                s += inc
            }
        }

        val payloadBytes = vocPayload.toByteArray()
        val vocHeaderStart = baos.size()
        val endPos = vocHeaderStart + 1 + 3 + 4 + payloadBytes.size
        baos.write(3)
        baos.write("VOC".toByteArray(Charsets.US_ASCII))
        writeU32LE(endPos)
        baos.write(payloadBytes)

        val eofBytes = "\$EOF".toByteArray(Charsets.US_ASCII)
        baos.write(eofBytes.size)
        baos.write(eofBytes)
        writeU32LE(baos.size() + 4)

        val gamFile = tempFolder.newFile("sample.gam")
        gamFile.writeBytes(baos.toByteArray())

        val dict = StoryDictionaryExtractor.extractFromFile(gamFile.absolutePath)
        assertTrue(dict.matchesWord("brass"))
        assertTrue(dict.matchesWord("lantern"))
        assertTrue(dict.matchesWord("troll"))
    }

    @Test
    fun extractTads3Dictionary_decodesXorObfuscatedDictionary2Block() {
        val baos = ByteArrayOutputStream()
        fun writeU16LE(v: Int) {
            baos.write(v and 0xFF)
            baos.write((v ushr 8) and 0xFF)
        }
        fun writeU32LE(v: Int) {
            baos.write(v and 0xFF)
            baos.write((v ushr 8) and 0xFF)
            baos.write((v ushr 16) and 0xFF)
            baos.write((v ushr 24) and 0xFF)
        }

        baos.write("T3-image\r\n\u001A".toByteArray(Charsets.US_ASCII))
        writeU16LE(1) // version 1
        baos.write(ByteArray(32)) // reserved
        baos.write(ByteArray(24)) // timestamp

        // MCLD block with 2 entries: index 0 = "tads-object", index 1 = "dictionary2"
        val mcld = ByteArrayOutputStream()
        mcld.write(2); mcld.write(0) // count = 2
        for (name in listOf("tads-object", "dictionary2")) {
            val nb = name.toByteArray(Charsets.UTF_8)
            val recSize = 2 + 1 + nb.size + 4
            mcld.write(recSize and 0xFF); mcld.write((recSize ushr 8) and 0xFF)
            mcld.write(nb.size and 0xFF)
            mcld.write(nb)
            mcld.write(byteArrayOf(0, 0, 0, 0)) // prop_cnt=0, prop_len=0
        }
        val mcldBytes = mcld.toByteArray()
        baos.write("MCLD".toByteArray(Charsets.US_ASCII))
        writeU32LE(mcldBytes.size)
        writeU16LE(0)
        baos.write(mcldBytes)

        // OBJS block for metaIdx=1 containing one dictionary2 object with XOR-0xBD words
        val dictObjData = ByteArrayOutputStream()
        dictObjData.write(byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte())) // comparator
        val t3Words = listOf("chalice", "trophy", "elvish")
        dictObjData.write(t3Words.size and 0xFF); dictObjData.write((t3Words.size ushr 8) and 0xFF)
        for (w in t3Words) {
            val wb = w.toByteArray(Charsets.UTF_8)
            dictObjData.write(wb.size and 0xFF)
            for (b in wb) {
                dictObjData.write((b.toInt() and 0xFF) xor 0xBD)
            }
            dictObjData.write(byteArrayOf(1, 0)) // item_cnt = 1
            dictObjData.write(byteArrayOf(1, 0, 0, 0, 2, 0)) // 6 bytes obj + prop
        }
        val objPayload = dictObjData.toByteArray()
        val objsBlock = ByteArrayOutputStream()
        objsBlock.write(byteArrayOf(1, 0)) // objCount = 1
        objsBlock.write(byteArrayOf(1, 0)) // metaIdx = 1 (dictionary2)
        objsBlock.write(byteArrayOf(0, 0)) // flags = 0 (16-bit size)
        objsBlock.write(byteArrayOf(10, 0, 0, 0)) // obj_id = 10
        objsBlock.write(objPayload.size and 0xFF); objsBlock.write((objPayload.size ushr 8) and 0xFF)
        objsBlock.write(objPayload)

        val objsBytes = objsBlock.toByteArray()
        baos.write("OBJS".toByteArray(Charsets.US_ASCII))
        writeU32LE(objsBytes.size)
        writeU16LE(0)
        baos.write(objsBytes)

        baos.write("EOF ".toByteArray(Charsets.US_ASCII))
        writeU32LE(0)
        writeU16LE(0)

        val t3File = tempFolder.newFile("sample.t3")
        t3File.writeBytes(baos.toByteArray())

        val dict = StoryDictionaryExtractor.extractFromFile(t3File.absolutePath)
        assertTrue(dict.matchesWord("chalice"))
        assertTrue(dict.matchesWord("trophy"))
        assertTrue(dict.matchesWord("elvish"))
    }

    @Test
    fun extractFromFile_handlesMissingOrCorruptFilesSafely() {
        assertTrue(StoryDictionaryExtractor.extractFromFile("").isEmpty)
        assertTrue(StoryDictionaryExtractor.extractFromFile("Z:/nonexistent/path/game.z5").isEmpty)
        val garbage = tempFolder.newFile("broken.ulx")
        garbage.writeBytes(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8))
        assertTrue(StoryDictionaryExtractor.extractFromFile(garbage.absolutePath).isEmpty)
    }
}
