package com.luxlunae.fabularium.ui.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryDescriptionHtmlTest {

    @Test
    fun prepareLibraryDescriptionHtml_preservesNewlinesWhenNoBlockTags() {
        val raw = "First paragraph.\r\n\r\nSecond paragraph with <i>italics</i>."
        val prepared = prepareLibraryDescriptionHtml(raw)
        assertEquals("First paragraph.<br/><br/>Second paragraph with <i>italics</i>.", prepared)
    }

    @Test
    fun prepareLibraryDescriptionHtml_keepsExistingBlockHtmlIntact() {
        val raw = "Line one<br/>Line two\n<p>Paragraph three</p>"
        val prepared = prepareLibraryDescriptionHtml(raw)
        assertEquals("Line one<br/>Line two\n<p>Paragraph three</p>", prepared)
    }

    @Test
    fun prepareLibraryDescriptionHtml_unescapesDoubleEscapedHtmlTags() {
        val raw = "It&#039;s dark.&lt;br/&gt;Watch out for &lt;i&gt;grues&lt;/i&gt;."
        val prepared = prepareLibraryDescriptionHtml(raw)
        assertTrue(prepared.contains("<br/>"))
        assertTrue(prepared.contains("<i>grues</i>"))
    }
}
