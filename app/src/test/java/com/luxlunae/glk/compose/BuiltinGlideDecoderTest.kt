package com.luxlunae.glk.compose

import com.luxlunae.fabularium.play.GueMapDocument
import com.luxlunae.fabularium.play.GueMapRoom
import com.luxlunae.glk.repository.GlkGridLine
import com.luxlunae.glk.repository.GlkGridRun
import com.luxlunae.glk.repository.GlkPadding
import com.luxlunae.glk.repository.GlkStyledRun
import com.luxlunae.glk.repository.GlkWindowNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BuiltinGlideDecoderTest {

    private fun synthesizeGlidePath(
        word: String,
        samplesPerSegment: Int = 6,
        jitterX: Float = 0f,
        jitterY: Float = 0f
    ): List<GlidePoint> {
        val anchors = word.map { BuiltinGlideDecoder.KEY_POS.getValue(it) }
        val points = ArrayList<GlidePoint>(anchors.size * samplesPerSegment)
        var stepIdx = 0
        for (i in 0 until anchors.size - 1) {
            val a = anchors[i]
            val b = anchors[i + 1]
            val startS = if (i == 0) 0 else 1
            for (s in startS..samplesPerSegment) {
                val t = s.toFloat() / samplesPerSegment.toFloat()
                val sign = if (stepIdx % 2 == 0) 1f else -1f
                val envelope = if (i == 0 && s == 0 || i == anchors.size - 2 && s == samplesPerSegment) 0.35f else 1f
                points.add(
                    GlidePoint(
                        x = a.x + (b.x - a.x) * t + sign * jitterX * envelope,
                        y = a.y + (b.y - a.y) * t - sign * jitterY * envelope
                    )
                )
                stepIdx++
            }
        }
        return points
    }

    @Test
    fun decode_recognizesCommonInteractiveFictionCommandsAndWords() {
        val expectedWords = listOf(
            "look",
            "open",
            "mailbox",
            "examine",
            "north",
            "south",
            "east",
            "west",
            "go",
            "take",
            "read"
        )
        for (word in expectedWords) {
            val cleanCandidates = BuiltinGlideDecoder.decode(
                points = synthesizeGlidePath(word),
                maxResults = 3
            )
            assertTrue(
                "Expected '$word' in top-3 clean decode results, got $cleanCandidates",
                cleanCandidates.contains(word)
            )
            assertEquals(
                "Expected '$word' as #1 clean candidate, got $cleanCandidates",
                word,
                cleanCandidates.first()
            )

            val noisyCandidates = BuiltinGlideDecoder.decode(
                points = synthesizeGlidePath(word, jitterX = 0.22f, jitterY = 0.16f),
                maxResults = 3
            )
            assertTrue(
                "Expected '$word' in noisy top-3 decode results, got $noisyCandidates",
                noisyCandidates.contains(word)
            )
        }
    }

    @Test
    fun decode_respectsStoryVocabularyBoostAndCustomNouns() {
        val customWord = "frobozz"
        val customPath = synthesizeGlidePath(customWord, jitterX = 0.14f, jitterY = 0.10f)

        val withoutStoryVocab = BuiltinGlideDecoder.decode(
            points = customPath,
            dynamicWords = emptySet(),
            maxResults = 3
        )
        assertTrue(
            "Did not expect invented word '$customWord' without dynamic vocabulary, got $withoutStoryVocab",
            !withoutStoryVocab.contains(customWord)
        )

        val statusGrid = GlkWindowNode.TextGrid(
            windowId = 1,
            widthPx = 800,
            heightPx = 80,
            cols = 40,
            rows = 1,
            cursorCol = 0,
            cursorRow = 0,
            backgroundColor = 0,
            padding = GlkPadding(),
            lines = listOf(
                GlkGridLine(
                    rowIndex = 0,
                    runs = listOf(
                        GlkGridRun(
                            text = "Frobozz Vault   Score: 10",
                            textColor = 0,
                            backgroundColor = 0,
                            isBold = false,
                            isItalic = false,
                            isReverse = false
                        )
                    )
                )
            ),
            hyperlinks = emptyMap(),
            lineRequested = false,
            charRequested = false,
            mouseRequested = false,
            hyperlinkRequested = false,
            isUnicodeInput = false,
            lineEventGeneration = 0,
            pendingInitialLine = "",
            revision = 1L
        )
        val storyBuffer = GlkWindowNode.TextBuffer(
            windowId = 2,
            widthPx = 800,
            heightPx = 600,
            colsGlk = 80,
            rowsGlk = 24,
            backgroundColor = 0,
            padding = GlkPadding(),
            runs = listOf(
                GlkStyledRun(
                    text = "A glowing cyclops blocks the brass grate.",
                    styleId = 0,
                    textColor = 0
                )
            ),
            hasShownHtml = false,
            isInHtmlMode = false,
            showCompletedInput = true,
            lineRequested = true,
            charRequested = false,
            hyperlinkRequested = false,
            lineEventGeneration = 1,
            pendingInitialLine = "",
            isUnicodeInput = true,
            customLineTerminators = emptyList(),
            clearGeneration = 0L,
            revision = 1L
        )
        val mapDoc = GueMapDocument(
            name = "Zork",
            rooms = listOf(GueMapRoom(col = 0, row = 3, name = "Flood\nControl Dam"))
        )

        val extracted = StoryVocabularyExtractor.extract(
            windowsById = mapOf(1 to statusGrid, 2 to storyBuffer),
            mapDoc = mapDoc,
            commandHistory = listOf("xyzzy")
        )
        assertTrue(extracted.contains("frobozz"))
        assertTrue(extracted.contains("cyclops"))
        assertTrue(extracted.contains("xyzzy"))
        assertTrue(extracted.contains("flood"))
        assertTrue(extracted.contains("dam"))

        val withStoryVocab = BuiltinGlideDecoder.decode(
            points = customPath,
            dynamicWords = extracted,
            maxResults = 3
        )
        assertTrue(
            "Expected custom story noun '$customWord' in top-3 results, got $withStoryVocab",
            withStoryVocab.contains(customWord)
        )

        for (storyCmd in listOf("cyclops", "xyzzy")) {
            val storyResults = BuiltinGlideDecoder.decode(
                points = synthesizeGlidePath(storyCmd, jitterX = 0.14f, jitterY = 0.10f),
                dynamicWords = extracted,
                maxResults = 3
            )
            assertTrue(
                "Expected '$storyCmd' in top-3 results with story vocab, got $storyResults",
                storyResults.contains(storyCmd)
            )
        }
    }

    @Test
    fun decode_handlesDegenerateAndBoundedInputsCleanly() {
        assertEquals(emptyList<String>(), BuiltinGlideDecoder.decode(emptyList()))
        assertEquals(
            emptyList<String>(),
            BuiltinGlideDecoder.decode(listOf(GlidePoint(1f, 1f)))
        )
        assertEquals(
            emptyList<String>(),
            BuiltinGlideDecoder.decode(synthesizeGlidePath("look"), maxResults = 0)
        )
        assertEquals(
            emptyList<String>(),
            BuiltinGlideDecoder.decode(listOf(GlidePoint(-50f, -50f), GlidePoint(50f, 50f)))
        )
        val singleResult = BuiltinGlideDecoder.decode(synthesizeGlidePath("open"), maxResults = 1)
        assertEquals(1, singleResult.size)
        assertEquals("open", singleResult.first())
    }

    @Test
    fun decode_usesBuiltInGameDictionaryReturnsUpToFiveAlternativesAndContextualHints() {
        val gameDict = GameBuiltInDictionary(
            words = setOf("rezrov", "lamp", "brass", "mailbox"),
            zcodeTruncKeys = setOf("gnusto", "photog"),
            zcodeTruncLen = 6
        )
        val vocabCtx = StoryVocabularyContext(
            builtInDict = gameDict,
            liveScreenWords = setOf("the", "small", "brass", "lamp", "photograph"),
            precedingWord = "take"
        )

        // Exact Z-code spell stem not in English lexicon ("gnusto") promotes cleanly from zcodeTruncKeys
        val gnustoRes = BuiltinGlideDecoder.decode(
            points = synthesizeGlidePath("gnusto", jitterX = 0.10f, jitterY = 0.08f),
            vocabContext = vocabCtx,
            maxResults = 5
        )
        assertTrue("Expected Z-code spell 'gnusto' in candidates, got $gnustoRes", gnustoRes.contains("gnusto"))

        // Explicit game dictionary fantasy spell ("rezrov") ranks cleanly
        val rezrovRes = BuiltinGlideDecoder.decode(
            points = synthesizeGlidePath("rezrov", jitterX = 0.10f, jitterY = 0.08f),
            vocabContext = vocabCtx,
            maxResults = 5
        )
        assertTrue("Expected game dict word 'rezrov' in candidates, got $rezrovRes", rezrovRes.contains("rezrov"))

        // Multiple alternative candidates returned for ambiguous short path ("mail" / "make" / "mailbox")
        val altRes = BuiltinGlideDecoder.decode(
            points = synthesizeGlidePath("mail", jitterX = 0.15f, jitterY = 0.12f),
            vocabContext = vocabCtx,
            maxResults = 5
        )
        assertTrue("Expected multiple candidate alternatives, got $altRes", altRes.size >= 2)

        // Contextual hints after transitive verb ("take") surface game-verified visible nouns, not stopwords
        val hints = BuiltinGlideDecoder.buildContextualHints(vocabCtx, maxHints = 6)
        assertTrue(hints.contains("brass"))
        assertTrue(hints.contains("lamp"))
        assertTrue(hints.contains("photograph"))
        assertTrue(!hints.contains("the"))
        assertTrue(!hints.contains("take"))
    }

    @Test
    fun decode_doubleLetterDwellDistinguishesOffFromOf() {
        val oPos = BuiltinGlideDecoder.KEY_POS.getValue('o')
        val fPos = BuiltinGlideDecoder.KEY_POS.getValue('f')

        // Brisk swipe o -> f (~84ms total, zero pause on 'f')
        val briskPath = (0..6).map { idx ->
            val t = idx / 6f
            GlidePoint(
                x = oPos.x + (fPos.x - oPos.x) * t,
                y = oPos.y + (fPos.y - oPos.y) * t,
                timestampMs = 1000L + idx * 12L
            )
        }
        val briskResult = BuiltinGlideDecoder.decode(
            points = briskPath,
            vocabContext = StoryVocabularyContext(),
            maxResults = 5
        )
        assertEquals("Expected brisk o->f swipe to pick 'of' first, got $briskResult", "of", briskResult.first())

        // Intentional dwell at 'f' (+160ms pause after arriving at 'f')
        val dwellPath = briskPath + GlidePoint(
            x = fPos.x,
            y = fPos.y,
            timestampMs = briskPath.last().timestampMs + 160L
        )
        val dwellResult = BuiltinGlideDecoder.decode(
            points = dwellPath,
            vocabContext = StoryVocabularyContext(),
            maxResults = 5
        )
        assertEquals("Expected dwell o->f swipe to promote 'off' first, got $dwellResult", "off", dwellResult.first())
        assertTrue("Expected 'of' retained as clickable alternative in $dwellResult", dwellResult.contains("of"))
    }

    @Test
    fun suggestPrefixCompletions_andSessionBigramsPrioritizeGameContext() {
        val history = listOf("wave rod", "wave rod", "open mailbox")
        val bigrams = StoryVocabularyExtractor.extractCommandBigrams(history)
        assertTrue((bigrams["wave"]?.get("rod") ?: 0) >= 4)

        val ctxAfterOpen = StoryVocabularyContext(
            builtInDict = GameBuiltInDictionary(words = setOf("mailbox", "leaflet")),
            liveScreenWords = setOf("small", "mailbox", "leaflet"),
            commandBigrams = bigrams,
            precedingWord = "open"
        )
        val mailCompletions = BuiltinGlideDecoder.suggestPrefixCompletions("ma", ctxAfterOpen, maxResults = 5)
        assertEquals(
            "Expected game+screen noun 'mailbox' first for 'ma' after 'open', got $mailCompletions",
            "mailbox",
            mailCompletions.first()
        )

        val ctxAfterWave = ctxAfterOpen.copy(precedingWord = "wave")
        val rodCompletions = BuiltinGlideDecoder.suggestPrefixCompletions("ro", ctxAfterWave, maxResults = 5)
        assertEquals(
            "Expected bigram noun 'rod' first for 'ro' after 'wave', got $rodCompletions",
            "rod",
            rodCompletions.first()
        )

        val idleHints = BuiltinGlideDecoder.buildContextualHints(ctxAfterWave, maxHints = 6)
        assertEquals(
            "Expected session bigram 'rod' first in idle hints after 'wave', got $idleHints",
            "rod",
            idleHints.first()
        )
    }
}
