package com.signage.player.data.repository

import android.content.Context
import com.signage.player.core.config.AppConfig
import com.signage.player.core.config.AppLogger
import com.signage.player.core.wrappers.ApkInstallerWrapper
import com.signage.player.core.wrappers.FileHashStorageWrapper
import com.signage.player.domain.model.ApkInstallOutcome
import com.signage.player.domain.model.AppRelease
import com.signage.player.domain.model.AppUpdateStatus
import com.signage.player.domain.repository.AppUpdateRepository
import com.signage.player.presentation.player.PlaybackRuntimeBridge
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

@Serializable
private data class ReleaseManifestDto(
    val versionCode: Int,
    val versionName: String,
    @SerialName("apk") val apkFileName: String,
    val sha256: String,
    val notes: String? = null,
)

@Singleton
class AppUpdateRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    @Named("mediaDownloadClient") private val httpClient: OkHttpClient,
    private val json: Json,
    private val fileHashStorage: FileHashStorageWrapper,
    private val apkInstaller: ApkInstallerWrapper,
    private val runtimeBridge: PlaybackRuntimeBridge,
    private val logger: AppLogger,
) : AppUpdateRepository {

    private val _updateStatus = MutableStateFlow<AppUpdateStatus>(AppUpdateStatus.UpToDate)
    override val updateStatus: StateFlow<AppUpdateStatus> = _updateStatus.asStateFlow()

    private val opMutex = Mutex()

    private val updatesDir: File
        get() = File(context.cacheDir, AppConfig.UPDATES_CACHE_SUBDIR).apply {
            if (!exists()) mkdirs()
        }

    override suspend fun checkForUpdate(silentOnNetworkError: Boolean): AppRelease? = opMutex.withLock {
        val current = _updateStatus.value
        if (current is AppUpdateStatus.Downloading || current is AppUpdateStatus.Installing) {
            return@withLock null
        }

        if (!silentOnNetworkError) {
            _updateStatus.value = AppUpdateStatus.Checking
        }

        return@withLock withContext(Dispatchers.IO) {
            val manifestUrl = "${AppConfig.releasesBaseUrl}${AppConfig.RELEASE_MANIFEST_FILE_NAME}?cb=${System.currentTimeMillis()}"
            val request = Request.Builder()
                .url(manifestUrl)
                .cacheControl(CacheControl.FORCE_NETWORK)
                .header("Cache-Control", "no-cache")
                .get()
                .build()

            try {
                httpClient.newCall(request).execute().use { response ->
                    if (response.code == 404) {
                        _updateStatus.value = AppUpdateStatus.UpToDate
                        return@withContext null
                    }
                    if (!response.isSuccessful) {
                        throw IOException("HTTP ${response.code} consultando version.json")
                    }
                    val bodyText = response.body?.string()
                        ?: throw IOException("Respuesta vacía en version.json")

                    val dto = json.decodeFromString(ReleaseManifestDto.serializer(), bodyText)
                    if (dto.versionCode <= AppConfig.appVersionCode) {
                        _updateStatus.value = AppUpdateStatus.UpToDate
                        return@withContext null
                    }

                    val release = AppRelease(
                        versionCode = dto.versionCode,
                        versionName = dto.versionName,
                        apkFileName = dto.apkFileName,
                        apkUrl = AppConfig.releasesBaseUrl + dto.apkFileName,
                        sha256 = dto.sha256,
                        notes = dto.notes?.takeIf { it.isNotBlank() },
                    )
                    _updateStatus.value = AppUpdateStatus.Available(release)
                    logger.i(TAG, "New APK release available: v${release.versionName} (code ${release.versionCode})")
                    release
                }
            } catch (t: Throwable) {
                if (!silentOnNetworkError) {
                    _updateStatus.value = AppUpdateStatus.Failed(
                        release = null,
                        message = "No se pudo consultar actualizaciones: ${t.message}",
                    )
                } else {
                    logger.d(TAG, "Silent update check skipped: ${t.message}")
                }
                null
            }
        }
    }

    override suspend fun downloadAndInstall(release: AppRelease) = opMutex.withLock {
        if (!apkInstaller.isDeviceOwner() && !apkInstaller.canRequestPackageInstalls()) {
            runtimeBridge.setSystemSettingsNavigationAllowed(true)
            apkInstaller.openUnknownSourcesSettings()
            _updateStatus.value = AppUpdateStatus.PermissionRequired(
                release = release,
                message = "Activa «Permitir de esta fuente» para Signage Player y vuelve a pulsar Actualizar.",
            )
            return@withLock
        }

        _updateStatus.value = AppUpdateStatus.Downloading(release, progressPercent = 0)

        val downloadedFile = try {
            downloadAndVerifyApk(release) { pct ->
                _updateStatus.value = AppUpdateStatus.Downloading(release, progressPercent = pct)
            }
        } catch (t: Throwable) {
            logger.e(TAG, "OTA_APK_DOWNLOAD_ERR", "Failed downloading update v${release.versionName}: ${t.message}", t)
            _updateStatus.value = AppUpdateStatus.Failed(
                release = release,
                message = t.message ?: "Error al descargar la actualización.",
            )
            return@withLock
        }

        _updateStatus.value = AppUpdateStatus.Installing(release)
        if (!apkInstaller.isDeviceOwner()) {
            runtimeBridge.setSystemSettingsNavigationAllowed(true)
        }

        val installOutcome = withContext(Dispatchers.Main) {
            apkInstaller.installApk(downloadedFile)
        }

        when (installOutcome) {
            ApkInstallOutcome.SilentInstallCommitted,
            ApkInstallOutcome.SystemInstallerLaunched -> {
                // Keep Available state ready in case the operator cancels the system prompt
                _updateStatus.value = AppUpdateStatus.Available(release)
            }
            is ApkInstallOutcome.PermissionNeeded -> {
                _updateStatus.value = AppUpdateStatus.PermissionRequired(release, installOutcome.message)
            }
            is ApkInstallOutcome.Error -> {
                _updateStatus.value = AppUpdateStatus.Failed(release, installOutcome.message)
            }
        }
    }

    private suspend fun downloadAndVerifyApk(
        release: AppRelease,
        onProgress: (Int) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val dir = updatesDir
        val finalFile = File(dir, "signage-${release.versionName}.apk")

        // Reuse already downloaded & verified file if present
        if (finalFile.exists() &&
            fileHashStorage.computeSha256Hex(finalFile).equals(release.sha256, ignoreCase = true)
        ) {
            onProgress(100)
            return@withContext finalFile
        }

        dir.listFiles()?.forEach { it.delete() }
        val partialFile = File(dir, "${finalFile.name}.part")

        val request = Request.Builder()
            .url(release.apkUrl)
            .cacheControl(CacheControl.FORCE_NETWORK)
            .get()
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code} descargando ${release.apkFileName}")
            }
            val body = response.body ?: throw IOException("Cuerpo vacío descargando APK")
            val totalBytes = body.contentLength()
            val buffer = ByteArray(64 * 1024)
            var written = 0L
            var lastPct = -1

            FileOutputStream(partialFile).use { output ->
                body.byteStream().use { input ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        written += read
                        if (totalBytes > 0L) {
                            val pct = ((written * 100L) / totalBytes).toInt().coerceIn(0, 99)
                            if (pct != lastPct) {
                                lastPct = pct
                                onProgress(pct)
                            }
                        }
                    }
                    output.fd.sync()
                }
            }
        }

        val actualSha = fileHashStorage.computeSha256Hex(partialFile)
        if (!actualSha.equals(release.sha256, ignoreCase = true)) {
            partialFile.delete()
            throw IOException("Verificación SHA-256 fallida en el APK descargado.")
        }

        if (!partialFile.renameTo(finalFile)) {
            throw IOException("No se pudo preparar el archivo APK en caché.")
        }
        onProgress(100)
        finalFile
    }

    private companion object {
        const val TAG = "AppUpdateRepo"
    }
}

