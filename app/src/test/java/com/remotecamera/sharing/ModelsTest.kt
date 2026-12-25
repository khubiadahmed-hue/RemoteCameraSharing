package com.remotecamera.sharing

import com.remotecamera.sharing.data.model.CameraFacing
import com.remotecamera.sharing.data.model.CameraSession
import com.remotecamera.sharing.data.model.InvitationStatus
import com.remotecamera.sharing.data.model.SessionStatus
import com.remotecamera.sharing.data.model.SharingInvitation
import com.remotecamera.sharing.data.model.VideoQualityPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelsTest {

    @Test
    fun `camera facing toggles between front and back`() {
        assertEquals(CameraFacing.FRONT, CameraFacing.BACK.toggle())
        assertEquals(CameraFacing.BACK, CameraFacing.FRONT.toggle())
    }

    @Test
    fun `invitation expiration check respects timestamp`() {
        val invitation = SharingInvitation(
            id = "inv-1",
            status = InvitationStatus.PENDING.name,
            expiresAt = 5000L
        )
        assertFalse(invitation.isExpired(nowMillis = 4000L))
        assertTrue(invitation.isExpired(nowMillis = 5001L))
    }

    @Test
    fun `camera session enum helpers fall back safely`() {
        val session = CameraSession(
            id = "sess-1",
            status = SessionStatus.ACTIVE.name,
            cameraFacing = CameraFacing.FRONT.name,
            qualityPreset = VideoQualityPreset.HIGH.name,
            sessionToken = "abc",
            expiresAt = 10_000L
        )
        assertEquals(SessionStatus.ACTIVE, session.statusEnum())
        assertEquals(CameraFacing.FRONT, session.cameraFacingEnum())
        assertEquals(VideoQualityPreset.HIGH, session.qualityPresetEnum())
        assertTrue(session.isTokenValid(nowMillis = 9_000L))
        assertFalse(session.isTokenValid(nowMillis = 10_001L))
    }
}
