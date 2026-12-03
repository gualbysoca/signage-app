package com.signage.player.core.designsystem

import androidx.compose.ui.graphics.Color

/**
 * Semantic Dark Slate color tokens synchronized 1:1 with the CMS Backoffice (`tokens.css`).
 * No raw hex color literals should ever appear outside this object.
 */
object SignageColors {
    // Dark Surfaces
    val SurfaceApp = Color(0xFF141820)           // hsl(222, 20%, 10%)
    val SurfacePanel = Color(0xFF1D222B)         // hsl(222, 18%, 14%)
    val SurfaceCard = Color(0xFF262C36)          // hsl(222, 16%, 18%)
    val SurfaceHover = Color(0xFF303744)         // hsl(222, 14%, 22%)
    val SurfaceContainerDeep = Color(0xFF12161E) // hsl(222, 24%, 9.5%)
    val SurfaceBorder = Color(0xFF3A404B)        // hsl(222, 12%, 26%)
    val SurfaceBorderSubtle = Color(0xFF2E333D)  // hsl(222, 10%, 20%)

    // Brand & Accents
    val Primary500 = Color(0xFF135BEC)           // hsl(220, 85%, 50%)
    val Primary600 = Color(0xFF1049BF)           // hsl(220, 85%, 42%)
    val PrimaryGlow = Color(0x4D135BEC)          // 30% glow for D-Pad focus
    val PrimaryTint = Color(0x26135BEC)          // 15% surface tint
    val Accent400 = Color(0xFF17C9A8)            // hsl(168, 80%, 44%)
    val AccentTint = Color(0x2617C9A8)

    // Status Semantics
    val Success = Color(0xFF29A352)
    val SuccessTint = Color(0x2629A352)
    val Warning = Color(0xFFF59E0B)
    val WarningTint = Color(0x26F59E0B)
    val Danger = Color(0xFFDC2626)
    val DangerTint = Color(0x26DC2626)
    val Info = Color(0xFF1877DC)
    val InfoTint = Color(0x261877DC)

    // Typography Colors
    val TextPrimary = Color(0xFFF2F4F8)
    val TextSecondary = Color(0xFF9CA3B0)
    val TextMuted = Color(0xFF717884)
    val TextOnPrimary = Color(0xFFFFFFFF)

    // Playback / Hardware Protection
    val PureBlack = Color(0xFF000000)
    val OverlayScrim = Color(0xCC0D1017)
    val QrForeground = Color(0xFF141820)
    val QrBackground = Color(0xFFF2F4F8)
}

