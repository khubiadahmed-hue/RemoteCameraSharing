package com.remotecamera.sharing.webrtc

import org.webrtc.PeerConnection

/**
 * Provides STUN and TURN server configuration for WebRTC ICE negotiation.
 * Replace or extend TURN credentials via BuildConfig / secure remote config in production.
 */
object IceServerProvider {
    fun defaultIceServers(): List<PeerConnection.IceServer> {
        return listOf(
            PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun2.l.google.com:19302").createIceServer()
        )
    }

    fun buildIceServers(
        turnUrl: String? = null,
        turnUsername: String? = null,
        turnCredential: String? = null
    ): List<PeerConnection.IceServer> {
        val servers = defaultIceServers().toMutableList()
        if (!turnUrl.isNullOrBlank() && !turnUsername.isNullOrBlank() && !turnCredential.isNullOrBlank()) {
            servers.add(
                PeerConnection.IceServer.builder(turnUrl)
                    .setUsername(turnUsername)
                    .setPassword(turnCredential)
                    .createIceServer()
            )
        }
        return servers
    }
}
