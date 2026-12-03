package com.signage.player.core.wrappers

import android.app.Activity
import android.view.SurfaceView
import java.lang.ref.WeakReference

/**
 * Agnostic screen snapshot capture wrapper supporting hardware video SurfaceView via PixelCopy
 * with safe View Canvas fallback for Image/Overlay scenes.
 */
interface SnapshotCaptureWrapper {
    fun registerHostActivity(activity: Activity)
    suspend fun captureScreenJpegBase64(surfaceView: SurfaceView?): String?
}

