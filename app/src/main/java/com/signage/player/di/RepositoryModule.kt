package com.signage.player.di

import com.signage.player.data.repository.AppUpdateRepositoryImpl
import com.signage.player.data.repository.DeviceConfigRepositoryImpl
import com.signage.player.data.repository.MediaCacheRepositoryImpl
import com.signage.player.data.repository.PairingRepositoryImpl
import com.signage.player.data.repository.PlaylistRepositoryImpl
import com.signage.player.data.repository.TelemetryRepositoryImpl
import com.signage.player.domain.repository.AppUpdateRepository
import com.signage.player.domain.repository.DeviceConfigRepository
import com.signage.player.domain.repository.MediaCacheRepository
import com.signage.player.domain.repository.PairingRepository
import com.signage.player.domain.repository.PlaylistRepository
import com.signage.player.domain.repository.TelemetryRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds @Singleton
    abstract fun bindPairingRepository(impl: PairingRepositoryImpl): PairingRepository

    @Binds @Singleton
    abstract fun bindDeviceConfigRepository(impl: DeviceConfigRepositoryImpl): DeviceConfigRepository

    @Binds @Singleton
    abstract fun bindPlaylistRepository(impl: PlaylistRepositoryImpl): PlaylistRepository

    @Binds @Singleton
    abstract fun bindMediaCacheRepository(impl: MediaCacheRepositoryImpl): MediaCacheRepository

    @Binds @Singleton
    abstract fun bindTelemetryRepository(impl: TelemetryRepositoryImpl): TelemetryRepository

    @Binds @Singleton
    abstract fun bindAppUpdateRepository(impl: AppUpdateRepositoryImpl): AppUpdateRepository
}

