package com.signage.player.core.wrappers

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.signage.player.core.config.AppLogger
import com.signage.player.core.designsystem.SignageColors
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ZxingQrCodeWrapper @Inject constructor(
    private val logger: AppLogger,
) : QrCodeGeneratorWrapper {

    override fun generateQrBitmap(content: String, sizePx: Int): ImageBitmap? {
        if (content.isBlank()) return null
        return try {
            val hints = mapOf(
                EncodeHintType.MARGIN to 1,
                EncodeHintType.CHARACTER_SET to "UTF-8",
            )
            val bitMatrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val fgColor = SignageColors.QrForeground.toArgb()
            val bgColor = SignageColors.QrBackground.toArgb()
            val pixels = IntArray(sizePx * sizePx)
            for (y in 0 until sizePx) {
                val offset = y * sizePx
                for (x in 0 until sizePx) {
                    pixels[offset + x] = if (bitMatrix[x, y]) fgColor else bgColor
                }
            }
            Bitmap.createBitmap(pixels, sizePx, sizePx, Bitmap.Config.ARGB_8888).asImageBitmap()
        } catch (t: Throwable) {
            logger.e(TAG, "QR_GEN_ERROR", "Failed generating pairing QR: ${t.message}", t)
            null
        }
    }

    private companion object {
        const val TAG = "ZxingQrWrapper"
    }
}

