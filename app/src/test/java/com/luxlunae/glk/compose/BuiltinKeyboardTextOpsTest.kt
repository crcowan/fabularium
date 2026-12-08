package com.luxlunae.glk.compose

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Test

class BuiltinKeyboardTextOpsTest {

    @Test
    fun insertText_insertsAtCursorAndReplacesSelection() {
        val initial = TextFieldValue("open door", TextRange(5))
        val inserted = BuiltinKeyboardTextOps.insertText(initial, "oak ")
        assertEquals("open oak door", inserted.text)
        assertEquals(TextRange(9), inserted.selection)

        val selected = TextFieldValue("open oak door", TextRange(5, 8))
        val replaced = BuiltinKeyboardTextOps.insertText(selected, "brass")
        assertEquals("open brass door", replaced.text)
        assertEquals(TextRange(10), replaced.selection)
    }

    @Test
    fun backspace_deletesBeforeCursorOrDeletesSelectedSpan() {
        val empty = TextFieldValue("", TextRange(0))
        assertEquals(empty, BuiltinKeyboardTextOps.backspace(empty))

        val atStart = TextFieldValue("look", TextRange(0))
        assertEquals(atStart, BuiltinKeyboardTextOps.backspace(atStart))

        val mid = TextFieldValue("opem door", TextRange(4))
        val afterDel = BuiltinKeyboardTextOps.backspace(mid)
        assertEquals("ope door", afterDel.text)
        assertEquals(TextRange(3), afterDel.selection)

        val selected = TextFieldValue("open brass door", TextRange(5, 11))
        val afterSelDel = BuiltinKeyboardTextOps.backspace(selected)
        assertEquals("open door", afterSelDel.text)
        assertEquals(TextRange(5), afterSelDel.selection)
    }

    @Test
    fun insertGlidedWord_insertsWithSmartLeadingSpaceAndReturnsWordRange() {
        val empty = TextFieldValue("", TextRange(0))
        val (afterFirst, firstRange) = BuiltinKeyboardTextOps.insertGlidedWord(empty, "open")
        assertEquals("open", afterFirst.text)
        assertEquals(TextRange(4), afterFirst.selection)
        assertEquals(TextRange(0, 4), firstRange)

        val (afterSecond, secondRange) = BuiltinKeyboardTextOps.insertGlidedWord(afterFirst, "mailbox")
        assertEquals("open mailbox", afterSecond.text)
        assertEquals(TextRange(12), afterSecond.selection)
        assertEquals(TextRange(5, 12), secondRange)

        val trailingSpace = TextFieldValue("open ", TextRange(5))
        val (afterSpace, spaceRange) = BuiltinKeyboardTextOps.insertGlidedWord(trailingSpace, "door")
        assertEquals("open door", afterSpace.text)
        assertEquals(TextRange(9), afterSpace.selection)
        assertEquals(TextRange(5, 9), spaceRange)

        val punctuation = TextFieldValue("say \"", TextRange(5))
        val (afterQuote, quoteRange) = BuiltinKeyboardTextOps.insertGlidedWord(punctuation, "xyzzy")
        assertEquals("say \"xyzzy", afterQuote.text)
        assertEquals(TextRange(10), afterQuote.selection)
        assertEquals(TextRange(5, 10), quoteRange)

        val paren = TextFieldValue("go (", TextRange(4))
        val (afterParen, _) = BuiltinKeyboardTextOps.insertGlidedWord(paren, "north")
        assertEquals("go (north", afterParen.text)

        val hyphen = TextFieldValue("well-", TextRange(5))
        val (afterHyphen, _) = BuiltinKeyboardTextOps.insertGlidedWord(hyphen, "worn")
        assertEquals("well-worn", afterHyphen.text)

        val slash = TextFieldValue("take/", TextRange(5))
        val (afterSlash, _) = BuiltinKeyboardTextOps.insertGlidedWord(slash, "drop")
        assertEquals("take/drop", afterSlash.text)

        val selected = TextFieldValue("open door", TextRange(5, 9))
        val (afterSelected, selRange) = BuiltinKeyboardTextOps.insertGlidedWord(selected, "window")
        assertEquals("open window", afterSelected.text)
        assertEquals(TextRange(11), afterSelected.selection)
        assertEquals(TextRange(5, 11), selRange)
    }

    @Test
    fun replaceRange_swapsShorterAndLongerCandidateWordsAndUpdatesCursor() {
        val current = TextFieldValue("open small mail", TextRange(15))
        val (longer, longerRange) = BuiltinKeyboardTextOps.replaceRange(current, TextRange(11, 15), "mailbox")
        assertEquals("open small mailbox", longer.text)
        assertEquals(TextRange(18), longer.selection)
        assertEquals(TextRange(11, 18), longerRange)

        val midWord = TextFieldValue("open mailbox now", TextRange(12))
        val (shorter, shorterRange) = BuiltinKeyboardTextOps.replaceRange(midWord, TextRange(5, 12), "box")
        assertEquals("open box now", shorter.text)
        assertEquals(TextRange(8), shorter.selection)
        assertEquals(TextRange(5, 8), shorterRange)
    }

    @Test
    fun extractPrecedingWord_handlesEmptySpacesPunctuationAndCursor() {
        assertEquals("", BuiltinKeyboardTextOps.extractPrecedingWord("", 0))
        assertEquals("", BuiltinKeyboardTextOps.extractPrecedingWord("   ", 3))
        assertEquals("open", BuiltinKeyboardTextOps.extractPrecedingWord("open ", 5))
        assertEquals("open", BuiltinKeyboardTextOps.extractPrecedingWord("Open", 4))
        assertEquals("take", BuiltinKeyboardTextOps.extractPrecedingWord("open door, take ", 16))
        assertEquals("", BuiltinKeyboardTextOps.extractPrecedingWord("look.", 5))
        assertEquals("open", BuiltinKeyboardTextOps.extractPrecedingWord("open small door", 5))
    }

    @Test
    fun extractCurrentWordPrefix_detectsActiveWordAndIgnoresMidWordOrShort() {
        assertEquals(null, BuiltinKeyboardTextOps.extractCurrentWordPrefix("", 0))
        assertEquals(null, BuiltinKeyboardTextOps.extractCurrentWordPrefix("m", 1))
        assertEquals(null, BuiltinKeyboardTextOps.extractCurrentWordPrefix("open ", 5))
        assertEquals(null, BuiltinKeyboardTextOps.extractCurrentWordPrefix("open mailbox", 7))

        assertEquals(
            TextRange(0, 2) to "ma",
            BuiltinKeyboardTextOps.extractCurrentWordPrefix("ma", 2)
        )
        assertEquals(
            TextRange(5, 7) to "ma",
            BuiltinKeyboardTextOps.extractCurrentWordPrefix("open ma", 7)
        )
        assertEquals(
            TextRange(5, 7) to "ma",
            BuiltinKeyboardTextOps.extractCurrentWordPrefix("open ma door", 7)
        )
    }
}
