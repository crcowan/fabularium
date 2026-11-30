package com.luxlunae.glk.compose

import com.luxlunae.glk.GLKConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CharInputImeDecoderTest {

    @Test
    fun decodeDelta_handlesSentinelBackspaceEnterAndChars() {
        assertNull(CharInputImeDecoder.decodeDelta(" "))
        assertEquals(GLKConstants.keycode_Delete, CharInputImeDecoder.decodeDelta(""))
        assertEquals('y'.code, CharInputImeDecoder.decodeDelta(" y"))
        assertEquals('N'.code, CharInputImeDecoder.decodeDelta("N "))
        assertEquals(GLKConstants.keycode_Return, CharInputImeDecoder.decodeDelta(" \n"))
    }
}
