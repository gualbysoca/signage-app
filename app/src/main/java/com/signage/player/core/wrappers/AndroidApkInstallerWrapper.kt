package com.signage.player.core.wrappers

import android.app.PendingIntent
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.signage.player.core.config.AppConfig
import com.signage.player.core.config.AppLogger
import com.signage.player.domain.model.ApkInstallOutcome
import com.signage.player.service.ApkUpdateStatusReceiver
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileInputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AndroidApkInstallerWrapper @Inject constructor(
    @ApplicationContext private val context: Context,
    private val logger: AppLogger,
) : ApkInstallerWrapper {

    override fun isDeviceOwner(): Boolean {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        return dpm?.isDeviceOwnerApp(context.packageName) == true
    }

    override fun canRequestPackageInstalls(): Boolean {
        if (isDeviceOwner()) return true
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    override fun openUnknownSourcesSettings(): Boolean {
        val candidates = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                add(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${context.packageName}"),
                    )
                )
                add(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES))
            }
            add(Intent(Settings.ACTION_SECURITY_SETTINGS))
            add(Intent(Settings.ACTION_SETTINGS))
        }

        for (intent in candidates) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (intent.resolveActivity(context.packageManager) != null) {
                return runCatching {
                    context.startActivity(intent)
                    true
                }.getOrDefault(false)
            }
        }
        return false
    }

    override fun installApk(apkFile: File): ApkInstallOutcome {
        if (!apkFile.exists() || !apkFile.isFile) {
            return ApkInstallOutcome.Error("El archivo APK descargado no existe.")
        }

        // 1. Kiosk Device Owner: 100% silent unattended PackageInstaller session
        if (isDeviceOwner()) {
            return installSilentlyViaSession(apkFile)
        }

        // 2. Standard Android TV: check "Install unknown apps" permission first
        if (!canRequestPackageInstalls()) {
            openUnknownSourcesSettings()
            return ApkInstallOutcome.PermissionNeeded(
                "Activa «Permitir de esta fuente» para Signage Player y vuelve a pulsar Actualizar."
            )
        }

        return try {
            val apkUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile,
            )
            val intent = Intent(Intent.ACTION_VIEW)
                .setDataAndType(apkUri, AppConfig.APK_MIME_TYPE)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            ApkInstallOutcome.SystemInstallerLaunched
        } catch (t: Throwable) {
            logger.e(TAG, "APK_INSTALL_INTENT_ERR", "System installer launch failed: ${t.message}", t)
            ApkInstallOutcome.Error("No se encontró el instalador de paquetes del dispositivo.")
        }
    }

    private fun installSilentlyViaSession(apkFile: File): ApkInstallOutcome = try {
        val packageInstaller = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apkFile.length())
        }
        val sessionId = packageInstaller.createSession(params)
        packageInstaller.openSession(sessionId).use { session ->
            FileInputStream(apkFile).use { input ->
                session.openWrite("signage_update.apk", 0, apkFile.length()).use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                    session.fsync(output)
                }
            }
            val callbackIntent = Intent(context, ApkUpdateStatusReceiver::class.java)
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val pendingIntent = PendingIntent.getBroadcast(context, sessionId, callbackIntent, flags)
            session.commit(pendingIntent.intentSender)
        }
        logger.i(TAG, "Silent PackageInstaller session committed ($sessionId)")
        ApkInstallOutcome.SilentInstallCommitted
    } catch (t: Throwable) {
        logger.e(TAG, "APK_SILENT_INSTALL_ERR", "Silent install failed: ${t.message}", t)
        ApkInstallOutcome.Error("Error en instalación silenciosa: ${t.message}")
    }

    private companion object {
        const val TAG = "ApkInstaller"
    }
}

