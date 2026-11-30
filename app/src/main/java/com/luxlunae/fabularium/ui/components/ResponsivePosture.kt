package com.luxlunae.fabularium.ui.components

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Classifies the active window into the four Android viewport postures evaluated for Fabularium:
 * Phone Portrait, Phone Landscape (compact height), Tablet Portrait, and Tablet Landscape.
 */
enum class DevicePosture {
    PHONE_PORTRAIT,
    PHONE_LANDSCAPE,
    TABLET_PORTRAIT,
    TABLET_LANDSCAPE
}

/**
 * In-game arrangement between the Glk story viewport and the interactive GUEmap panel.
 */
enum class PlayerMapSplitMode {
    NONE,
    TOP_BOTTOM,
    LEFT_RIGHT
}

/**
 * Single source of truth for height- and width-aware responsive breakpoints across the app.
 */
data class ResponsivePostureSpec(
    val posture: DevicePosture,
    val widthDp: Dp,
    val heightDp: Dp
) {
    val isCompactWidth: Boolean get() = widthDp < 600.dp
    val isCompactHeight: Boolean get() = heightDp < 480.dp

    /**
     * Multi-pane tablet layouts require BOTH sufficient width and height so landscape phones
     * (~760-920 x 360-411 dp) do not collapse into cramped multi-pane columns.
     */
    val isTabletClass: Boolean get() = widthDp >= 600.dp && heightDp >= 480.dp

    /**
     * Left navigation rail fits cleanly on wide screens including landscape phones (reclaiming 80dp of
     * bottom-bar vertical height on 360-411dp tall viewports).
     */
    val useNavigationRail: Boolean get() = widthDp >= 600.dp

    /**
     * Omit the 64dp CenterAlignedTopAppBar on compact-height viewports so content and search/action bars
     * preserve vertical reading space.
     */
    val showTopAppBar: Boolean get() = !isCompactHeight

    val useTwoPaneLibrary: Boolean get() = isTabletClass
    val useCompactLibraryList: Boolean get() = posture == DevicePosture.PHONE_LANDSCAPE
    val libraryGridMinSizeDp: Dp get() = if (posture == DevicePosture.PHONE_PORTRAIT) 148.dp else 164.dp
    val collapseWorkspaceRowActions: Boolean get() = widthDp < 600.dp

    val maxProseWidthDp: Dp get() = 680.dp
    val maxReadablePanelWidthDp: Dp get() = 780.dp

    val supportedPlayerSplitModes: List<PlayerMapSplitMode>
        get() = when (posture) {
            DevicePosture.PHONE_PORTRAIT -> listOf(PlayerMapSplitMode.NONE, PlayerMapSplitMode.TOP_BOTTOM)
            DevicePosture.PHONE_LANDSCAPE -> listOf(PlayerMapSplitMode.NONE)
            DevicePosture.TABLET_PORTRAIT -> listOf(
                PlayerMapSplitMode.TOP_BOTTOM,
                PlayerMapSplitMode.LEFT_RIGHT,
                PlayerMapSplitMode.NONE
            )
            DevicePosture.TABLET_LANDSCAPE -> listOf(
                PlayerMapSplitMode.LEFT_RIGHT,
                PlayerMapSplitMode.TOP_BOTTOM,
                PlayerMapSplitMode.NONE
            )
        }

    val defaultPlayerSplitMode: PlayerMapSplitMode
        get() = when (posture) {
            DevicePosture.PHONE_PORTRAIT -> PlayerMapSplitMode.NONE
            DevicePosture.PHONE_LANDSCAPE -> PlayerMapSplitMode.NONE
            DevicePosture.TABLET_PORTRAIT -> PlayerMapSplitMode.TOP_BOTTOM
            DevicePosture.TABLET_LANDSCAPE -> PlayerMapSplitMode.LEFT_RIGHT
        }

    companion object {
        fun classify(widthDp: Dp, heightDp: Dp): ResponsivePostureSpec {
            val posture = when {
                heightDp < 480.dp && widthDp > heightDp -> DevicePosture.PHONE_LANDSCAPE
                widthDp < 600.dp -> DevicePosture.PHONE_PORTRAIT
                heightDp > widthDp -> DevicePosture.TABLET_PORTRAIT
                else -> DevicePosture.TABLET_LANDSCAPE
            }
            return ResponsivePostureSpec(posture = posture, widthDp = widthDp, heightDp = heightDp)
        }
    }
}
