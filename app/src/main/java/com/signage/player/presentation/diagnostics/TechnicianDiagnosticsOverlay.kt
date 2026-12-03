package com.signage.player.presentation.diagnostics

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextOverflow
import com.signage.player.core.designsystem.SignageColors
import com.signage.player.core.designsystem.SignageSpacing
import com.signage.player.core.designsystem.SignageTypography
import com.signage.player.domain.model.AppRelease
import com.signage.player.domain.model.NetworkType
import com.signage.player.presentation.components.AppUpdateBannerCard
import com.signage.player.presentation.components.BadgeTone
import com.signage.player.presentation.components.MetricRow
import com.signage.player.presentation.components.StatusBadge
import com.signage.player.presentation.components.StorageBarMeter
import com.signage.player.presentation.components.TvFocusableButton
import com.signage.player.presentation.components.formatBytesHuman

@Composable
fun TechnicianDiagnosticsOverlay(
    uiState: DiagnosticsUiState,
    onSyncNow: () -> Unit,
    onTestRotation: () -> Unit,
    onCleanCache: () -> Unit,
    onOpenWifiSettings: () -> Unit,
    onUnpairDevice: () -> Unit,
    onCheckAppUpdate: () -> Unit,
    onInstallAppUpdate: (AppRelease) -> Unit,
    onClose: () -> Unit,
) {
    val primaryFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { primaryFocus.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SignageColors.OverlayScrim)
            .padding(
                horizontal = SignageSpacing.OverscanHorizontal,
                vertical = SignageSpacing.OverscanVertical,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(SignageSpacing.RadiusXl))
                .background(SignageColors.SurfacePanel)
                .border(
                    SignageSpacing.BorderThin,
                    SignageColors.SurfaceBorder,
                    RoundedCornerShape(SignageSpacing.RadiusXl),
                )
                .padding(SignageSpacing.Space6),
            verticalArrangement = Arrangement.spacedBy(SignageSpacing.Space4),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "Menú Técnico de Tienda • ${uiState.deviceName}",
                        style = SignageTypography.TvHeading,
                        color = SignageColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${uiState.storeName} • v${uiState.appVersion}",
                        style = SignageTypography.TvCaption,
                        color = SignageColors.TextSecondary,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(SignageSpacing.Space3)) {
                    StatusBadge(
                        label = if (uiState.isClockSynced) "RELOJ CMS OK" else "RELOJ SIN SYNC",
                        tone = if (uiState.isClockSynced) BadgeTone.SUCCESS else BadgeTone.WARNING,
                    )
                    TvFocusableButton(label = "Cerrar", onClick = onClose)
                }
            }

            AppUpdateBannerCard(
                status = uiState.updateStatus,
                onInstallUpdate = onInstallAppUpdate,
                onCheckUpdate = onCheckAppUpdate,
                showWhenUpToDate = true,
            )

            if (!uiState.actionFeedback.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(SignageSpacing.RadiusMd))
                        .background(SignageColors.PrimaryTint)
                        .border(
                            SignageSpacing.BorderThin,
                            SignageColors.Primary500,
                            RoundedCornerShape(SignageSpacing.RadiusMd),
                        )
                        .padding(horizontal = SignageSpacing.Space4, vertical = SignageSpacing.Space2),
                ) {
                    Text(
                        text = uiState.actionFeedback,
                        style = SignageTypography.TvBody,
                        color = SignageColors.TextPrimary,
                    )
                }
            }

            // Main two-column diagnostics content
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(SignageSpacing.Space5),
            ) {
                // Left column: Network, Clock, Hardware, Storage
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(SignageSpacing.RadiusLg))
                        .background(SignageColors.SurfaceCard)
                        .border(
                            SignageSpacing.BorderThin,
                            SignageColors.SurfaceBorderSubtle,
                            RoundedCornerShape(SignageSpacing.RadiusLg),
                        )
                        .padding(SignageSpacing.Space4),
                    verticalArrangement = Arrangement.spacedBy(SignageSpacing.Space2),
                ) {
                    Text(
                        text = "TELEMETRÍA EN VIVO",
                        style = SignageTypography.TvCaption,
                        color = SignageColors.Accent400,
                    )
                    val netDesc = when (uiState.networkType) {
                        NetworkType.ETHERNET -> "Ethernet (${uiState.ipAddress})"
                        NetworkType.WIFI -> "Wi-Fi ${uiState.wifiRssiDbm?.let { "${it}dBm" } ?: ""} (${uiState.ipAddress})"
                        NetworkType.UNKNOWN -> "Sin conexión (${uiState.ipAddress})"
                    }
                    MetricRow("Red / IP", netDesc, monoValue = true)
                    MetricRow(
                        "Latencia CMS",
                        uiState.cmsLatencyMs?.let { "$it ms" } ?: "Inaccesible",
                        monoValue = true,
                        valueColor = if (uiState.cmsLatencyMs != null) SignageColors.Success else SignageColors.Danger,
                    )
                    MetricRow("Reloj Tienda (Sync)", uiState.trustedStoreTime, monoValue = true)
                    MetricRow("Reloj Sistema", uiState.systemTime, monoValue = true)
                    MetricRow("RAM Libre / Temp", "${uiState.ramFreeMb} MB • ${uiState.cpuTempCelsius?.let { String.format("%.1f°C", it) } ?: "N/D"}", monoValue = true)
                    MetricRow("Playlist / Rotación", "v${uiState.playlistVersion} • ${uiState.orientation.degrees}° (${uiState.activeScheduleName})", monoValue = true)

                    Spacer(modifier = Modifier.height(SignageSpacing.Space2))
                    StorageBarMeter(
                        usedBytes = uiState.storageStats.mediaUsedBytes,
                        totalBytes = uiState.storageStats.totalBytes,
                        freeBytes = uiState.storageStats.freeBytes,
                        isExternalUsb = uiState.storageStats.isExternalUsb,
                    )
                }

                // Right column: Cached SHA-256 hashes & Recent Diagnostic Errors
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(SignageSpacing.RadiusLg))
                        .background(SignageColors.SurfaceCard)
                        .border(
                            SignageSpacing.BorderThin,
                            SignageColors.SurfaceBorderSubtle,
                            RoundedCornerShape(SignageSpacing.RadiusLg),
                        )
                        .padding(SignageSpacing.Space4),
                    verticalArrangement = Arrangement.spacedBy(SignageSpacing.Space2),
                ) {
                    Text(
                        text = "ARCHIVOS EN CACHÉ SHA-256 (${uiState.cachedAssets.size})",
                        style = SignageTypography.TvCaption,
                        color = SignageColors.Accent400,
                    )
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(SignageSpacing.Space1),
                    ) {
                        if (uiState.cachedAssets.isEmpty()) {
                            item {
                                Text(
                                    text = "No hay activos verificados en disco aún.",
                                    style = SignageTypography.TvCaption,
                                    color = SignageColors.TextMuted,
                                )
                            }
                        } else {
                            items(uiState.cachedAssets, key = { it.sha256 }) { asset ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "${asset.sha256.take(14)}… (${asset.extension})",
                                        style = SignageTypography.MonoSmall,
                                        color = SignageColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = formatBytesHuman(asset.sizeBytes),
                                        style = SignageTypography.MonoSmall,
                                        color = SignageColors.TextSecondary,
                                    )
                                }
                            }
                        }
                    }

                    Text(
                        text = "ÚLTIMOS ERRORES (${uiState.recentErrors.size})",
                        style = SignageTypography.TvCaption,
                        color = SignageColors.Warning,
                    )
                    LazyColumn(
                        modifier = Modifier
                            .height(SignageSpacing.Space12 * 2)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(SignageSpacing.Space1),
                    ) {
                        if (uiState.recentErrors.isEmpty()) {
                            item {
                                Text(
                                    text = "Sin errores pendientes.",
                                    style = SignageTypography.TvCaption,
                                    color = SignageColors.Success,
                                )
                            }
                        } else {
                            items(uiState.recentErrors, key = { it.id }) { err ->
                                Text(
                                    text = "[${err.code}] ${err.message}",
                                    style = SignageTypography.MonoSmall,
                                    color = SignageColors.Danger,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            // Bottom D-Pad Action Bar (5 required actions)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(SignageSpacing.Space3),
            ) {
                TvFocusableButton(
                    label = "Sincronizar Ahora",
                    onClick = onSyncNow,
                    isPrimary = true,
                    enabled = !uiState.isBusy,
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(primaryFocus),
                )
                TvFocusableButton(
                    label = "Probar Rotación",
                    onClick = onTestRotation,
                    enabled = !uiState.isBusy,
                    modifier = Modifier.weight(1f),
                )
                TvFocusableButton(
                    label = "Limpiar Caché",
                    onClick = onCleanCache,
                    enabled = !uiState.isBusy,
                    modifier = Modifier.weight(1f),
                )
                TvFocusableButton(
                    label = "Ajustes Wi-Fi",
                    onClick = onOpenWifiSettings,
                    enabled = !uiState.isBusy,
                    modifier = Modifier.weight(1f),
                )
                TvFocusableButton(
                    label = "Desvincular",
                    onClick = onUnpairDevice,
                    isDanger = true,
                    enabled = !uiState.isBusy,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

