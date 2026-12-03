package com.signage.player.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.signage.player.presentation.MainActivity

/**
 * Auto-launches the Signage Player immediately after Xiaomi TV Box S power-on or APK replacement.
 */
class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val supported = action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == "android.intent.action.QUICKBOOT_POWERON" ||
            action == "com.htc.intent.action.QUICKBOOT_POWERON"

        if (!supported) return

        runCatching { WatchdogForegroundService.start(context) }

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        runCatching { context.startActivity(launchIntent) }
    }
}

