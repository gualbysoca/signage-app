package com.signage.player.presentation.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextAlign
import com.signage.player.core.designsystem.SignageColors
import com.signage.player.core.designsystem.SignageSpacing
import com.signage.player.core.designsystem.SignageTypography
import com.signage.player.core.designsystem.tvDpadSurface

/**
 * 100% D-Pad navigable numeric PIN modal for unlocking the Hidden Technician Menu in-store.
 */
@Composable
fun PinPadModal(
    errorText: String?,
    onSubmitPin: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var digits by remember { mutableStateOf("") }
    val firstDigitFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { firstDigitFocus.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SignageColors.OverlayScrim),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(SignageSpacing.PinDialogWidth)
                .clip(RoundedCornerShape(SignageSpacing.RadiusXl))
                .background(SignageColors.SurfacePanel)
                .border(SignageSpacing.BorderThin, SignageColors.SurfaceBorder, RoundedCornerShape(SignageSpacing.RadiusXl))
                .padding(SignageSpacing.Space6),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "PIN Técnico de Tienda",
                style = SignageTypography.TvHeading,
                color = SignageColors.TextPrimary,
            )
            Spacer(modifier = Modifier.height(SignageSpacing.Space2))
            Text(
                text = "Usa el control remoto para ingresar el código",
                style = SignageTypography.TvCaption,
                color = SignageColors.TextSecondary,
            )
            Spacer(modifier = Modifier.height(SignageSpacing.Space4))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(SignageSpacing.RadiusMd))
                    .background(SignageColors.SurfaceContainerDeep)
                    .border(SignageSpacing.BorderThin, SignageColors.SurfaceBorderSubtle, RoundedCornerShape(SignageSpacing.RadiusMd))
                    .padding(vertical = SignageSpacing.Space3),
                contentAlignment = Alignment.Center,
            ) {
                val masked = if (digits.isEmpty()) "••••" else "•".repeat(digits.length)
                Text(
                    text = masked,
                    style = SignageTypography.TvTitle,
                    color = SignageColors.Accent400,
                    textAlign = TextAlign.Center,
                )
            }

            if (!errorText.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(SignageSpacing.Space2))
                Text(
                    text = errorText,
                    style = SignageTypography.TvCaption,
                    color = SignageColors.Danger,
                )
            }

            Spacer(modifier = Modifier.height(SignageSpacing.Space4))

            val rows = listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9"),
                listOf("DEL", "0", "OK"),
            )

            rows.forEachIndexed { rIdx, rowKeys ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(SignageSpacing.Space2),
                ) {
                    rowKeys.forEachIndexed { cIdx, key ->
                        val isFirst = rIdx == 0 && cIdx == 0
                        val mod = Modifier
                            .weight(1f)
                            .then(if (isFirst) Modifier.focusRequester(firstDigitFocus) else Modifier)
                        PinKeyCell(
                            label = key,
                            isConfirm = key == "OK",
                            modifier = mod,
                            onClick = {
                                when (key) {
                                    "DEL" -> if (digits.isNotEmpty()) digits = digits.dropLast(1)
                                    "OK" -> onSubmitPin(digits)
                                    else -> if (digits.length < 12) digits += key
                                }
                            },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(SignageSpacing.Space2))
            }

            Spacer(modifier = Modifier.height(SignageSpacing.Space2))
            TvFocusableButton(
                label = "Cancelar",
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun PinKeyCell(
    label: String,
    isConfirm: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .tvDpadSurface(
                unfocusedBackground = if (isConfirm) SignageColors.Primary500 else SignageColors.SurfaceCard,
                focusedBackground = if (isConfirm) SignageColors.Primary600 else SignageColors.SurfaceHover,
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(vertical = SignageSpacing.Space3),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = if (label.length == 1) SignageTypography.MonoCode else SignageTypography.TvCaption,
            color = SignageColors.TextPrimary,
        )
    }
}

