package com.signage.player.core.wrappers

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.View
import android.view.Window
import com.signage.player.core.config.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.lang.ref.WeakReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

@Singleton
class PixelCopySnapshotWrapper @Inject constructor(
    private val logger: AppLogger,
) : SnapshotCaptureWrapper {

    private var activityRef: WeakReference<Activity>? = null

    override fun registerHostActivity(activity: Activity) {
        activityRef = WeakReference(activity)
    }

    override suspend fun captureScreenJpegBase64(surfaceView: SurfaceView?): String? {
        val composedBitmap = withContext(Dispatchers.Main) {
            val activity = activityRef?.get() ?: return@withContext null
            val window = activity.window ?: return@withContext null
            val rootView = window.decorView.rootView ?: return@withContext null
            if (rootView.width <= 0 || rootView.height <= 0) return@withContext null

            val targetW = rootView.width.coerceAtMost(MAX_SNAPSHOT_WIDTH)
            val targetH = ((rootView.height.toFloat() / rootView.width.toFloat()) * targetW)
                .toInt()
                .coerceAtLeast(1)

            captureComposedSnapshot(
                window = window,
                rootView = rootView,
                surfaceView = surfaceView,
                targetW = targetW,
                targetH = targetH,
            )
        } ?: return null

        return withContext(Dispatchers.Default) {
            try {
                ByteArrayOutputStream().use { baos ->
                    composedBitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, baos)
                    Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                }
            } finally {
                composedBitmap.recycle()
            }
        }
    }

    private suspend fun captureComposedSnapshot(
        window: Window,
        rootView: View,
        surfaceView: SurfaceView?,
        targetW: Int,
        targetH: Int,
    ): Bitmap? = withContext(Dispatchers.Main) {
        val scaleX = targetW.toFloat() / rootView.width.toFloat()
        val scaleY = targetH.toFloat() / rootView.height.toFloat()

        // 1. Capture Window layer (Compose UI: Ticker, Clock, Images, Overlays)
        val baseBitmap = captureWindowPixelCopy(window, targetW, targetH)
            ?: captureSoftwareFallback(rootView, targetW, targetH)
            ?: return@withContext null

        // 2. If a hardware video SurfaceView is active & valid, capture its decoded frame and composite it
        if (surfaceView != null &&
            surfaceView.isShown &&
            surfaceView.width > 0 &&
            surfaceView.height > 0 &&
            surfaceView.holder.surface.isValid
        ) {
            val videoW = (surfaceView.width * scaleX).toInt().coerceAtLeast(1)
            val videoH = (surfaceView.height * scaleY).toInt().coerceAtLeast(1)
            val videoBitmap = captureSurfacePixelCopy(surfaceView, videoW, videoH)
            if (videoBitmap != null) {
                try {
                    drawVideoOntoWindowBitmap(
                        baseBitmap = baseBitmap,
                        videoBitmap = videoBitmap,
                        rootView = rootView,
                        surfaceView = surfaceView,
                        scaleX = scaleX,
                        scaleY = scaleY,
                    )
                } finally {
                    videoBitmap.recycle()
                }
            }
        }

        baseBitmap
    }

    private fun drawVideoOntoWindowBitmap(
        baseBitmap: Bitmap,
        videoBitmap: Bitmap,
        rootView: View,
        surfaceView: SurfaceView,
        scaleX: Float,
        scaleY: Float,
    ) {
        val canvas = Canvas(baseBitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        val (viewToRootMatrix, hasNonIdentityTransform, reachedRoot) =
            computeViewToRootMatrix(surfaceView, rootView)

        if (reachedRoot && hasNonIdentityTransform) {
            // Preserves 90° / 180° / 270° RotatableStageContainer transforms accurately
            canvas.save()
            canvas.scale(scaleX, scaleY)
            canvas.concat(viewToRootMatrix)
            canvas.drawBitmap(
                videoBitmap,
                null,
                RectF(0f, 0f, surfaceView.width.toFloat(), surfaceView.height.toFloat()),
                paint,
            )
            canvas.restore()
            return
        }

        val loc = IntArray(2)
        surfaceView.getLocationInWindow(loc)
        val destRect = RectF(
            loc[0] * scaleX,
            loc[1] * scaleY,
            (loc[0] + surfaceView.width) * scaleX,
            (loc[1] + surfaceView.height) * scaleY,
        )
        canvas.drawBitmap(videoBitmap, null, destRect, paint)
    }

    private fun computeViewToRootMatrix(target: View, rootView: View): Triple<Matrix, Boolean, Boolean> {
        val matrix = Matrix()
        var hasCustomTransform = false
        var current: View? = target
        while (current != null && current !== rootView) {
            if (!current.matrix.isIdentity) {
                matrix.postConcat(current.matrix)
                hasCustomTransform = true
            }
            matrix.postTranslate(
                (current.left - current.scrollX).toFloat(),
                (current.top - current.scrollY).toFloat(),
            )
            current = current.parent as? View
        }
        return Triple(matrix, hasCustomTransform, current === rootView)
    }

    private suspend fun captureWindowPixelCopy(
        window: Window,
        width: Int,
        height: Int,
    ): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val copied = suspendCancellableCoroutine { cont ->
            val handler = Handler(Looper.getMainLooper())
            try {
                PixelCopy.request(window, bitmap, { result ->
                    if (cont.isActive) cont.resume(result == PixelCopy.SUCCESS)
                }, handler)
            } catch (t: Throwable) {
                logger.w(TAG, "WINDOW_PIXEL_COPY_ERR", "Window PixelCopy failed: ${t.message}", t)
                if (cont.isActive) cont.resume(false)
            }
        }
        return if (copied) {
            bitmap
        } else {
            bitmap.recycle()
            null
        }
    }

    private suspend fun captureSurfacePixelCopy(
        surfaceView: SurfaceView,
        width: Int,
        height: Int,
    ): Bitmap? {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val copied = suspendCancellableCoroutine { cont ->
            val handler = Handler(Looper.getMainLooper())
            try {
                PixelCopy.request(surfaceView, bitmap, { result ->
                    if (cont.isActive) cont.resume(result == PixelCopy.SUCCESS)
                }, handler)
            } catch (t: Throwable) {
                logger.w(TAG, "SURFACE_PIXEL_COPY_ERR", "SurfaceView PixelCopy failed: ${t.message}", t)
                if (cont.isActive) cont.resume(false)
            }
        }
        return if (copied) {
            bitmap
        } else {
            bitmap.recycle()
            null
        }
    }

    private fun captureSoftwareFallback(
        rootView: View,
        width: Int,
        height: Int,
    ): Bitmap? = try {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(
            width.toFloat() / rootView.width.toFloat(),
            height.toFloat() / rootView.height.toFloat(),
        )
        rootView.draw(canvas)
        bitmap
    } catch (t: Throwable) {
        logger.e(TAG, "SNAPSHOT_FALLBACK_ERROR", "Software snapshot failed: ${t.message}", t)
        null
    }

    private companion object {
        const val TAG = "SnapshotCapture"
        const val MAX_SNAPSHOT_WIDTH = 960
        const val JPEG_QUALITY = 82
    }
}
