package com.remotecamera.sharing.ui.camera

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.remotecamera.sharing.data.model.CameraFacing
import com.remotecamera.sharing.data.model.CameraSession
import com.remotecamera.sharing.data.model.SessionStatus
import com.remotecamera.sharing.data.model.VideoQualityPreset
import com.remotecamera.sharing.data.repository.AuthRepository
import com.remotecamera.sharing.data.repository.DashboardRepository
import com.remotecamera.sharing.data.repository.SignalingRepository
import com.remotecamera.sharing.security.SessionTokenManager
import com.remotecamera.sharing.service.CameraSharingForegroundService
import com.remotecamera.sharing.webrtc.CameraPermissionManager
import com.remotecamera.sharing.webrtc.WebRtcClient
import com.remotecamera.sharing.webrtc.WebRtcConnectionState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.webrtc.EglBase
import org.webrtc.SurfaceViewRenderer

data class CameraUiState(
    val session: CameraSession? = null,
    val isCameraOwner: Boolean = false,
    val connectionState: WebRtcConnectionState = WebRtcConnectionState.IDLE,
    val cameraFacing: CameraFacing = CameraFacing.BACK,
    val qualityPreset: VideoQualityPreset = VideoQualityPreset.MEDIUM,
    val hasCameraPermission: Boolean = false,
    val sessionEndedReason: String? = null
)

