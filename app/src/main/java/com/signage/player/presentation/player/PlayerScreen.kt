package com.signage.player.presentation.player

import android.annotation.SuppressLint
import android.view.LayoutInflater
import android.view.ViewGroup
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.signage.player.R
import com.signage.player.core.config.AppConfig
import com.signage.player.core.designsystem.SignageColors
import com.signage.player.core.designsystem.SignageSpacing
import com.signage.player.core.designsystem.SignageTypography
import com.signage.player.core.wrappers.MediaPlaybackWrapper
import com.signage.player.domain.model.TickerConfig
import com.signage.player.domain.model.TransitionEffect
import com.signage.player.presentation.components.BadgeTone
import com.signage.player.presentation.components.MetricRow
import com.signage.player.presentation.components.RotatableStageContainer
import com.signage.player.presentation.components.StatusBadge
import kotlin.math.roundToInt

@Composable
fun PlayerScreen(
    uiState: PlayerUiState,
    mediaPlayback: MediaPlaybackWrapper,
) {
    if (uiState.isSleeping) {
        // Night / Power Saving Mode: Pure #000000 black layer with decoders released
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(SignageColors.PureBlack)
        )
        return
    }

    RotatableStageContainer(
        orientation = uiState.orientation,
        modifier = Modifier
            .fillMaxSize()
            .background(SignageColors.PureBlack),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(SignageColors.PureBlack),
            ) {
                // Layer 1: Standby background when offline with no cached playlist yet
                if (uiState.activeLayer == ActiveStageLayer.STANDBY && !uiState.showImageLayerOnTop) {
                    StandbyStageLayer(
                        deviceName = uiState.standbyDeviceName,
                        storeName = uiState.standbyStoreName,
                    )
                }

                // Layer 2: Single hardware-accelerated Media3 ExoPlayer SurfaceView
                VideoSurfaceLayer(
                    mediaPlayback = mediaPlayback,
                    visible = uiState.activeLayer == ActiveStageLayer.VIDEO || uiState.showImageLayerOnTop,
                )

                // Layer 3: Double-buffered pre-decoded Image stage (stays on top until onRenderedFirstFrame)
                ImageStageLayer(
                    bufferA = uiState.imageBufferA,
                    bufferB = uiState.imageBufferB,
                    useBufferA = uiState.useBufferA,
                    visible = uiState.activeLayer == ActiveStageLayer.IMAGE || uiState.showImageLayerOnTop,
                    transition = uiState.activeTransition,
                )

                // Layer 4: Isolated WebView for lightweight HTML5 price boards / widgets
                if (uiState.activeLayer == ActiveStageLayer.WEB_URL && !uiState.activeWebUrl.isNullOrBlank()) {
                    WebStageLayer(url = uiState.activeWebUrl)
                }
            }

            // Optional L-Bar bottom Ticker Overlay
            if (uiState.tickerConfig.enabled) {
                TickerOverlayLayer(
                    config = uiState.tickerConfig,
                    clockLabel = uiState.clockLabel,
                )
            }
        }

        // IDENTIFY_SCREEN remote command overlay (10s)
        AnimatedVisibility(
            visible = uiState.identifyInfo != null,
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(250)),
        ) {
            uiState.identifyInfo?.let { info ->
                IdentifyScreenOverlay(info)
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoSurfaceLayer(
    mediaPlayback: MediaPlaybackWrapper,
    visible: Boolean,
) {
    AndroidView(
        modifier = Modifier
            .fillMaxSize()
            .alpha(if (visible) 1f else 0f),
        factory = { context ->
            (LayoutInflater.from(context).inflate(
                R.layout.player_texture_view,
                null,
                false,
            ) as PlayerView).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                useController = false
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                setKeepContentOnPlayerReset(true)
                setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                mediaPlayback.attachPlayerView(this)
            }
        },
        update = { view ->
            mediaPlayback.attachPlayerView(view)
        },
        onRelease = { view ->
            mediaPlayback.detachPlayerView(view)
        },
    )
}

@Composable
private fun ImageStageLayer(
    bufferA: androidx.compose.ui.graphics.ImageBitmap?,
    bufferB: androidx.compose.ui.graphics.ImageBitmap?,
    useBufferA: Boolean,
    visible: Boolean,
    transition: TransitionEffect,
) {
    val fadeMs = if (transition == TransitionEffect.CROSSFADE) AppConfig.CROSSFADE_DURATION_MS else 0
    val layerAlpha by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = fadeMs),
        label = "imageLayerAlpha",
    )
    val slotAAlpha by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (useBufferA) 1f else 0f,
        animationSpec = tween(durationMillis = fadeMs),
        label = "slotAAlpha",
    )

    if (layerAlpha <= 0.01f && !visible) return

    Box(
        modifier = Modifier
            .fillMaxSize()
            .alpha(layerAlpha)
            .background(SignageColors.PureBlack),
    ) {
        if (bufferB != null) {
            Image(
                bitmap = bufferB,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(1f - slotAAlpha),
            )
        }
        if (bufferA != null) {
            Image(
                bitmap = bufferA,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(slotAAlpha),
            )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebStageLayer(url: String) {
    var webViewRef: WebView? = remember { null }
    DisposableEffect(url) {
        onDispose {
            webViewRef?.stopLoading()
            webViewRef?.destroy()
            webViewRef = null
        }
    }
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { context ->
            WebView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                setBackgroundColor(android.graphics.Color.BLACK)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.cacheMode = WebSettings.LOAD_DEFAULT
                settings.mediaPlaybackRequiresUserGesture = false
                webViewClient = WebViewClient()
                loadUrl(url)
                webViewRef = this
            }
        },
        update = { webView ->
            if (webView.url != url) {
                webView.loadUrl(url)
            }
        },
    )
}

