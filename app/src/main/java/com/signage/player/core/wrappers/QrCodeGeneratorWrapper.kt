package com.signage.player.core.wrappers

import androidx.compose.ui.graphics.ImageBitmap

interface QrCodeGeneratorWrapper {
    fun generateQrBitmap(content: String, sizePx: Int = 512): ImageBitmap?
}

