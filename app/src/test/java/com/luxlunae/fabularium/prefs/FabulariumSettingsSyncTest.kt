package com.luxlunae.fabularium.prefs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class FabulariumSettingsSyncTest {

    @Test
    fun encodeAndDecode_roundTripsFullSnapshotWithEmbeddedQuickChips() {
        val chipsJson = QuickCommandChipDefaults.encode(
            listOf(
                QuickCommandChip("look", "LOOK", "look", autoSubmit = true),
                QuickCommandChip("say", "SAY \"HI\"", "say \\\"hi\\\"\n", autoSubmit = false)
            )
        )
        val original = FabulariumSettingsSyncSnapshot(
            updatedAtMs = 1764543210987L,
            textBufFontSizeSp = 18,
            textGridFontSizeSp = 14,
            textBufLeadingMult = 1.45f,
            winBgColor = "sepia",
            syncScreenBackground = false,
            showWindowBorders = true,
            autoResizeImages = false,
            enableGraphics = false,
            enableSounds = false,
            enableHyperlinks = false,
            enableDateTime = false,
            enableTimer = false,
            enableTts = true,
            ttsRate = 1.35f,
            ttsPitch = 0.90f,
            byteOrder = "1",
            defaultCharset = "ISO-8859-1",
            htmlEnableJs = false,
            htmlEnableDomStorage = false,
            htmlEnableZoomControls = false,
            serverUrl = "https://ifarchive.org/indexes/if-archive/games/",
            useBuiltinKeyboard = false,
            glideTypingEnabled = false,
            showCommandHistory = false,
            tapWordToInsert = false,
            quickChipsJson = chipsJson
        )

        val encoded = FabulariumSettingsSyncCodec.encode(original)
        val decoded = FabulariumSettingsSyncCodec.decode(encoded)

        assertNotNull(decoded)
        assertEquals(original, decoded)
        assertEquals(
            QuickCommandChipDefaults.decode(chipsJson),
            QuickCommandChipDefaults.decode(decoded!!.quickChipsJson)
        )
    }

    @Test
    fun decode_clampsOutOfBoundsNumericPreferences() {
        val raw = """
            {
              "updatedAtMs": 42,
              "textBufFontSizeSp": 200,
              "textGridFontSizeSp": 2,
              "textBufLeadingMult": "9.0",
              "ttsRate": 10.0,
              "ttsPitch": 0.01
            }
        """.trimIndent()

        val decoded = FabulariumSettingsSyncCodec.decode(raw)
        assertNotNull(decoded)
        decoded!!
        assertEquals(42L, decoded.updatedAtMs)
        assertEquals(48, decoded.textBufFontSizeSp)
        assertEquals(8, decoded.textGridFontSizeSp)
        assertEquals(2.5f, decoded.textBufLeadingMult, 0.001f)
        assertEquals(4.0f, decoded.ttsRate, 0.001f)
        assertEquals(0.25f, decoded.ttsPitch, 0.001f)
    }

    @Test
    fun decode_returnsNullForBlankMalformedOrMissingTimestamp() {
        assertNull(FabulariumSettingsSyncCodec.decode(null))
        assertNull(FabulariumSettingsSyncCodec.decode("   "))
        assertNull(FabulariumSettingsSyncCodec.decode("{"))
        assertNull(FabulariumSettingsSyncCodec.decode("{\"textBufFontSizeSp\":16}"))
        assertNull(FabulariumSettingsSyncCodec.decode("{\"updatedAtMs\":1} trailing"))
    }
}
