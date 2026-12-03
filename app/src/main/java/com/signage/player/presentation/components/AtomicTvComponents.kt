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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import com.signage.player.core.designsystem.SignageColors
import com.signage.player.core.designsystem.SignageSpacing
import com.signage.player.core.designsystem.SignageTypography
import com.signage.player.core.designsystem.tvDpadSurface

enum class BadgeTone(val tint: Color, val foreground: Color) {
    SUCCESS(SignageColors.SuccessTint, SignageColors.Success),
    WARNING(SignageColors.WarningTint, SignageColors.Warning),
    DANGER(SignageColors.DangerTint, SignageColors.Danger),
    INFO(SignageColors.InfoTint, SignageColors.Info),
    PRIMARY(SignageColors.PrimaryTint, SignageColors.Primary500),
    ACCENT(SignageColors.AccentTint, SignageColors.Accent400),
    NEUTRAL(SignageColors.SurfaceCard, SignageColors.TextSecondary),
}

@Composable
fun StatusBadge(
    label: String,
    tone: BadgeTone,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(SignageSpacing.RadiusFull))
            .background(tone.tint)
            .border(SignageSpacing.BorderThin, tone.foreground.copy(alpha = 0.45f), RoundedCornerShape(SignageSpacing.RadiusFull))
            .padding(horizontal = SignageSpacing.Space3, vertical = SignageSpacing.Space1),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SignageSpacing.Space2),
    ) {
        Box(
            modifier = Modifier
                .size(SignageSpacing.Space2)
                .clip(CircleShape)
                .background(tone.foreground)
        )
        Text(
            text = label,
            style = SignageTypography.TvCaption,
            color = tone.foreground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun TvFocusableButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isPrimary: Boolean = false,
    isDanger: Boolean = false,
    enabled: Boolean = true,
) {
    val unfocusedBg = when {
        isDanger -> SignageColors.DangerTint
        isPrimary -> SignageColors.Primary500
        else -> SignageColors.SurfaceCard
    }
    val focusedBg = when {
        isDanger -> SignageColors.Danger
        isPrimary -> SignageColors.Primary600
        else -> SignageColors.SurfaceHover
    }
    val textColor = when {
        !enabled -> SignageColors.TextMuted
        isDanger -> SignageColors.TextPrimary
        isPrimary -> SignageColors.TextOnPrimary
        else -> SignageColors.TextPrimary
    }

    Box(
        modifier = modifier
            .tvDpadSurface(
                unfocusedBackground = unfocusedBg,
                focusedBackground = focusedBg,
                focusedBorder = if (isDanger) SignageColors.Danger else SignageColors.Primary500,
            )
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = SignageSpacing.Space5, vertical = SignageSpacing.Space3),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = SignageTypography.TvSubtitle,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun MetricRow(
    label: String,
    value: String,
    monoValue: Boolean = false,
    valueColor: Color = SignageColors.TextPrimary,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = SignageSpacing.Space1),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = SignageTypography.TvCaption,
            color = SignageColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(0.45f),
        )
        Spacer(modifier = Modifier.width(SignageSpacing.Space3))
        Text(
            text = value,
            style = if (monoValue) SignageTypography.MonoSmall else SignageTypography.TvBody,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(0.55f),
        )
    }
}

@Composable
fun StorageBarMeter(
    usedBytes: Long,
    totalBytes: Long,
    freeBytes: Long,
    isExternalUsb: Boolean,
    modifier: Modifier = Modifier,
) {
    val safeTotal = totalBytes.coerceAtLeast(1L)
    val usedFraction = ((safeTotal - freeBytes).toFloat() / safeTotal.toFloat()).coerceIn(0f, 1f)
    val barColor = when {
        usedFraction > 0.90f -> SignageColors.Danger
        usedFraction > 0.75f -> SignageColors.Warning
        else -> SignageColors.Accent400
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = if (isExternalUsb) "Almacenamiento USB Externo" else "Almacenamiento Interno",
                style = SignageTypography.TvCaption,
                color = SignageColors.TextSecondary,
            )
            Text(
                text = "${formatBytesHuman(freeBytes)} libre / ${formatBytesHuman(totalBytes)} total (${formatBytesHuman(usedBytes)} caché)",
                style = SignageTypography.MonoSmall,
                color = SignageColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.height(SignageSpacing.Space2))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(SignageSpacing.ProgressHeight)
                .clip(RoundedCornerShape(SignageSpacing.RadiusFull))
                .background(SignageColors.SurfaceContainerDeep)
                .border(SignageSpacing.BorderThin, SignageColors.SurfaceBorderSubtle, RoundedCornerShape(SignageSpacing.RadiusFull)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(usedFraction)
                    .height(SignageSpacing.ProgressHeight)
                    .clip(RoundedCornerShape(SignageSpacing.RadiusFull))
                    .background(barColor),
            )
        }
    }
}

fun formatBytesHuman(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format("%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format("%.1f MB", mb)
    val gb = mb / 1024.0
    return String.format("%.2f GB", gb)
}

