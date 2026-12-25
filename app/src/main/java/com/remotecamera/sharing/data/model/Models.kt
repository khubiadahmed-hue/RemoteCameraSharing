package com.remotecamera.sharing.data.model

import com.google.firebase.firestore.PropertyName

data class UserProfile(
    val uid: String = "",
    val email: String = "",
    val displayName: String = "",
    val photoUrl: String = "",
    val fcmToken: String = "",
    @get:PropertyName("isOnline")
    @set:PropertyName("isOnline")
    var isOnline: Boolean = false,
    val lastSeen: Long = 0L
)

enum class InvitationStatus {
    PENDING,
    ACCEPTED,
    REJECTED,
    EXPIRED,
    REVOKED
}

data class SharingInvitation(
    val id: String = "",
    val fromUid: String = "",
    val fromName: String = "",
    val fromEmail: String = "",
    val toUid: String = "",
    val toEmail: String = "",
    val status: String = InvitationStatus.PENDING.name,
    val sessionToken: String = "",
    val expiresAt: Long = 0L,
    val createdAt: Long = 0L,
    val requestedRole: String = SessionRole.VIEWER.name
) {
    fun statusEnum(): InvitationStatus =
        runCatching { InvitationStatus.valueOf(status) }.getOrDefault(InvitationStatus.EXPIRED)

    fun isExpired(nowMillis: Long = System.currentTimeMillis()): Boolean =
        expiresAt in 1 until nowMillis
}

enum class SessionRole {
    CAMERA_OWNER,
    VIEWER
}

enum class SessionStatus {
    PENDING_CONSENT,
    NEGOTIATING,
    ACTIVE,
    ENDED
}

enum class CameraFacing {
    FRONT,
    BACK;

    fun toggle(): CameraFacing = if (this == FRONT) BACK else FRONT
}

enum class VideoQualityPreset(
    val label: String,
    val width: Int,
    val height: Int,
    val fps: Int,
    val maxBitrateKbps: Int
) {
    LOW("Low (360p)", 640, 360, 15, 400),
    MEDIUM("Balanced (720p)", 1280, 720, 24, 1500),
    HIGH("High (1080p)", 1920, 1080, 30, 3000)
}

data class CameraSession(
    val id: String = "",
    val ownerUid: String = "",
    val ownerName: String = "",
    val viewerUid: String = "",
    val viewerName: String = "",
    val status: String = SessionStatus.PENDING_CONSENT.name,
    val sessionToken: String = "",
    val expiresAt: Long = 0L,
    val cameraFacing: String = CameraFacing.BACK.name,
    val qualityPreset: String = VideoQualityPreset.MEDIUM.name,
    val createdAt: Long = 0L,
    val endedAt: Long = 0L,
    val endedByUid: String = ""
) {
    fun statusEnum(): SessionStatus =
        runCatching { SessionStatus.valueOf(status) }.getOrDefault(SessionStatus.ENDED)

    fun cameraFacingEnum(): CameraFacing =
        runCatching { CameraFacing.valueOf(cameraFacing) }.getOrDefault(CameraFacing.BACK)

    fun qualityPresetEnum(): VideoQualityPreset =
        runCatching { VideoQualityPreset.valueOf(qualityPreset) }.getOrDefault(VideoQualityPreset.MEDIUM)

    fun isTokenValid(nowMillis: Long = System.currentTimeMillis()): Boolean =
        sessionToken.isNotBlank() && (expiresAt == 0L || nowMillis <= expiresAt)
}

data class SessionDescriptionData(
    val type: String = "",
    val sdp: String = "",
    val senderUid: String = "",
    val sessionToken: String = "",
    val timestamp: Long = 0L
)

data class IceCandidateData(
    val id: String = "",
    val sdpMid: String = "",
    val sdpMLineIndex: Int = 0,
    val sdp: String = "",
    val senderUid: String = "",
    val sessionToken: String = "",
    val timestamp: Long = 0L
)

data class IceServerConfig(
    val urls: List<String>,
    val username: String = "",
    val credential: String = ""
)
