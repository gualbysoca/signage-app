package com.signage.player.core.wrappers

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import coil.ImageLoader
import coil.memory.MemoryCache
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Scale
import com.signage.player.core.config.AppLogger
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CoilImageLoaderWrapper @Inject constructor(
    @ApplicationContext private val context: Context,
    private val logger: AppLogger,
) : ImageLoaderWrapper {

    private val imageLoader: ImageLoader by lazy {
        ImageLoader.Builder(context)
            .memoryCache {
                MemoryCache.Builder(context)
                    .maxSizePercent(0.15) // Conservative 15% cap for 2GB RAM Xiaomi TV Box S
                    .build()
            }
            .diskCachePolicy(CachePolicy.DISABLED) // Already cached content-addressably on disk
            .allowHardware(false) // Software bitmap enables PixelCopy & Snapshot fallback safely
            .build()
    }

    override suspend fun preloadImageBitmap(
        file: File,
        maxWidthPx: Int,
        maxHeightPx: Int,
    ): ImageBitmap? = withContext(Dispatchers.IO) {
        if (!file.exists()) return@withContext null
        return@withContext try {
            val request = ImageRequest.Builder(context)
                .data(file)
                .size(maxWidthPx, maxHeightPx)
                .scale(Scale.FIT)
                .bitmapConfig(Bitmap.Config.ARGB_8888)
                .allowHardware(false)
                .build()

            val result = imageLoader.execute(request)
            if (result is SuccessResult) {
                (result.drawable as? BitmapDrawable)?.bitmap?.asImageBitmap()
            } else {
                logger.w(TAG, "IMAGE_PRELOAD_MISS", "Failed decoding ${file.name}")
                null
            }
        } catch (t: Throwable) {
            logger.e(TAG, "IMAGE_PRELOAD_ERROR", "Image decode error for ${file.name}: ${t.message}", t)
            null
        }
    }

    override fun clearMemoryCache() {
        imageLoader.memoryCache?.clear()
    }

    private companion object {
        const val TAG = "CoilImageWrapper"
    }
}

