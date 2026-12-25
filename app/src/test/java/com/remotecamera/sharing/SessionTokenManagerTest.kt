package com.remotecamera.sharing

import com.remotecamera.sharing.security.SessionTokenManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionTokenManagerTest {

    @Test
    fun `generated tokens are unique and non-blank`() {
        val token1 = SessionTokenManager.generateToken()
        val token2 = SessionTokenManager.generateToken()

        assertTrue(token1.isNotBlank())
        assertTrue(token1.length >= 32)
        assertNotEquals(token1, token2)
    }

    @Test
    fun `token validation succeeds when matching and unexpired`() {
        val now = 1_000_000L
        val token = SessionTokenManager.generateToken()
        val expiresAt = SessionTokenManager.computeExpiry(ttlMs = 60_000L, nowMillis = now)

        assertEquals(1_060_000L, expiresAt)
        assertTrue(SessionTokenManager.isValid(token, token, expiresAt, nowMillis = now + 30_000L))
    }

    @Test
    fun `token validation fails when expired or mismatched`() {
        val now = 1_000_000L
        val token = SessionTokenManager.generateToken()
        val expiresAt = SessionTokenManager.computeExpiry(ttlMs = 60_000L, nowMillis = now)

        assertFalse(SessionTokenManager.isValid(token, token, expiresAt, nowMillis = now + 60_001L))
        assertFalse(SessionTokenManager.isValid(token, "wrong-token", expiresAt, nowMillis = now))
        assertFalse(SessionTokenManager.isValid("", "", expiresAt, nowMillis = now))
    }
}
