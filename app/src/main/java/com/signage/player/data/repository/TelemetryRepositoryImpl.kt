package com.signage.player.data.repository

import com.signage.player.core.config.AppConfig
import com.signage.player.core.config.AppLogger
import com.signage.player.core.config.TrustedClock
import com.signage.player.core.wrappers.FileHashStorageWrapper
import com.signage.player.core.wrappers.NetworkMonitorWrapper
import com.signage.player.core.wrappers.SystemMetricsWrapper
import com.signage.player.data.local.dao.TelemetryDao
import com.signage.player.data.local.entity.DiagnosticErrorEntity
import com.signage.player.data.local.entity.ProofOfPlayEntity
import com.signage.player.data.remote.SessionRuntimeState
import com.signage.player.domain.model.DiagnosticError
import com.signage.player.domain.model.HeartbeatInput
import com.signage.player.domain.model.HeartbeatOutcome
import com.signage.player.domain.model.NetworkType
import com.signage.player.domain.model.PlayerOperationalStatus
import com.signage.player.domain.model.ProofOfPlayEvent
import com.signage.player.domain.model.RemoteCommand
import com.signage.player.domain.model.RemoteCommandType
import com.signage.player.domain.repository.TelemetryRepository
import com.signage.player.generated.api.DevicesAndroidTVPlayerApi
import com.signage.player.generated.model.CommandAckRequestDto
import com.signage.player.generated.model.DeviceErrorLogDto
import com.signage.player.generated.model.DeviceSnapshotBase64RequestDto
import com.signage.player.generated.model.HeartbeatRequestDto
import com.signage.player.generated.model.ProofOfPlayBatchRequestDto
import com.signage.player.generated.model.ProofOfPlayRecordDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.math.BigDecimal
import java.util.UUID
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

