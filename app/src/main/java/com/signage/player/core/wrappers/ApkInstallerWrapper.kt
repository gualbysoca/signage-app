package com.signage.player.core.wrappers

import com.signage.player.domain.model.ApkInstallOutcome
import java.io.File

/**
 * Agnostic APK package installation wrapper:
 * - Silent unattended session install when provisioned as Device Owner (Kiosk mode).
 * - Standard FileProvider + PackageInstaller intent on regular Android TV devices.
 */
interface ApkInstallerWrapper {
    fun isDeviceOwner(): Boolean
    fun canRequestPackageInstalls(): Boolean
    fun openUnknownSourcesSettings(): Boolean
    fun installApk(apkFile: File): ApkInstallOutcome
}

