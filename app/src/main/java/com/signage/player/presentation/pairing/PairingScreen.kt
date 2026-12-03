package com.signage.player.presentation.pairing

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.signage.player.core.designsystem.SignageColors
import com.signage.player.core.designsystem.SignageSpacing
import com.signage.player.core.designsystem.SignageTypography
import com.signage.player.domain.model.AppRelease
import com.signage.player.domain.model.NetworkType
import com.signage.player.presentation.components.AppUpdateBannerCard
import com.signage.player.presentation.components.BadgeTone
import com.signage.player.presentation.components.StatusBadge
import com.signage.player.presentation.components.TvFocusableButton

@Composable
fun PairingScreen(
    uiState: PairingUiState,
    onRefreshCode: () -> Unit,
    onOpenServerDialog: () -> Unit,
    onDismissServerDialog: () -> Unit,
    onSaveCmsUrl: (String) -> Unit,
    onInstallUpdate: (AppRelease) -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SignageColors.SurfaceApp)
            .padding(
                horizontal = SignageSpacing.OverscanHorizontal,
                vertical = SignageSpacing.OverscanVertical,
            ),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(SignageSpacing.Space3)) {
                PairingHeader(uiState)
                AppUpdateBannerCard(
                    status = uiState.updateStatus,
                    onInstallUpdate = onInstallUpdate,
                    showWhenUpToDate = false,
                )
            }

            if (uiState.isInitialSyncing) {
                InitialSyncCard(
                    progress = uiState.initialSyncProgress,
                    message = uiState.statusMessage,
                )
            } else {
                OtpPairingCard(
                    uiState = uiState,
                    onRefreshCode = onRefreshCode,
                    onOpenServerDialog = onOpenServerDialog,
                )
            }

            PairingFooter(uiState)
        }

        if (uiState.showServerUrlDialog) {
            CmsServerConfigModal(
                currentUrl = uiState.cmsBaseUrl,
                onSave = onSaveCmsUrl,
                onDismiss = onDismissServerDialog,
            )
        }
    }
}

@Composable
private fun PairingHeader(uiState: PairingUiState) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SignageSpacing.Space3),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(SignageSpacing.RadiusMd))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(SignageColors.Primary500, SignageColors.Accent400)
                        )
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "DS",
                    style = SignageTypography.TvSubtitle,
                    color = SignageColors.TextOnPrimary,
                )
            }
            Column {
                Text(
                    text = "Enterprise Digital Signage Player",
                    style = SignageTypography.TvHeading,
                    color = SignageColors.TextPrimary,
                )
                Text(
                    text = "Modo Kiosk Offline-First • Android TV",
                    style = SignageTypography.TvCaption,
                    color = SignageColors.TextSecondary,
                )
            }
        }

        val tone = when {
            uiState.isOfflineBackoff -> BadgeTone.WARNING
            uiState.isInitialSyncing -> BadgeTone.INFO
            else -> BadgeTone.ACCENT
        }
        val label = when {
            uiState.isOfflineBackoff -> "SIN CONEXIÓN CMS"
            uiState.isInitialSyncing -> "SINCRONIZANDO"
            else -> "LISTO PARA VINCULAR"
        }
        StatusBadge(label = label, tone = tone)
    }
}

@Composable
private fun OtpPairingCard(
    uiState: PairingUiState,
    onRefreshCode: () -> Unit,
    onOpenServerDialog: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(SignageSpacing.RadiusXl))
            .background(SignageColors.SurfacePanel)
            .border(
                SignageSpacing.BorderThin,
                SignageColors.SurfaceBorder,
                RoundedCornerShape(SignageSpacing.RadiusXl),
            )
            .padding(SignageSpacing.Space8),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(SignageSpacing.Space4),
        ) {
            Text(
                text = "VINCULAR PANTALLA EN TIENDA",
                style = SignageTypography.TvCaption,
                color = SignageColors.Accent400,
            )

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(SignageSpacing.RadiusLg))
                    .background(SignageColors.SurfaceContainerDeep)
                    .border(
                        SignageSpacing.BorderThin,
                        SignageColors.SurfaceBorderSubtle,
                        RoundedCornerShape(SignageSpacing.RadiusLg),
                    )
                    .padding(horizontal = SignageSpacing.Space8, vertical = SignageSpacing.Space5),
            ) {
                Text(
                    text = if (uiState.isRequestingCode) "--- · ---" else uiState.pairingCodeFormatted,
                    style = SignageTypography.OtpHero,
                    color = SignageColors.TextPrimary,
                    maxLines = 1,
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(SignageSpacing.Space4),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val mins = uiState.remainingSeconds / 60
                val secs = uiState.remainingSeconds % 60
                StatusBadge(
                    label = String.format("Expira en %02d:%02d", mins, secs),
                    tone = if (uiState.remainingSeconds < 90) BadgeTone.WARNING else BadgeTone.PRIMARY,
                )
                Text(
                    text = uiState.statusMessage,
                    style = SignageTypography.TvBody,
                    color = SignageColors.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(SignageSpacing.Space3)) {
                TvFocusableButton(
                    label = "Renovar Código",
                    onClick = onRefreshCode,
                    isPrimary = true,
                )
                TvFocusableButton(
                    label = "Servidor CMS",
                    onClick = onOpenServerDialog,
                )
            }
        }

        Spacer(modifier = Modifier.width(SignageSpacing.Space8))

        // Locally generated QR Code card
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(SignageSpacing.Space2),
        ) {
            Box(
                modifier = Modifier
                    .size(SignageSpacing.QrSize)
                    .clip(RoundedCornerShape(SignageSpacing.RadiusLg))
                    .background(SignageColors.QrBackground)
                    .padding(SignageSpacing.QrPadding),
                contentAlignment = Alignment.Center,
            ) {
                if (uiState.qrBitmap != null) {
                    Image(
                        bitmap = uiState.qrBitmap,
                        contentDescription = "QR de emparejamiento",
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text(
                        text = "QR",
                        style = SignageTypography.TvHeading,
                        color = SignageColors.SurfaceApp,
                    )
                }
            }
            Text(
                text = "Escaneo rápido Backoffice",
                style = SignageTypography.TvCaption,
                color = SignageColors.TextMuted,
            )
        }
    }
}

