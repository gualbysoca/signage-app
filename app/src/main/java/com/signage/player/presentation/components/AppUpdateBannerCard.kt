package com.signage.player.presentation.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import com.signage.player.core.designsystem.SignageColors
import com.signage.player.core.designsystem.SignageSpacing
import com.signage.player.core.designsystem.SignageTypography
import com.signage.player.domain.model.AppRelease
import com.signage.player.domain.model.AppUpdateStatus

/**
 * Atomic non-intrusive OTA update card rendered ONLY in human-operated screens
 * (Pairing Screen and Hidden D-Pad Technician Menu — never over commercial ad playback).
 */
@Composable
fun AppUpdateBannerCard(
    status: AppUpdateStatus,
    onInstallUpdate: (AppRelease) -> Unit,
    onCheckUpdate: (() -> Unit)? = null,
    showWhenUpToDate: Boolean = false,
    modifier: Modifier = Modifier,
) {
    when (status) {
        AppUpdateStatus.UpToDate -> {
            if (!showWhenUpToDate || onCheckUpdate == null) return
            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(SignageSpacing.RadiusMd))
                    .background(SignageColors.SurfaceCard)
                    .border(
                        SignageSpacing.BorderThin,
                        SignageColors.SurfaceBorderSubtle,
                        RoundedCornerShape(SignageSpacing.RadiusMd),
                    )
                    .padding(horizontal = SignageSpacing.Space4, vertical = SignageSpacing.Space2),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(SignageSpacing.Space3),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusBadge(label = "APK AL DÍA", tone = BadgeTone.SUCCESS)
                    Text(
                        text = "No hay versiones más recientes en el repositorio.",
                        style = SignageTypography.TvCaption,
                        color = SignageColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                TvFocusableButton(
                    label = "Buscar Actualización",
                    onClick = onCheckUpdate,
                )
            }
        }

        AppUpdateStatus.Checking -> {
            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(SignageSpacing.RadiusMd))
                    .background(SignageColors.SurfaceCard)
                    .border(
                        SignageSpacing.BorderThin,
                        SignageColors.SurfaceBorderSubtle,
                        RoundedCornerShape(SignageSpacing.RadiusMd),
                    )
                    .padding(horizontal = SignageSpacing.Space4, vertical = SignageSpacing.Space2),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SignageSpacing.Space3),
            ) {
                StatusBadge(label = "VERIFICANDO OTA", tone = BadgeTone.INFO)
                Text(
                    text = "Consultando releases/version.json...",
                    style = SignageTypography.TvCaption,
                    color = SignageColors.TextSecondary,
                )
            }
        }

        is AppUpdateStatus.Available -> {
            UpdateActionContainer(
                badgeLabel = "NUEVA VERSIÓN v${status.release.versionName}",
                badgeTone = BadgeTone.ACCENT,
                subtitle = status.release.notes ?: "Actualización firmada lista para instalar (SHA-256 verificado).",
                buttonLabel = "Actualizar App",
                onAction = { onInstallUpdate(status.release) },
                modifier = modifier,
            )
        }

        is AppUpdateStatus.PermissionRequired -> {
            UpdateActionContainer(
                badgeLabel = "PERMISO REQUERIDO (v${status.release.versionName})",
                badgeTone = BadgeTone.WARNING,
                subtitle = status.message,
                buttonLabel = "Actualizar App",
                onAction = { onInstallUpdate(status.release) },
                modifier = modifier,
            )
        }

        is AppUpdateStatus.Failed -> {
            val rel = status.release
            UpdateActionContainer(
                badgeLabel = "ERROR ACTUALIZACIÓN",
                badgeTone = BadgeTone.DANGER,
                subtitle = status.message,
                buttonLabel = if (rel != null) "Reintentar v${rel.versionName}" else "Reintentar",
                onAction = {
                    if (rel != null) onInstallUpdate(rel) else onCheckUpdate?.invoke()
                },
                modifier = modifier,
            )
        }

        is AppUpdateStatus.Downloading -> {
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(SignageSpacing.RadiusMd))
                    .background(SignageColors.PrimaryTint)
                    .border(
                        SignageSpacing.BorderThin,
                        SignageColors.Primary500,
                        RoundedCornerShape(SignageSpacing.RadiusMd),
                    )
                    .padding(horizontal = SignageSpacing.Space4, vertical = SignageSpacing.Space3),
                verticalArrangement = Arrangement.spacedBy(SignageSpacing.Space2),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusBadge(
                        label = "DESCARGANDO v${status.release.versionName}",
                        tone = BadgeTone.PRIMARY,
                    )
                    Text(
                        text = "${status.progressPercent}%",
                        style = SignageTypography.MonoCode,
                        color = SignageColors.Accent400,
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(SignageSpacing.ProgressHeight)
                        .clip(RoundedCornerShape(SignageSpacing.RadiusFull))
                        .background(SignageColors.SurfaceContainerDeep),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth((status.progressPercent / 100f).coerceIn(0.02f, 1f))
                            .height(SignageSpacing.ProgressHeight)
                            .clip(RoundedCornerShape(SignageSpacing.RadiusFull))
                            .background(SignageColors.Accent400),
                    )
                }
            }
        }

        is AppUpdateStatus.Installing -> {
            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(SignageSpacing.RadiusMd))
                    .background(SignageColors.AccentTint)
                    .border(
                        SignageSpacing.BorderThin,
                        SignageColors.Accent400,
                        RoundedCornerShape(SignageSpacing.RadiusMd),
                    )
                    .padding(horizontal = SignageSpacing.Space4, vertical = SignageSpacing.Space3),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SignageSpacing.Space3),
            ) {
                StatusBadge(label = "INSTALANDO APK", tone = BadgeTone.ACCENT)
                Text(
                    text = "Instalando v${status.release.versionName} verificada por SHA-256...",
                    style = SignageTypography.TvBody,
                    color = SignageColors.TextPrimary,
                )
            }
        }
    }
}

@Composable
private fun UpdateActionContainer(
    badgeLabel: String,
    badgeTone: BadgeTone,
    subtitle: String,
    buttonLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(SignageSpacing.RadiusMd))
            .background(SignageColors.PrimaryTint)
            .border(
                SignageSpacing.BorderThin,
                SignageColors.Primary500,
                RoundedCornerShape(SignageSpacing.RadiusMd),
            )
            .padding(horizontal = SignageSpacing.Space4, vertical = SignageSpacing.Space2),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            StatusBadge(label = badgeLabel, tone = badgeTone)
            Spacer(modifier = Modifier.height(SignageSpacing.Space1))
            Text(
                text = subtitle,
                style = SignageTypography.TvCaption,
                color = SignageColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(SignageSpacing.Space4))
        TvFocusableButton(
            label = buttonLabel,
            onClick = onAction,
            isPrimary = true,
        )
    }
}

