package com.remotecamera.sharing.security

import java.security.SecureRandom
import java.util.Base64

/**
 * Generates and validates cryptographically secure, short-lived session tokens
 * used to authorize WebRTC signaling and camera-sharing sessions.
 */
object SessionTokenManager {
    private const val TOKEN_BYTE_LENGTH = 32
    const val DEFAULT_INVITATION_TTL_MS = 5 * 60 * 1000L // 5 minutes
    const val DEFAULT_SESSION_TTL_MS = 30 * 60 * 1000L // 30 minutes

    private val secureRandom = SecureRandom()

    fun generateToken(): String {
        val bytes = ByteArray(TOKEN_BYTE_LENGTH)
        secureRandom.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun computeExpiry(ttlMs: Long = DEFAULT_SESSION_TTL_MS, nowMillis: Long = System.currentTimeMillis()): Long {
        return nowMillis + ttlMs
    }

    fun isValid(
        expectedToken: String,
        providedToken: String,
        expiresAt: Long,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (expectedToken.isBlank() || providedToken.isBlank()) return false
        if (expiresAt > 0L && nowMillis > expiresAt) return false
        return constantTimeEquals(expectedToken, providedToken)
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var result = 0
        for (i in a.indices) {
            result = result or (a[i].code xor b[i].code)
        }
        return result == 0
    }
}
