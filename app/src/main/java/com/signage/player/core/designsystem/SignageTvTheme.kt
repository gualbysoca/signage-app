package com.signage.player.core.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp

val LocalSignageColors = staticCompositionLocalOf { SignageColors }
val LocalSignageTypography = staticCompositionLocalOf { SignageTypography }
val LocalSignageSpacing = staticCompositionLocalOf { SignageSpacing }

private val SignageDarkMaterialScheme = darkColorScheme(
    primary = SignageColors.Primary500,
    onPrimary = SignageColors.TextOnPrimary,
    secondary = SignageColors.Accent400,
    onSecondary = SignageColors.SurfaceApp,
    background = SignageColors.SurfaceApp,
    onBackground = SignageColors.TextPrimary,
    surface = SignageColors.SurfacePanel,
    onSurface = SignageColors.TextPrimary,
    surfaceVariant = SignageColors.SurfaceCard,
    onSurfaceVariant = SignageColors.TextSecondary,
    error = SignageColors.Danger,
    onError = SignageColors.TextOnPrimary,
    outline = SignageColors.SurfaceBorder,
)

@Composable
fun SignageTvTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalSignageColors provides SignageColors,
        LocalSignageTypography provides SignageTypography,
        LocalSignageSpacing provides SignageSpacing,
    ) {
        MaterialTheme(
            colorScheme = SignageDarkMaterialScheme,
            content = content,
        )
    }
}

/**
 * Applies crisp 10-foot D-Pad focus framing (2dp Primary500 border + subtle glow)
 * using only semantic design tokens.
 */
fun Modifier.tvDpadSurface(
    shape: Shape = RoundedCornerShape(SignageSpacing.RadiusMd),
    unfocusedBackground: Color = SignageColors.SurfaceCard,
    focusedBackground: Color = SignageColors.SurfaceHover,
    unfocusedBorder: Color = SignageColors.SurfaceBorderSubtle,
    focusedBorder: Color = SignageColors.Primary500,
    elevationOnFocus: Dp = SignageSpacing.Space2,
    onFocusStateChange: ((Boolean) -> Unit)? = null,
): Modifier = composed {
    var isFocused by remember { mutableStateOf(false) }
    val bg by animateColorAsState(
        targetValue = if (isFocused) focusedBackground else unfocusedBackground,
        label = "tvDpadBg",
    )
    val border by animateColorAsState(
        targetValue = if (isFocused) focusedBorder else unfocusedBorder,
        label = "tvDpadBorder",
    )
    val borderWidth = if (isFocused) SignageSpacing.FocusBorderWidth else SignageSpacing.BorderThin

    this
        .then(
            if (isFocused) {
                Modifier.shadow(
                    elevation = elevationOnFocus,
                    shape = shape,
                    ambientColor = SignageColors.PrimaryGlow,
                    spotColor = SignageColors.PrimaryGlow,
                )
            } else {
                Modifier
            }
        )
        .clip(shape)
        .background(bg, shape)
        .border(BorderStroke(borderWidth, border), shape)
        .onFocusChanged { state ->
            isFocused = state.isFocused
            onFocusStateChange?.invoke(state.isFocused)
        }
        .focusable()
}

