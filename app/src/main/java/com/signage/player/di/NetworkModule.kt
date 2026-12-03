package com.signage.player.di

import com.signage.player.core.config.AppConfig
import com.signage.player.data.remote.AuthTokenInterceptor
import com.signage.player.data.remote.DynamicBaseUrlInterceptor
import com.signage.player.data.remote.PairPendingConverterFactory
import com.signage.player.generated.api.DevicesAndroidTVPlayerApi
import com.signage.player.generated.infrastructure.Serializer
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.converter.scalars.ScalarsConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Named
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        serializersModule = Serializer.kotlinxSerializationAdapters
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
        explicitNulls = false
    }

    @Provides
    @Singleton
    @Named("apiClient")
    fun provideApiOkHttpClient(
        dynamicBaseUrlInterceptor: DynamicBaseUrlInterceptor,
        authTokenInterceptor: AuthTokenInterceptor,
    ): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(dynamicBaseUrlInterceptor)
        .addInterceptor(authTokenInterceptor)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    @Provides
    @Singleton
    @Named("mediaDownloadClient")
    fun provideMediaDownloadOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    @Provides
    @Singleton
    fun provideRetrofit(
        @Named("apiClient") okHttpClient: OkHttpClient,
        json: Json,
    ): Retrofit {
        val contentType = "application/json; charset=utf-8".toMediaType()
        val kotlinxFactory = json.asConverterFactory(contentType)
        return Retrofit.Builder()
            .baseUrl(AppConfig.defaultCmsBaseUrl)
            .client(okHttpClient)
            .addConverterFactory(ScalarsConverterFactory.create())
            .addConverterFactory(PairPendingConverterFactory(json, kotlinxFactory))
            .build()
    }

    @Provides
    @Singleton
    fun provideDevicesApi(retrofit: Retrofit): DevicesAndroidTVPlayerApi =
        retrofit.create(DevicesAndroidTVPlayerApi::class.java)
}