@Singleton
class TelemetryRepositoryImpl @Inject constructor(
    private val api: DevicesAndroidTVPlayerApi,
    private val telemetryDao: TelemetryDao,
    private val fileHashStorage: FileHashStorageWrapper,
    private val networkMonitor: NetworkMonitorWrapper,
    private val systemMetrics: SystemMetricsWrapper,
    private val trustedClock: TrustedClock,
    private val sessionRuntimeState: SessionRuntimeState,
    @Named("mediaDownloadClient") private val rawHttpClient: OkHttpClient,
    private val logger: AppLogger,
) : TelemetryRepository {

    override suspend fun sendHeartbeat(deviceId: String, input: HeartbeatInput): HeartbeatOutcome {
        val storage = fileHashStorage.getStorageStats()
        val net = networkMonitor.currentSnapshot()
        val metrics = systemMetrics.getRuntimeMetrics()
        val pendingErrors = telemetryDao.getDiagnosticErrors(AppConfig.MAX_DIAGNOSTIC_ERRORS_PER_HEARTBEAT)

        val request = HeartbeatRequestDto(
            status = when (input.status) {
                PlayerOperationalStatus.PLAYING -> HeartbeatRequestDto.Status.PLAYING
                PlayerOperationalStatus.DOWNLOADING -> HeartbeatRequestDto.Status.DOWNLOADING
                PlayerOperationalStatus.IDLE -> HeartbeatRequestDto.Status.IDLE
                PlayerOperationalStatus.SLEEPING -> HeartbeatRequestDto.Status.SLEEPING
                PlayerOperationalStatus.ERROR -> HeartbeatRequestDto.Status.ERROR
            },
            currentPlaylistVersion = input.currentPlaylistVersion.coerceAtLeast(0),
            storageFreeBytes = storage.freeBytes.coerceAtLeast(0L),
            storageTotalBytes = storage.totalBytes.coerceAtLeast(0L),
            ramFreeMb = metrics.ramFreeMb,
            appVersion = AppConfig.appVersion,
            uptimeSeconds = metrics.uptimeSeconds.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            currentAssetId = input.currentAssetId,
            cpuTempCelsius = metrics.cpuTempCelsius?.let { BigDecimal.valueOf(it) },
            ipAddress = net.ipAddress,
            networkType = when (net.networkType) {
                NetworkType.ETHERNET -> HeartbeatRequestDto.NetworkType.ETHERNET
                NetworkType.WIFI -> HeartbeatRequestDto.NetworkType.WIFI
                NetworkType.UNKNOWN -> HeartbeatRequestDto.NetworkType.UNKNOWN
            },
            wifiRssiDbm = net.wifiRssiDbm,
            downloadProgressPercent = input.downloadProgressPercent.coerceIn(0, 100),
            lastErrors = pendingErrors.map { err ->
                DeviceErrorLogDto(
                    code = err.code.take(80),
                    message = err.message.take(500),
                    occurredAt = err.occurredAtIso,
                )
            },
        )

        val response = api.sendDeviceHeartbeat(deviceId, request)
        if (!response.isSuccessful) {
            throw IOException("HTTP ${response.code()} sending heartbeat")
        }
        val body = response.body() ?: throw IOException("Empty heartbeat response")

        if (pendingErrors.isNotEmpty()) {
            telemetryDao.deleteDiagnosticErrorsByIds(pendingErrors.map { it.id })
        }

        val remoteCmd = body.remoteCommand?.let { cmdDto ->
            RemoteCommandType.fromWire(cmdDto.type.value)?.let { cmdType ->
                RemoteCommand(
                    commandId = cmdDto.commandId,
                    type = cmdType,
                    payload = cmdDto.payload,
                )
            }
        }

        return HeartbeatOutcome(
            serverTimeUtcIso = body.serverTimeUtc,
            requirePlaylistRefresh = body.requirePlaylistRefresh,
            expectedPlaylistVersion = body.expectedPlaylistVersion,
            config = body.config.toDomain(),
            remoteCommand = remoteCmd,
        )
    }

    override suspend fun acknowledgeCommand(
        deviceId: String,
        command: RemoteCommand,
        success: Boolean,
        detail: String?,
    ) {
        val status = if (success) {
            CommandAckRequestDto.Status.EXECUTED
        } else {
            CommandAckRequestDto.Status.FAILED
        }
        val response = api.ackDeviceCommand(
            deviceId = deviceId,
            commandId = command.commandId,
            commandAckRequestDto = CommandAckRequestDto(
                status = status,
                detail = detail?.take(1000),
            ),
        )
        if (!response.isSuccessful) {
            logger.w(TAG, "COMMAND_ACK_HTTP_${response.code()}", "Failed ACK for ${command.commandId}")
        }
    }

    override suspend fun uploadSnapshotBase64(deviceId: String, base64Jpeg: String) {
        val response = api.uploadDeviceSnapshot(
            deviceId = deviceId,
            deviceSnapshotBase64RequestDto = DeviceSnapshotBase64RequestDto(
                imageBase64 = base64Jpeg,
                mimeType = DeviceSnapshotBase64RequestDto.MimeType.JPEG,
            ),
        )
        if (!response.isSuccessful) {
            throw IOException("HTTP ${response.code()} uploading device snapshot")
        }
    }

    override suspend fun enqueueProofOfPlay(event: ProofOfPlayEvent) {
        val entity = ProofOfPlayEntity(
            eventId = event.eventId,
            assetId = event.assetId,
            playlistId = event.playlistId,
            scheduleId = event.scheduleId,
            startedAtIso = event.startedAtIso,
            endedAtIso = event.endedAtIso,
            durationPlayedMs = event.durationPlayedMs.coerceAtLeast(0L),
            completed = event.completed,
            createdAtEpochMs = trustedClock.nowEpochMs(),
        )
        telemetryDao.enqueueWithCap(entity, AppConfig.MAX_PROOF_OF_PLAY_QUEUE_SIZE)
    }

    override suspend fun flushProofOfPlayBatch(deviceId: String): Int {
        var totalAccepted = 0
        while (true) {
            val batch = telemetryDao.getPendingProofOfPlayBatch(AppConfig.PROOF_OF_PLAY_BATCH_SIZE)
            if (batch.isEmpty()) break

            // Deterministic UUID from sorted event IDs guarantees idempotency across retries
            val deterministicSeed = batch.map { it.eventId }.sorted().joinToString(",")
            val batchId = UUID.nameUUIDFromBytes(deterministicSeed.toByteArray(Charsets.UTF_8)).toString()

            val request = ProofOfPlayBatchRequestDto(
                batchId = batchId,
                records = batch.map { row ->
                    ProofOfPlayRecordDto(
                        eventId = row.eventId,
                        assetId = row.assetId,
                        playlistId = row.playlistId,
                        startedAt = row.startedAtIso,
                        endedAt = row.endedAtIso,
                        durationPlayedMs = row.durationPlayedMs,
                        completed = row.completed,
                        scheduleId = row.scheduleId,
                    )
                },
            )

            val response = api.submitProofOfPlay(deviceId, request)
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code()} submitting PoP batch $batchId")
            }

            telemetryDao.deleteProofOfPlayByIds(batch.map { it.eventId })
            totalAccepted += response.body()?.acceptedCount ?: batch.size

            if (batch.size < AppConfig.PROOF_OF_PLAY_BATCH_SIZE) break
        }
        return totalAccepted
    }

    override suspend fun enqueueDiagnosticError(code: String, message: String) {
        telemetryDao.insertDiagnosticError(
            DiagnosticErrorEntity(
                code = code.take(80),
                message = message.take(500),
                occurredAtIso = trustedClock.nowIsoUtc(),
            )
        )
    }

    override fun observeRecentErrors(limit: Int): Flow<List<DiagnosticError>> =
        telemetryDao.observeRecentDiagnosticErrors(limit).map { rows ->
            rows.map {
                DiagnosticError(
                    id = it.id,
                    code = it.code,
                    message = it.message,
                    occurredAtIso = it.occurredAtIso,
                )
            }
        }

    override suspend fun pingCmsLatencyMs(): Long? = withContext(Dispatchers.IO) {
        val baseUrl = sessionRuntimeState.getBaseUrl().trimEnd('/')
        val request = Request.Builder().url("$baseUrl/health").get().build()
        val start = systemMetrics.elapsedRealtimeMs()
        return@withContext try {
            rawHttpClient.newCall(request).execute().use { resp ->
                if (resp.code in 200..499) {
                    (systemMetrics.elapsedRealtimeMs() - start).coerceAtLeast(1L)
                } else {
                    null
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    private companion object {
        const val TAG = "TelemetryRepo"
    }
}

