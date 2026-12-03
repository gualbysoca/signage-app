package com.signage.player.core.config

import java.net.URI

/**
 * Normalizes CMS base URLs so OpenAPI-generated Retrofit routes (which already start with `api/v1/devices/...`)
 * never produce double `/api/v1/api/v1/...` paths, and rewrites localhost/127.0.0.1 asset URLs from local Docker
 * storage drivers to the reachable CMS host when running on physical Android TV hardware.
 */
object CmsBaseUrlNormalizer {

    fun normalizeBaseUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return "https://signage-dev.simpler.bo/"

        val withScheme = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "http://$trimmed"
        }

        val withoutTrailingSlash = withScheme.trimEnd('/')
        val strippedApiPrefix = when {
            withoutTrailingSlash.endsWith("/api/v1", ignoreCase = true) ->
                withoutTrailingSlash.dropLast("/api/v1".length)
            withoutTrailingSlash.endsWith("/api", ignoreCase = true) ->
                withoutTrailingSlash.dropLast("/api".length)
            else -> withoutTrailingSlash
        }
        return "${strippedApiPrefix.trimEnd('/')}/"
    }

    fun resolveDownloadUrl(rawDownloadUrl: String, activeCmsBaseUrl: String): String {
        val trimmed = rawDownloadUrl.trim()
        if (trimmed.isEmpty()) return trimmed

        if (trimmed.startsWith("/")) {
            return normalizeBaseUrl(activeCmsBaseUrl).trimEnd('/') + trimmed
        }

        return try {
            val assetUri = URI(trimmed)
            val cmsUri = URI(normalizeBaseUrl(activeCmsBaseUrl))
            val host = assetUri.host?.lowercase() ?: return trimmed
            val isLoopback = host == "localhost" || host == "127.0.0.1" || host == "::1"
            if (!isLoopback || cmsUri.host.isNullOrBlank()) {
                return trimmed
            }
            URI(
                cmsUri.scheme ?: assetUri.scheme,
                assetUri.userInfo,
                cmsUri.host,
                cmsUri.port,
                assetUri.path,
                assetUri.query,
                assetUri.fragment,
            ).toString()
        } catch (_: Exception) {
            trimmed
        }
    }
}

