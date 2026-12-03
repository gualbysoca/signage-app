package com.signage.player.core.wrappers

/**
 * Agnostic encryption wrapper for sensitive device credentials (`api_token`).
 */
interface CryptoStorageWrapper {
    fun encrypt(plainText: String): String
    fun decrypt(cipherTextBase64: String): String?
}