@Composable
private fun InitialSyncCard(
    progress: Int,
    message: String,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(SignageSpacing.RadiusXl))
            .background(SignageColors.SurfacePanel)
            .border(
                SignageSpacing.BorderThin,
                SignageColors.SurfaceBorder,
                RoundedCornerShape(SignageSpacing.RadiusXl),
            )
            .padding(SignageSpacing.Space8),
        verticalArrangement = Arrangement.spacedBy(SignageSpacing.Space4),
    ) {
        Text(
            text = "Preparando Reproducción Offline-First",
            style = SignageTypography.TvTitle,
            color = SignageColors.TextPrimary,
        )
        Text(
            text = message,
            style = SignageTypography.TvBody,
            color = SignageColors.TextSecondary,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(SignageSpacing.Space3)
                .clip(RoundedCornerShape(SignageSpacing.RadiusFull))
                .background(SignageColors.SurfaceContainerDeep),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth((progress / 100f).coerceIn(0.02f, 1f))
                    .height(SignageSpacing.Space3)
                    .clip(RoundedCornerShape(SignageSpacing.RadiusFull))
                    .background(SignageColors.Primary500),
            )
        }
        Text(
            text = "$progress% completado (Verificación SHA-256)",
            style = SignageTypography.MonoCode,
            color = SignageColors.Accent400,
        )
    }
}

@Composable
private fun PairingFooter(uiState: PairingUiState) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(SignageSpacing.RadiusMd))
            .background(SignageColors.SurfacePanel)
            .border(
                SignageSpacing.BorderThin,
                SignageColors.SurfaceBorderSubtle,
                RoundedCornerShape(SignageSpacing.RadiusMd),
            )
            .padding(horizontal = SignageSpacing.Space5, vertical = SignageSpacing.Space3),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val netLabel = when (uiState.networkType) {
            NetworkType.ETHERNET -> "Ethernet"
            NetworkType.WIFI -> "Wi-Fi"
            NetworkType.UNKNOWN -> "Sin Red"
        }
        FooterItem("RED", netLabel)
        FooterItem("IP LOCAL", uiState.ipAddress)
        FooterItem("HARDWARE ID", uiState.hardwareIdShort)
        FooterItem("CMS", uiState.cmsBaseUrl.removePrefix("http://").removePrefix("https://").trimEnd('/'))
        FooterItem("APP", "v${uiState.appVersion}")
    }
}

@Composable
private fun FooterItem(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = SignageTypography.TvCaption,
            color = SignageColors.TextMuted,
        )
        Text(
            text = value,
            style = SignageTypography.MonoSmall,
            color = SignageColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CmsServerConfigModal(
    currentUrl: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by remember(currentUrl) { mutableStateOf(currentUrl) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SignageColors.OverlayScrim),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(SignageSpacing.IdentifyCardMaxWidth)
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
            Text(
                text = "Dirección del Servidor CMS",
                style = SignageTypography.TvHeading,
                color = SignageColors.TextPrimary,
            )
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                singleLine = true,
                textStyle = SignageTypography.MonoCode,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = SignageColors.TextPrimary,
                    unfocusedTextColor = SignageColors.TextPrimary,
                    focusedBorderColor = SignageColors.Primary500,
                    unfocusedBorderColor = SignageColors.SurfaceBorder,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(SignageSpacing.Space3),
            ) {
                TvFocusableButton(
                    label = "Guardar",
                    onClick = { onSave(draft) },
                    isPrimary = true,
                    modifier = Modifier.weight(1f),
                )
                TvFocusableButton(
                    label = "Cancelar",
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

