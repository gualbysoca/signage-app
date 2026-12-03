package com.signage.player.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import com.signage.player.data.local.dao.CachedMediaDao
import com.signage.player.data.local.dao.ManifestDao
import com.signage.player.data.local.dao.TelemetryDao
import com.signage.player.data.local.entity.CachedMediaEntity
import com.signage.player.data.local.entity.DiagnosticErrorEntity
import com.signage.player.data.local.entity.ManifestEntity
import com.signage.player.data.local.entity.ProofOfPlayEntity
import com.signage.player.data.local.entity.ScheduleEntity
import com.signage.player.data.local.entity.ScheduleItemEntity

@Database(
    entities = [
        ManifestEntity::class,
        ScheduleEntity::class,
        ScheduleItemEntity::class,
        CachedMediaEntity::class,
        ProofOfPlayEntity::class,
        DiagnosticErrorEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class SignageDatabase : RoomDatabase() {
    abstract fun manifestDao(): ManifestDao
    abstract fun cachedMediaDao(): CachedMediaDao
    abstract fun telemetryDao(): TelemetryDao
}