@Composable
private fun StandbyStageLayer(
    deviceName: String,
    storeName: String,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SignageColors.SurfaceApp)
            .padding(
                horizontal = SignageSpacing.OverscanHorizontal,
                vertical = SignageSpacing.OverscanVertical,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(SignageSpacing.RadiusXl))
                .background(SignageColors.SurfacePanel)
                .border(
                    SignageSpacing.BorderThin,
                    SignageColors.SurfaceBorder,
                    RoundedCornerShape(SignageSpacing.RadiusXl),
                )
                .padding(SignageSpacing.Space8),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(SignageSpacing.Space3),
        ) {
            StatusBadge(label = "EN ESPERA DE PAUTA", tone = BadgeTone.INFO)
            Text(
                text = deviceName.ifBlank { "Pantalla Digital Signage" },
                style = SignageTypography.TvTitle,
                color = SignageColors.TextPrimary,
            )
            if (storeName.isNotBlank()) {
                Text(
                    text = storeName,
                    style = SignageTypography.TvSubtitle,
                    color = SignageColors.TextSecondary,
                )
            }
        }
    }
}

@Composable
private fun TickerOverlayLayer(
    config: TickerConfig,
    clockLabel: String,
) {
    val combinedText = remember(config.messages) {
        config.messages.filter { it.isNotBlank() }.joinToString("   •   ")
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(SignageSpacing.TickerHeight)
            .background(SignageColors.SurfacePanel)
            .border(SignageSpacing.BorderThin, SignageColors.SurfaceBorderSubtle)
            .padding(horizontal = SignageSpacing.Space6),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .clipToBounds(),
            contentAlignment = Alignment.CenterStart,
        ) {
            val containerWidthPx = with(LocalDensity.current) { maxWidth.toPx() }
            var offsetPx by remember(combinedText) { mutableFloatStateOf(containerWidthPx) }
            val speed = config.speedPxPerSec.coerceIn(20, 240).toFloat()

            LaunchedEffect(combinedText, containerWidthPx, speed) {
                if (combinedText.isBlank()) return@LaunchedEffect
                var lastNanos = withFrameNanos { it }
                val approxTextWidthPx = combinedText.length * 14f + 120f
                offsetPx = containerWidthPx
                while (true) {
                    val nowNanos = withFrameNanos { it }
                    val dtSeconds = ((nowNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.1f)
                    lastNanos = nowNanos
                    offsetPx -= speed * dtSeconds
                    if (offsetPx < -approxTextWidthPx) {
                        offsetPx = containerWidthPx
                    }
                }
            }

            Text(
                text = combinedText,
                style = SignageTypography.TickerText,
                color = SignageColors.TextPrimary,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.offset { IntOffset(offsetPx.roundToInt(), 0) },
            )
        }

        if (config.showClock && clockLabel.isNotBlank()) {
            Spacer(modifier = Modifier.width(SignageSpacing.Space4))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(SignageSpacing.RadiusMd))
                    .background(SignageColors.Primary500)
                    .padding(horizontal = SignageSpacing.Space4, vertical = SignageSpacing.Space2),
            ) {
                Text(
                    text = clockLabel,
                    style = SignageTypography.MonoCode,
                    color = SignageColors.TextOnPrimary,
                )
            }
        }
    }
}

@Composable
private fun IdentifyScreenOverlay(info: IdentifyCardInfo) {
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
                .width(SignageSpacing.IdentifyCardMaxWidth)
                .clip(RoundedCornerShape(SignageSpacing.RadiusXl))
                .background(SignageColors.SurfacePanel)
                .border(
                    SignageSpacing.FocusBorderWidth,
                    SignageColors.Primary500,
                    RoundedCornerShape(SignageSpacing.RadiusXl),
                )
                .padding(SignageSpacing.Space6),
            verticalArrangement = Arrangement.spacedBy(SignageSpacing.Space3),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusBadge(label = "IDENTIFICADOR DE PANTALLA", tone = BadgeTone.PRIMARY)
                Text(
                    text = "10s",
                    style = SignageTypography.MonoSmall,
                    color = SignageColors.Accent400,
                )
            }
            Text(
                text = info.deviceName,
                style = SignageTypography.TvTitle,
                color = SignageColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            MetricRow(label = "Tienda", value = info.storeName)
            MetricRow(label = "Dirección IP", value = info.ipAddress, monoValue = true)
            MetricRow(label = "Orientación", value = "${info.orientationDegrees}°", monoValue = true)
            MetricRow(label = "Playlist Activa", value = "v${info.playlistVersion}", monoValue = true)
            MetricRow(label = "Versión App", value = "v${info.appVersion}", monoValue = true)
        }
    }
}

