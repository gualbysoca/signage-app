package com.signage.player.service

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Optional Device Owner receiver for full Kiosk LockTask mode via:
 * `adb shell dpm set-device-owner com.signage.player/.service.SignageDeviceAdminReceiver`
 */
class SignageDeviceAdminReceiver : DeviceAdminReceiver() {
    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        Log.i("SignageDeviceAdmin", "Device Admin / Kiosk mode enabled")
    }
}

