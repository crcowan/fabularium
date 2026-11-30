package com.luxlunae.fabularium.storage

import com.luxlunae.glk.GLKConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class FabulariumStorageManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun sanitizeFileName_stripsTraversalAndUnsafeCharacters() {
        assertEquals("zork1.z5", FabulariumStorageManager.sanitizeFileName("../../games/zork1.z5"))
        assertEquals("story.ulx", FabulariumStorageManager.sanitizeFileName("C:\\Downloads\\story.ulx"))
        assertEquals("hidden", FabulariumStorageManager.sanitizeFileName("...hidden"))
        assertEquals("unnamed", FabulariumStorageManager.sanitizeFileName(".."))
        assertEquals("unnamed", FabulariumStorageManager.sanitizeFileName("   "))
        assertEquals("my_file.glksave", FabulariumStorageManager.sanitizeFileName("my:file.glksave"))
    }

    @Test
    fun resolveSaveFileName_normalizesExtensions() {
        assertEquals("slot1.glksave", FabulariumStorageManager.resolveSaveFileName("slot1", ".glksave"))
        assertEquals("slot1.glksave", FabulariumStorageManager.resolveSaveFileName("slot1.tmp", ".glksave"))
        assertEquals("slot1.GLKSAVE", FabulariumStorageManager.resolveSaveFileName("slot1.GLKSAVE", ".glksave"))
        assertEquals("transcript.txt", FabulariumStorageManager.resolveSaveFileName("transcript", ".txt"))
    }

    @Test
    fun resolveUniqueFile_avoidsClobberingExistingFiles() {
        val dir = tempFolder.newFolder("games")
        val first = FabulariumStorageManager.resolveUniqueFile(dir, "anchorhead.z8")
        assertTrue(first.createNewFile())
        val second = FabulariumStorageManager.resolveUniqueFile(dir, "anchorhead.z8")
        assertTrue(second.createNewFile())
        val third = FabulariumStorageManager.resolveUniqueFile(dir, "anchorhead.z8")

        assertEquals("anchorhead.z8", first.name)
        assertEquals("anchorhead_1.z8", second.name)
        assertEquals("anchorhead_2.z8", third.name)
    }

    @Test(expected = IOException::class)
    fun ensureChildInsideDir_blocksPathEscape() {
        val dir = tempFolder.newFolder("gamedata")
        FabulariumStorageManager.ensureChildInsideDir(dir, "../outside.glksave")
    }

    @Test
    fun extractZipSafely_extractsNestedFiles() {
        val dest = tempFolder.newFolder("unzipped")
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("subfolder/game.z5"))
            zos.write("story-bytes".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("readme.txt"))
            zos.write("hello".toByteArray())
            zos.closeEntry()
        }

        val extracted = FabulariumStorageManager.extractZipSafely(
            ByteArrayInputStream(baos.toByteArray()),
            dest
        )

        assertEquals(2, extracted.size)
        val gameFile = File(dest, "subfolder/game.z5")
        assertTrue(gameFile.exists())
        assertEquals("story-bytes", gameFile.readText())
    }

    @Test(expected = IOException::class)
    fun extractZipSafely_blocksZipSlipAttack() {
        val dest = tempFolder.newFolder("unzipped_sec")
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("../../evil.txt"))
            zos.write("bad".toByteArray())
            zos.closeEntry()
        }

        FabulariumStorageManager.extractZipSafely(
            ByteArrayInputStream(baos.toByteArray()),
            dest
        )
    }

    @Test
    fun stagedSaveLifecycle_listRenameFindSlotDelete() {
        val saveDir = tempFolder.newFolder("ZCODE-87-12345")
        assertEquals("1.glksave", FabulariumStorageManager.findNextFreeSaveSlot(saveDir, ".glksave"))

        val slot1 = File(saveDir, "1.glksave").apply { writeText("save1") }
        assertEquals("2.glksave", FabulariumStorageManager.findNextFreeSaveSlot(saveDir, ".glksave"))

        val listed = FabulariumStorageManager.listStagedFiles(saveDir, GLKConstants.fileusage_SavedGame)
        assertEquals(1, listed.size)
        assertEquals("1", listed[0].nameWithoutExtension)

        val renamed = FabulariumStorageManager.renameStagedFile(slot1, "checkpoint_alpha", ".glksave")
        assertNotNull(renamed)
        assertFalse(slot1.exists())
        assertTrue(renamed!!.exists())
        assertEquals("checkpoint_alpha.glksave", renamed.name)

        // Attempting invalid / empty rename fails cleanly
        assertNull(FabulariumStorageManager.renameStagedFile(renamed, "...", ".glksave"))

        assertTrue(FabulariumStorageManager.deleteStagedFile(renamed))
        assertFalse(renamed.exists())
    }

    @Test
    fun extractZipSafely_enforcesSizeCapAndCleansPartialFiles() {
        val dest = tempFolder.newFolder("unzipped_bomb")
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("first_ok.txt"))
            zos.write("abcde".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("too_big.bin"))
            zos.write(ByteArray(1024) { 0x41 })
            zos.closeEntry()
        }

        var failed = false
        try {
            FabulariumStorageManager.extractZipSafely(
                zipInput = ByteArrayInputStream(baos.toByteArray()),
                destinationDir = dest,
                maxEntries = 10,
                maxTotalBytes = 200L,
                maxEntryBytes = 200L
            )
        } catch (_: IOException) {
            failed = true
        }

        assertTrue(failed)
        assertFalse(File(dest, "first_ok.txt").exists())
        assertFalse(File(dest, "too_big.bin").exists())
    }

    @Test(expected = IOException::class)
    fun extractZipSafely_enforcesMaxEntryCount() {
        val dest = tempFolder.newFolder("unzipped_many")
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            repeat(5) { idx ->
                zos.putNextEntry(ZipEntry("f$idx.txt"))
                zos.write("x".toByteArray())
                zos.closeEntry()
            }
        }

        FabulariumStorageManager.extractZipSafely(
            zipInput = ByteArrayInputStream(baos.toByteArray()),
            destinationDir = dest,
            maxEntries = 3,
            maxTotalBytes = 10_000L,
            maxEntryBytes = 10_000L
        )
    }
}
