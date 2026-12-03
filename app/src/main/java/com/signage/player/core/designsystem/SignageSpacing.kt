package com.signage.player.core.designsystem

import androidx.compose.ui.unit.dp

/**
 * Semantic spacing, overscan safe areas, radii, and D-Pad focus dimensions for 10-foot UI.
 */
object SignageSpacing {
    // TV Overscan Safe Area (HDMI TVs may clip outer ~5%)
    val OverscanHorizontal = 48.dp
    val OverscanVertical = 27.dp

    // Spacing scale
    val Space1 = 4.dp
    val Space2 = 8.dp
    val Space3 = 12.dp
    val Space4 = 16.dp
    val Space5 = 20.dp
    val Space6 = 24.dp
    val Space8 = 32.dp
    val Space10 = 40.dp
    val Space12 = 48.dp

    // Radii
    val RadiusSm = 6.dp
    val RadiusMd = 10.dp
    val RadiusLg = 14.dp
    val RadiusXl = 20.dp
    val RadiusFull = 9999.dp

    // Borders & Focus
    val BorderThin = 1.dp
    val FocusBorderWidth = 2.dp
    val AccentBarWidth = 3.dp

    // Specific layout dimensions
    val QrSize = 210.dp
    val QrPadding = 12.dp
    val ProgressHeight = 8.dp
    val TickerHeight = 56.dp
    val IdentifyCardMaxWidth = 560.dp
    val DiagnosticsMaxWidth = 980.dp
    val PinDialogWidth = 420.dp
}

