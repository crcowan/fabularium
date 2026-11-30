package com.luxlunae.fabularium.ui.components

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResponsivePostureTest {

    @Test
    fun classify_coversAllFourPosturesAccurately() {
        val phonePortrait = ResponsivePostureSpec.classify(360.dp, 780.dp)
        assertEquals(DevicePosture.PHONE_PORTRAIT, phonePortrait.posture)
        assertFalse(phonePortrait.useNavigationRail)
        assertTrue(phonePortrait.showTopAppBar)
        assertFalse(phonePortrait.useTwoPaneLibrary)
        assertFalse(phonePortrait.useCompactLibraryList)
        assertEquals(148.dp, phonePortrait.libraryGridMinSizeDp)
        assertTrue(phonePortrait.collapseWorkspaceRowActions)
        assertEquals(PlayerMapSplitMode.NONE, phonePortrait.defaultPlayerSplitMode)
        assertTrue(phonePortrait.supportedPlayerSplitModes.contains(PlayerMapSplitMode.TOP_BOTTOM))

        val phoneLandscape = ResponsivePostureSpec.classify(820.dp, 390.dp)
        assertEquals(DevicePosture.PHONE_LANDSCAPE, phoneLandscape.posture)
        assertTrue(phoneLandscape.isCompactHeight)
        assertTrue(phoneLandscape.useNavigationRail)
        assertFalse(phoneLandscape.showTopAppBar)
        assertFalse(phoneLandscape.useTwoPaneLibrary)
        assertTrue(phoneLandscape.useCompactLibraryList)
        assertEquals(listOf(PlayerMapSplitMode.NONE), phoneLandscape.supportedPlayerSplitModes)

        val tabletPortrait = ResponsivePostureSpec.classify(800.dp, 1280.dp)
        assertEquals(DevicePosture.TABLET_PORTRAIT, tabletPortrait.posture)
        assertTrue(tabletPortrait.isTabletClass)
        assertTrue(tabletPortrait.useNavigationRail)
        assertTrue(tabletPortrait.showTopAppBar)
        assertTrue(tabletPortrait.useTwoPaneLibrary)
        assertFalse(tabletPortrait.collapseWorkspaceRowActions)
        assertEquals(PlayerMapSplitMode.TOP_BOTTOM, tabletPortrait.defaultPlayerSplitMode)

        val tabletLandscape = ResponsivePostureSpec.classify(1280.dp, 800.dp)
        assertEquals(DevicePosture.TABLET_LANDSCAPE, tabletLandscape.posture)
        assertTrue(tabletLandscape.isTabletClass)
        assertTrue(tabletLandscape.useNavigationRail)
        assertTrue(tabletLandscape.showTopAppBar)
        assertTrue(tabletLandscape.useTwoPaneLibrary)
        assertEquals(PlayerMapSplitMode.LEFT_RIGHT, tabletLandscape.defaultPlayerSplitMode)
    }
}
