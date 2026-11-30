package com.luxlunae.glk.repository

import com.luxlunae.glk.GLKConstants
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlkUiStateTest {

    @Test
    fun resolveActiveInput_prefersFocusedWindowAndFallsBackToOtherActiveWindow() {
        val statusWin = GlkWindowNode.TextGrid(
            windowId = 1,
            widthPx = 1080,
            heightPx = 64,
            cols = 80,
            rows = 1,
            cursorCol = 0,
            cursorRow = 0,
            backgroundColor = 0,
            padding = GlkPadding(),
            lines = emptyList(),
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
        val mainWin = GlkWindowNode.TextBuffer(
            windowId = 2,
            widthPx = 1080,
            heightPx = 1800,
            colsGlk = 60,
            rowsGlk = 40,
            backgroundColor = 0,
            padding = GlkPadding(),
            runs = emptyList(),
            hasShownHtml = false,
            isInHtmlMode = false,
            showCompletedInput = true,
            lineRequested = true,
            charRequested = false,
            hyperlinkRequested = false,
            lineEventGeneration = 3,
            pendingInitialLine = "look",
            isUnicodeInput = true,
            customLineTerminators = listOf(GLKConstants.keycode_Func1),
            clearGeneration = 0L,
            revision = 2L
        )
        val map = mapOf(1 to statusWin, 2 to mainWin)

        val resolved = GlkUiState.resolveActiveInput(focusedWindowId = 1, windowsById = map)
        assertTrue(resolved is GlkInputRequest.Line)
        val lineReq = resolved as GlkInputRequest.Line
        assertEquals(2, lineReq.windowId)
        assertEquals("look", lineReq.initialText)
        assertEquals(3, lineReq.eventGeneration)
        assertEquals(listOf(GLKConstants.keycode_Func1), lineReq.customTerminators)
    }

    @Test
    fun repositoryLifecycleTransitions_updateImmutableStateFlow() = runTest {
        val repo = GlkSessionRepository()
        assertEquals(GlkSessionStatus.Initializing, repo.uiState.value.status)

        repo.setFilePromptActive(true)
        assertEquals(GlkSessionStatus.PromptingFile, repo.uiState.value.status)

        repo.setFilePromptActive(false)
        assertEquals(GlkSessionStatus.Running, repo.uiState.value.status)

        repo.onSessionExited(0)
        assertEquals(GlkSessionStatus.Exited(0), repo.uiState.value.status)

        repo.onSessionError("Terp load failed")
        assertEquals(GlkSessionStatus.Error("Terp load failed"), repo.uiState.value.status)
    }
}