class CameraViewModel(
    application: Application,
    private val authRepository: AuthRepository,
    private val dashboardRepository: DashboardRepository,
    private val signalingRepository: SignalingRepository
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(
        CameraUiState(
            hasCameraPermission = CameraPermissionManager.hasCameraPermission(application)
        )
    )
    val uiState: StateFlow<CameraUiState> = _uiState.asStateFlow()

    private var currentSessionId: String = ""
    private var currentToken: String = ""
    private var sessionJobs: MutableList<Job> = mutableListOf()

    private val webRtcClient = WebRtcClient(
        context = application,
        onLocalIceCandidate = { candidate ->
            val sid = currentSessionId
            if (sid.isNotBlank()) {
                viewModelScope.launch {
                    signalingRepository.sendIceCandidate(sid, candidate)
                }
            }
        },
        onLocalSdpCreated = { sdp ->
            val sid = currentSessionId
            if (sid.isNotBlank()) {
                viewModelScope.launch {
                    if (sdp.type == "offer") {
                        signalingRepository.sendOffer(sid, sdp)
                    } else {
                        signalingRepository.sendAnswer(sid, sdp)
                    }
                }
            }
        }
    )

    val eglBaseContext: EglBase.Context
        get() = webRtcClient.eglBase.eglBaseContext

    init {
        viewModelScope.launch {
            webRtcClient.connectionState.collect { state ->
                _uiState.update { it.copy(connectionState = state) }
                if (state == WebRtcConnectionState.CONNECTED &&
                    _uiState.value.isCameraOwner &&
                    currentSessionId.isNotBlank()
                ) {
                    signalingRepository.updateSessionStatus(currentSessionId, SessionStatus.ACTIVE)
                }
            }
        }

        viewModelScope.launch {
            CameraSharingForegroundService.stopRequested.collect { requested ->
                if (requested && currentSessionId.isNotBlank()) {
                    stopSession("Stopped from notification")
                }
            }
        }
    }

    fun refreshPermissionState() {
        val granted = CameraPermissionManager.hasCameraPermission(getApplication())
        _uiState.update { it.copy(hasCameraPermission = granted) }
        if (!granted && _uiState.value.isCameraOwner && currentSessionId.isNotBlank()) {
            stopSession("Camera permission revoked — session terminated automatically")
        }
    }

    fun startLocalPreview(renderer: SurfaceViewRenderer) {
        refreshPermissionState()
        if (!_uiState.value.hasCameraPermission) return
        val uid = authRepository.currentUid ?: "preview"
        webRtcClient.initialize(uid, "preview")
        webRtcClient.startLocalCamera(
            localRenderer = renderer,
            facing = _uiState.value.cameraFacing,
            quality = _uiState.value.qualityPreset
        )
    }

    fun stopLocalPreview() {
        if (currentSessionId.isBlank()) {
            webRtcClient.stopLocalCamera()
        }
    }

    fun startSession(
        sessionId: String,
        localRenderer: SurfaceViewRenderer?,
        remoteRenderer: SurfaceViewRenderer?
    ) {
        if (currentSessionId == sessionId) return
        stopSessionInternal()

        val uid = authRepository.currentUid ?: return
        currentSessionId = sessionId

        // Observe session metadata and enforce consent, token expiry, and remote disconnect
        val sessionJob = viewModelScope.launch {
            dashboardRepository.observeSession(sessionId).collect { session ->
                if (session == null) {
                    stopSession("Session not found")
                    return@collect
                }
                if (session.statusEnum() == SessionStatus.ENDED) {
                    stopSession("Session ended")
                    return@collect
                }
                if (!session.isTokenValid()) {
                    stopSession("Session token expired")
                    return@collect
                }

                val isOwner = session.ownerUid == uid
                val wasInitialized = _uiState.value.session != null
                _uiState.update {
                    it.copy(
                        session = session,
                        isCameraOwner = isOwner,
                        cameraFacing = session.cameraFacingEnum(),
                        qualityPreset = session.qualityPresetEnum(),
                        sessionEndedReason = null
                    )
                }

                if (!wasInitialized) {
                    currentToken = session.sessionToken
                    initializeWebRtcForSession(session, isOwner, uid, localRenderer, remoteRenderer)
                }
            }
        }
        sessionJobs.add(sessionJob)

        // Monitor camera permission continuously while sharing
        val permissionWatchJob = viewModelScope.launch {
            while (isActive) {
                delay(1500)
                if (_uiState.value.isCameraOwner && !CameraPermissionManager.hasCameraPermission(getApplication())) {
                    stopSession("Camera permission revoked — session terminated automatically")
                    break
                }
            }
        }
        sessionJobs.add(permissionWatchJob)
    }

    private fun initializeWebRtcForSession(
        session: CameraSession,
        isOwner: Boolean,
        uid: String,
        localRenderer: SurfaceViewRenderer?,
        remoteRenderer: SurfaceViewRenderer?
    ) {
        if (isOwner && !CameraPermissionManager.hasCameraPermission(getApplication())) {
            stopSession("Camera permission is required to share your camera")
            return
        }

        webRtcClient.initialize(uid, session.sessionToken)

        if (isOwner) {
            CameraSharingForegroundService.start(getApplication(), session.viewerName)
            webRtcClient.startLocalCamera(
                localRenderer = localRenderer,
                facing = session.cameraFacingEnum(),
                quality = session.qualityPresetEnum()
            )
        } else if (remoteRenderer != null) {
            webRtcClient.attachRemoteRenderer(remoteRenderer)
        }

        webRtcClient.createPeerConnection(isCameraOwner = isOwner)

        if (!isOwner) {
            // Viewer initiates offer to receive the owner's camera stream
            webRtcClient.createOffer()
        }

        // Observe SDP signaling
        val sdpJob = viewModelScope.launch {
            if (isOwner) {
                signalingRepository.observeOffer(session.id).collect { offer ->
                    if (offer != null && SessionTokenManager.isValid(
                            expectedToken = currentToken,
                            providedToken = offer.sessionToken,
                            expiresAt = session.expiresAt
                        )
                    ) {
                        webRtcClient.handleRemoteOfferAndCreateAnswer(offer)
                    }
                }
            } else {
                signalingRepository.observeAnswer(session.id).collect { answer ->
                    if (answer != null && SessionTokenManager.isValid(
                            expectedToken = currentToken,
                            providedToken = answer.sessionToken,
                            expiresAt = session.expiresAt
                        )
                    ) {
                        webRtcClient.handleRemoteAnswer(answer)
                    }
                }
            }
        }
        sessionJobs.add(sdpJob)

        // Observe ICE candidates
        val iceJob = viewModelScope.launch {
            signalingRepository.observeRemoteIceCandidates(session.id, uid).collect { candidate ->
                if (SessionTokenManager.isValid(
                        expectedToken = currentToken,
                        providedToken = candidate.sessionToken,
                        expiresAt = session.expiresAt
                    )
                ) {
                    webRtcClient.addRemoteIceCandidate(candidate)
                }
            }
        }
        sessionJobs.add(iceJob)
    }

    fun switchCamera() {
        webRtcClient.switchCamera { newFacing ->
            _uiState.update { it.copy(cameraFacing = newFacing) }
            if (currentSessionId.isNotBlank()) {
                viewModelScope.launch {
                    signalingRepository.updateCameraFacing(currentSessionId, newFacing)
                }
            }
        }
    }

    fun changeQuality(preset: VideoQualityPreset) {
        webRtcClient.updateQuality(preset)
        _uiState.update { it.copy(qualityPreset = preset) }
        if (currentSessionId.isNotBlank()) {
            viewModelScope.launch {
                signalingRepository.updateQualityPreset(currentSessionId, preset)
            }
        }
    }

    fun reconnect() {
        if (!_uiState.value.isCameraOwner) {
            webRtcClient.createOffer(iceRestart = true)
        }
    }

    fun stopSession(reason: String = "Session disconnected") {
        val sid = currentSessionId
        val uid = authRepository.currentUid ?: ""
        stopSessionInternal()
        _uiState.update { it.copy(sessionEndedReason = reason, session = null) }
        if (sid.isNotBlank() && uid.isNotBlank()) {
            viewModelScope.launch {
                dashboardRepository.terminateSession(sid, uid)
            }
        }
    }

    private fun stopSessionInternal() {
        sessionJobs.forEach { it.cancel() }
        sessionJobs.clear()
        currentSessionId = ""
        currentToken = ""
        webRtcClient.close()
        CameraSharingForegroundService.stop(getApplication())
    }

    override fun onCleared() {
        super.onCleared()
        stopSessionInternal()
        webRtcClient.release()
    }

    class Factory(
        private val application: Application,
        private val authRepository: AuthRepository,
        private val dashboardRepository: DashboardRepository,
        private val signalingRepository: SignalingRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return CameraViewModel(application, authRepository, dashboardRepository, signalingRepository) as T
        }
    }
}
