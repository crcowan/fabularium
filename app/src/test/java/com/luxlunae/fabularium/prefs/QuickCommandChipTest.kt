package com.luxlunae.fabularium.prefs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickCommandChipTest {

    @Test
    fun encodeAndDecode_roundTripsCustomChips() {
        val original = listOf(
            QuickCommandChip("look", "LOOK", "look", autoSubmit = true),
            QuickCommandChip("exam", "EXAM", "x ", autoSubmit = false),
            QuickCommandChip("say", "SAY \"HI\"", "say \\\"hi\\\"\n", autoSubmit = false)
        )
        val json = QuickCommandChipDefaults.encode(original)
        val decoded = QuickCommandChipDefaults.decode(json)

        assertEquals(original, decoded)
    }

    @Test
    fun decode_handlesPrettyJsonExtraKeysAndMissingIds() {
        val raw = """
            [
              {
                "autoSubmit": false,
                "extra": [1, 2, {"nested": true}],
                "command": "unlock door with ",
                "label": "UNLOCK"
              }
            ]
        """.trimIndent()
        val decoded = QuickCommandChipDefaults.decode(raw)
        assertEquals(1, decoded.size)
        assertEquals("chip_0_unlock", decoded[0].id)
        assertEquals("UNLOCK", decoded[0].label)
        assertEquals("unlock door with ", decoded[0].command)
        assertEquals(false, decoded[0].autoSubmit)
    }

    @Test
    fun decode_fallsBackToDefaultsOnNullOrInvalidJson() {
        assertEquals(QuickCommandChipDefaults.DEFAULT_CHIPS, QuickCommandChipDefaults.decode(null))
        assertEquals(QuickCommandChipDefaults.DEFAULT_CHIPS, QuickCommandChipDefaults.decode("{not valid"))
        assertEquals(QuickCommandChipDefaults.DEFAULT_CHIPS, QuickCommandChipDefaults.decode("[]"))
    }

    @Test
    fun extractWordAtOffset_handlesPunctuationApostrophesAndBounds() {
        val text = "You see a brass-bound lantern and the wizard's staff."
        assertEquals("lantern", CommandTranscriptInputHelper.extractWordAtOffset(text, 24))
        assertEquals("brass-bound", CommandTranscriptInputHelper.extractWordAtOffset(text, 12))
        assertEquals("wizard's", CommandTranscriptInputHelper.extractWordAtOffset(text, 40))
        // Tapping period immediately after 'staff' or space immediately after 'You' still picks the word
        assertEquals("staff", CommandTranscriptInputHelper.extractWordAtOffset(text, text.length - 1))
        assertEquals("You", CommandTranscriptInputHelper.extractWordAtOffset(text, 3))
        assertNull(CommandTranscriptInputHelper.extractWordAtOffset(text, -1))
        assertNull(CommandTranscriptInputHelper.extractWordAtOffset("a   b", 2))
    }

    @Test
    fun appendWordToDraft_spacesCorrectlyWithoutDoubling() {
        assertEquals("lantern", CommandTranscriptInputHelper.appendWordToDraft("", "lantern"))
        assertEquals("x lantern", CommandTranscriptInputHelper.appendWordToDraft("x", "lantern"))
        assertEquals("x lantern", CommandTranscriptInputHelper.appendWordToDraft("x ", "lantern"))
    }

    @Test
    fun recordHistory_deduplicatesMovesLatestFirstAndCaps() {
        var hist = listOf("look", "n", "inv")
        hist = CommandTranscriptInputHelper.recordHistory(hist, "n", maxEntries = 3)
        assertEquals(listOf("n", "look", "inv"), hist)

        hist = CommandTranscriptInputHelper.recordHistory(hist, "save", maxEntries = 3)
        assertEquals(listOf("save", "n", "look"), hist)
        assertTrue(hist.size <= 3)
    }

    @Test
    fun borderPreference_mapsEnabledToZeroAndDisabledToOne() {
        assertEquals("0", FabulariumSettingsRepository.encodeBorderPreference(true))
        assertEquals("1", FabulariumSettingsRepository.encodeBorderPreference(false))
        assertTrue(FabulariumSettingsRepository.isBorderPreferenceEnabled("0"))
        assertFalse(FabulariumSettingsRepository.isBorderPreferenceEnabled("1"))
        assertTrue(FabulariumSettingsRepository.isBorderPreferenceEnabled("2"))
        assertFalse(FabulariumSettingsRepository.isBorderPreferenceEnabled(null))
    }

    @Test
    fun defaultChips_prioritizeCoreVerbsAndDirectionsAheadOfDiagonals() {
        val labels = QuickCommandChipDefaults.DEFAULT_CHIPS.map { it.label }
        val examIdx = labels.indexOf("EXAM")
        val takeIdx = labels.indexOf("TAKE")
        val undoIdx = labels.indexOf("UNDO")
        val neIdx = labels.indexOf("NE")
        assertTrue(examIdx in 0 until neIdx)
        assertTrue(takeIdx in 0 until neIdx)
        assertTrue(undoIdx in 0 until neIdx)
    }
}
