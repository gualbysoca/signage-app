package com.signage.player.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.signage.player.data.local.entity.CachedMediaEntity
import com.signage.player.data.local.entity.DiagnosticErrorEntity
import com.signage.player.data.local.entity.ProofOfPlayEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CachedMediaDao {
    @Query("SELECT * FROM cached_media WHERE status = 'READY' ORDER BY verifiedAtEpochMs DESC")
    fun observeReadyAssets(): Flow<List<CachedMediaEntity>>

    @Query("SELECT * FROM cached_media WHERE sha256 = :sha256 AND status = 'READY' LIMIT 1")
    suspend fun getReadyByHash(sha256: String): CachedMediaEntity?

    @Query("SELECT sha256 FROM cached_media WHERE status = 'READY'")
    suspend fun getAllReadyHashes(): List<String>

    @Query("SELECT * FROM cached_media")
    suspend fun getAll(): List<CachedMediaEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: CachedMediaEntity)

    @Query("DELETE FROM cached_media WHERE sha256 = :sha256")
    suspend fun deleteByHash(sha256: String)
}

@Dao
interface TelemetryDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertProofOfPlay(entity: ProofOfPlayEntity)

    @Query("SELECT COUNT(*) FROM proof_of_play_queue")
    suspend fun countProofOfPlay(): Int

    @Query(
        "DELETE FROM proof_of_play_queue WHERE eventId IN (" +
            "SELECT eventId FROM proof_of_play_queue ORDER BY createdAtEpochMs ASC LIMIT :excessCount" +
            ")"
    )
    suspend fun deleteOldestProofOfPlay(excessCount: Int)

    @Query("SELECT * FROM proof_of_play_queue ORDER BY createdAtEpochMs ASC LIMIT :limit")
    suspend fun getPendingProofOfPlayBatch(limit: Int): List<ProofOfPlayEntity>

    @Query("DELETE FROM proof_of_play_queue WHERE eventId IN (:eventIds)")
    suspend fun deleteProofOfPlayByIds(eventIds: List<String>)

    @Transaction
    suspend fun enqueueWithCap(entity: ProofOfPlayEntity, maxQueueSize: Int) {
        insertProofOfPlay(entity)
        val count = countProofOfPlay()
        if (count > maxQueueSize) {
            deleteOldestProofOfPlay(count - maxQueueSize)
        }
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDiagnosticError(error: DiagnosticErrorEntity)

    @Query("SELECT * FROM diagnostic_errors ORDER BY id ASC LIMIT :limit")
    suspend fun getDiagnosticErrors(limit: Int): List<DiagnosticErrorEntity>

    @Query("SELECT * FROM diagnostic_errors ORDER BY id DESC LIMIT :limit")
    fun observeRecentDiagnosticErrors(limit: Int): Flow<List<DiagnosticErrorEntity>>

    @Query("DELETE FROM diagnostic_errors WHERE id IN (:ids)")
    suspend fun deleteDiagnosticErrorsByIds(ids: List<Long>)
}

