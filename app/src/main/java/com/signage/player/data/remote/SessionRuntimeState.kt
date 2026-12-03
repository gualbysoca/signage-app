package com.signage.player.data.remote

import com.signage.player.core.config.AppConfig
import com.signage.player.core.config.CmsBaseUrlNormalizer
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Thread-safe in-memory holder for Bearer token & dynamic CMS base URL, synchronized with DataStore.
 */
@Singleton
class SessionRuntimeState @Inject constructor() {
    private val tokenRef = AtomicReference<String?>(null)
    private val baseUrlRef = AtomicReference(AppConfig.defaultCmsBaseUrl)

    private val _tokenRevokedEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val tokenRevokedEvents: SharedFlow<Unit> = _tokenRevokedEvents.asSharedFlow()

    fun setToken(token: String?) {
        tokenRef.set(token?.takeIf { it.isNotBlank() })
    }

    fun getToken(): String? = tokenRef.get()

    fun setBaseUrl(rawUrl: String) {
        baseUrlRef.set(CmsBaseUrlNormalizer.normalizeBaseUrl(rawUrl))
    }

    fun getBaseUrl(): String = baseUrlRef.get()

    fun notifyTokenRevoked() {
        tokenRef.set(null)
        _tokenRevokedEvents.tryEmit(Unit)
    }
}

