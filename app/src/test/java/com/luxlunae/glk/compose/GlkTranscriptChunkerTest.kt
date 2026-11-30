package com.luxlunae.glk.compose

import com.luxlunae.glk.GLKConstants
import com.luxlunae.glk.repository.GlkStyledRun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlkTranscriptChunkerTest {

    private val defaultBlack = 0xFF000000.toInt()

    @Test
    fun chunkRuns_splitsMultiLineRunIntoCompactBlocksWithoutAlteringText() {
        val tenLines = (1..10).joinToString(separator = "\n", postfix = "\n") { "Line $it" }
        val runs = listOf(GlkStyledRun(text = tenLines, textColor = defaultBlack, isHorizontalRule = true))

        val chunks = GlkTranscriptChunker.chunkRuns(runs)
        assertTrue("Expected multi-line run to split into >= 3 blocks, got ${chunks.size}", chunks.size >= 3)

        // Only the very first fragment should carry the horizontal rule
        val hrCount = chunks.flatten().count { it.isHorizontalRule }
        assertEquals(1, hrCount)
        assertTrue(chunks.first().first().isHorizontalRule)

        // Each LazyColumn item implicitly breaks onto the next row, so joining non-final chunks with "\n" matches original
        val reconstructed = chunks.joinToString(separator = "\n") { chunk ->
            chunk.joinToString(separator = "") { it.text }
        }
        assertEquals(tenLines, reconstructed)
    }

    @Test
    fun chunkRuns_breaksAtParagraphBlankLinesAndPreservesInlineStyles() {
        val runs = listOf(
            GlkStyledRun(
                text = "West of House\n",
                styleId = GLKConstants.style_Subheader,
                textColor = defaultBlack,
                isBold = true
            ),
            GlkStyledRun(text = "You see a ", textColor = defaultBlack),
            GlkStyledRun(text = "small mailbox", textColor = defaultBlack, isBold = true),
            GlkStyledRun(text = " here.\n\n", textColor = defaultBlack),
            GlkStyledRun(text = "open mailbox\n", styleId = GLKConstants.style_Input, textColor = defaultBlack),
            GlkStyledRun(text = "Opening the small mailbox reveals a leaflet.\n\n>", textColor = defaultBlack)
        )

        val chunks = GlkTranscriptChunker.chunkRuns(runs)
        assertTrue("Expected paragraph breaks to split turns into multiple blocks", chunks.size >= 3)

        // Inline bold run remains grouped with its sentence
        val mailboxChunk = chunks.first { chunk -> chunk.any { it.text.contains("small mailbox") } }
        assertTrue(mailboxChunk.any { it.text == "You see a " })
        assertTrue(mailboxChunk.any { it.text == "small mailbox" && it.isBold })

        val original = runs.joinToString(separator = "") { it.text }
        val reconstructed = chunks.joinToString(separator = "\n") { chunk ->
            chunk.joinToString(separator = "") { it.text }
        }
        assertEquals(original, reconstructed)
    }

    @Test
    fun chunkRuns_handlesLeadingBlankLinesWithoutEmptyChunks() {
        val runs = listOf(
            GlkStyledRun(text = "\n\nWelcome to Jinxter\n\nOn the bus\n>", textColor = defaultBlack)
        )

        val chunks = GlkTranscriptChunker.chunkRuns(runs)
        assertTrue(chunks.isNotEmpty())
        assertTrue(chunks.none { it.isEmpty() })

        val reconstructed = chunks.joinToString(separator = "\n") { chunk ->
            chunk.joinToString(separator = "") { it.text }
        }
        assertEquals("\n\nWelcome to Jinxter\n\nOn the bus\n>", reconstructed)
    }

    @Test
    fun incrementalChunker_matchesBatchChunkRunsAcrossTurnByTurnAppends() {
        val runs = listOf(
            GlkStyledRun(text = "West of House\n", styleId = GLKConstants.style_Subheader, textColor = defaultBlack, isBold = true),
            GlkStyledRun(text = "You are standing in an ", textColor = defaultBlack),
            GlkStyledRun(text = "open field", textColor = defaultBlack, isBold = true),
            GlkStyledRun(text = " west of a white house.\n\n", textColor = defaultBlack),
            GlkStyledRun(text = "> open mailbox\n", styleId = GLKConstants.style_Input, textColor = defaultBlack),
            GlkStyledRun(text = "Opening the small mailbox reveals:\n  A leaflet.\n\n", textColor = defaultBlack),
            GlkStyledRun(text = "> read leaflet\n", styleId = GLKConstants.style_Input, textColor = defaultBlack),
            GlkStyledRun(text = "\"WELCOME TO ZORK!\"\n", textColor = defaultBlack),
            GlkStyledRun(text = ">", textColor = defaultBlack)
        )

        val expected = GlkTranscriptChunker.chunkRuns(runs)
        val incremental = GlkTranscriptChunker.IncrementalChunker()
        val progressive = mutableListOf<GlkStyledRun>()
        var lastChunks: List<List<GlkStyledRun>> = emptyList()

        for (run in runs) {
            progressive.add(run)
            lastChunks = incremental.advance(progressive).second
        }

        assertEquals(expected, lastChunks)
    }
}
