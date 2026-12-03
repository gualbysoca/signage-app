package com.signage.player.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.signage.player.data.local.entity.ManifestEntity
import com.signage.player.data.local.entity.ScheduleEntity
import com.signage.player.data.local.entity.ScheduleItemEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ManifestDao {

    @Query("SELECT * FROM manifests WHERE isActive = 1 ORDER BY version DESC LIMIT 1")
    fun observeActiveManifest(): Flow<ManifestEntity?>

    @Query("SELECT * FROM manifests WHERE isActive = 1 ORDER BY version DESC LIMIT 1")
    suspend fun getActiveManifest(): ManifestEntity?

    @Query("SELECT * FROM schedules WHERE manifestVersion = :version ORDER BY priorityWeight DESC")
    suspend fun getSchedulesForVersion(version: Int): List<ScheduleEntity>

    @Query("SELECT * FROM schedule_items WHERE manifestVersion = :version ORDER BY orderIndex ASC")
    suspend fun getItemsForVersion(version: Int): List<ScheduleItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertManifest(manifest: ManifestEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSchedules(schedules: List<ScheduleEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItems(items: List<ScheduleItemEntity>)

    @Query("UPDATE manifests SET isActive = 0 WHERE isActive = 1")
    suspend fun deactivateAllManifests()

    @Query("DELETE FROM manifests WHERE version != :keepVersion")
    suspend fun deleteOldManifests(keepVersion: Int)

    @Query("DELETE FROM schedules WHERE manifestVersion != :keepVersion")
    suspend fun deleteOldSchedules(keepVersion: Int)

    @Query("DELETE FROM schedule_items WHERE manifestVersion != :keepVersion")
    suspend fun deleteOldItems(keepVersion: Int)

    @Query("DELETE FROM manifests")
    suspend fun clearManifests()

    @Query("DELETE FROM schedules")
    suspend fun clearSchedules()

    @Query("DELETE FROM schedule_items")
    suspend fun clearItems()

    @Transaction
    suspend fun activateManifestTransactionally(
        manifest: ManifestEntity,
        schedules: List<ScheduleEntity>,
        items: List<ScheduleItemEntity>,
    ) {
        deactivateAllManifests()
        insertManifest(manifest.copy(isActive = true))
        deleteOldSchedules(manifest.version)
        deleteOldItems(manifest.version)
        insertSchedules(schedules)
        insertItems(items)
        deleteOldManifests(manifest.version)
    }

    @Transaction
    suspend fun clearAll() {
        clearItems()
        clearSchedules()
        clearManifests()
    }
}

