package com.signage.player.di

import com.signage.player.core.config.AndroidAppLogger
import com.signage.player.core.config.AppLogger
import com.signage.player.core.config.ServerTimeSyncClock
import com.signage.player.core.config.TrustedClock
import com.signage.player.core.wrappers.AndroidApkInstallerWrapper
import com.signage.player.core.wrappers.AndroidKeystoreCryptoWrapper
import com.signage.player.core.wrappers.ApkInstallerWrapper
import com.signage.player.core.wrappers.AndroidNetworkMonitorWrapper
import com.signage.player.core.wrappers.AndroidSystemMetricsWrapper
import com.signage.player.core.wrappers.CoilImageLoaderWrapper
import com.signage.player.core.wrappers.CryptoStorageWrapper
import com.signage.player.core.wrappers.ExoPlayerMediaWrapper
import com.signage.player.core.wrappers.FileHashStorageWrapper
import com.signage.player.core.wrappers.ImageLoaderWrapper
import com.signage.player.core.wrappers.MediaDownloaderWrapper
import com.signage.player.core.wrappers.MediaPlaybackWrapper
import com.signage.player.core.wrappers.NetworkMonitorWrapper
import com.signage.player.core.wrappers.OkHttpMediaDownloaderWrapper
import com.signage.player.core.wrappers.PixelCopySnapshotWrapper
import com.signage.player.core.wrappers.QrCodeGeneratorWrapper
import com.signage.player.core.wrappers.Sha256FileStorageWrapper
import com.signage.player.core.wrappers.SnapshotCaptureWrapper
import com.signage.player.core.wrappers.SystemMetricsWrapper
import com.signage.player.core.wrappers.ZxingQrCodeWrapper
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class CoreWrappersModule {

    @Binds @Singleton
    abstract fun bindAppLogger(impl: AndroidAppLogger): AppLogger

    @Binds @Singleton
    abstract fun bindTrustedClock(impl: ServerTimeSyncClock): TrustedClock

    @Binds @Singleton
    abstract fun bindCryptoStorage(impl: AndroidKeystoreCryptoWrapper): CryptoStorageWrapper

    @Binds @Singleton
    abstract fun bindFileHashStorage(impl: Sha256FileStorageWrapper): FileHashStorageWrapper

    @Binds @Singleton
    abstract fun bindMediaDownloader(impl: OkHttpMediaDownloaderWrapper): MediaDownloaderWrapper

    @Binds @Singleton
    abstract fun bindImageLoader(impl: CoilImageLoaderWrapper): ImageLoaderWrapper

    @Binds @Singleton
    abstract fun bindMediaPlayback(impl: ExoPlayerMediaWrapper): MediaPlaybackWrapper

    @Binds @Singleton
    abstract fun bindNetworkMonitor(impl: AndroidNetworkMonitorWrapper): NetworkMonitorWrapper

    @Binds @Singleton
    abstract fun bindSystemMetrics(impl: AndroidSystemMetricsWrapper): SystemMetricsWrapper

    @Binds @Singleton
    abstract fun bindQrGenerator(impl: ZxingQrCodeWrapper): QrCodeGeneratorWrapper

    @Binds @Singleton
    abstract fun bindSnapshotCapture(impl: PixelCopySnapshotWrapper): SnapshotCaptureWrapper

    @Binds @Singleton
    abstract fun bindApkInstaller(impl: AndroidApkInstallerWrapper): ApkInstallerWrapper
}

