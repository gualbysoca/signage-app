package com.signage.player.core.wrappers

import androidx.compose.ui.graphics.ImageBitmap
import java.io.File

/**
 * Agnostic image pre-decoding wrapper (Coil underneath) for Zero-Flash RAM buffering.
 */
interface ImageLoaderWrapper {
    suspend fun preloadImageBitmap(
        file: File,
        maxWidthPx: Int = 1920,
        maxHeightPx: Int = 1080,
    ): ImageBitmap?

    fun clearMemoryCache()
}

