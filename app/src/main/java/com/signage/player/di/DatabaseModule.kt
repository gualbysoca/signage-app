package com.signage.player.di

import android.content.Context
import androidx.room.Room
import com.signage.player.data.local.SignageDatabase
import com.signage.player.data.local.dao.CachedMediaDao
import com.signage.player.data.local.dao.ManifestDao
import com.signage.player.data.local.dao.TelemetryDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideSignageDatabase(@ApplicationContext context: Context): SignageDatabase =
        Room.databaseBuilder(
            context,
            SignageDatabase::class.java,
            "signage_player.db",
        )
            .fallbackToDestructiveMigration()
            .build()

    @Provides
    fun provideManifestDao(db: SignageDatabase): ManifestDao = db.manifestDao()

    @Provides
    fun provideCachedMediaDao(db: SignageDatabase): CachedMediaDao = db.cachedMediaDao()

    @Provides
    fun provideTelemetryDao(db: SignageDatabase): TelemetryDao = db.telemetryDao()
}

