package com.signage.player.data.remote

import com.signage.player.core.config.AppLogger
import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Attaches `Authorization: Bearer <api_token>` to authenticated device endpoints
 * and detects `401 Unauthorized` token revocation from the CMS to trigger safe unpairing.
 */
@Singleton
class AuthTokenInterceptor @Inject constructor(
    private val sessionRuntimeState: SessionRuntimeState,
    private val logger: AppLogger,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val path = original.url.encodedPath

        val isPublicPairingRoute = path.endsWith("/pairing/request") || path.endsWith("/devices/pair")
        val request = if (!isPublicPairingRoute) {
            val token = sessionRuntimeState.getToken()
            if (!token.isNullOrBlank()) {
                original.newBuilder()
                    .header("Authorization", "Bearer $token")
                    .build()
            } else {
                original
            }
        } else {
            original
        }

        val response = chain.proceed(request)
        if (!isPublicPairingRoute && response.code == 401) {
            logger.w(TAG, "DEVICE_TOKEN_REVOKED", "Received 401 Unauthorized on $path; revoking local session")
            sessionRuntimeState.notifyTokenRevoked()
        }
        return response
    }

    private companion object {
        const val TAG = "AuthTokenInterceptor"
    }
}

