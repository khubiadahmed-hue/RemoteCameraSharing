package com.remotecamera.sharing.webrtc

import android.content.Context
import com.remotecamera.sharing.data.model.CameraFacing
import com.remotecamera.sharing.data.model.IceCandidateData
import com.remotecamera.sharing.data.model.SessionDescriptionData
import com.remotecamera.sharing.data.model.VideoQualityPreset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoSource
import org.webrtc.VideoTrack

enum class WebRtcConnectionState {
    IDLE,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    DISCONNECTED,
    FAILED
}

/**
 * Encapsulates WebRTC PeerConnection, Camera2Enumerator capture,
 * front/rear camera switching, video quality adjustment, and ICE reconnection.
 */
class WebRtcClient(
    private val context: Context,
    private val onLocalIceCandidate: (IceCandidateData) -> Unit,
    private val onLocalSdpCreated: (SessionDescriptionData) -> Unit
) {
    val eglBase: EglBase = EglBase.create()

    private var peerConnectionFactory: PeerConnectionFactory? = null
    private var peerConnection: PeerConnection? = null
    private var videoCapturer: CameraVideoCapturer? = null
    private var surfaceTextureHelper: SurfaceTextureHelper? = null
    private var videoSource: VideoSource? = null
    private var localVideoTrack: VideoTrack? = null
    private var remoteVideoSink: SurfaceViewRenderer? = null

    private val _connectionState = MutableStateFlow(WebRtcConnectionState.IDLE)
    val connectionState: StateFlow<WebRtcConnectionState> = _connectionState.asStateFlow()

    private val _currentFacing = MutableStateFlow(CameraFacing.BACK)
    val currentFacing: StateFlow<CameraFacing> = _currentFacing.asStateFlow()

    private val _currentQuality = MutableStateFlow(VideoQualityPreset.MEDIUM)
    val currentQuality: StateFlow<VideoQualityPreset> = _currentQuality.asStateFlow()

    private var localUid: String = ""
    private var sessionToken: String = ""
    private var isInitialized = false

    fun initialize(uid: String, token: String) {
        if (isInitialized) return
        localUid = uid
        sessionToken = token

        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(context.applicationContext)
                .setEnableInternalTracer(false)
                .createInitializationOptions()
        )

        val encoderFactory = DefaultVideoEncoderFactory(eglBase.eglBaseContext, true, true)
        val decoderFactory = DefaultVideoDecoderFactory(eglBase.eglBaseContext)

        peerConnectionFactory = PeerConnectionFactory.builder()
            .setVideoEncoderFactory(encoderFactory)
            .setVideoDecoderFactory(decoderFactory)
            .createPeerConnectionFactory()

        isInitialized = true
    }

    fun startLocalCamera(
        localRenderer: SurfaceViewRenderer?,
        facing: CameraFacing = CameraFacing.BACK,
        quality: VideoQualityPreset = VideoQualityPreset.MEDIUM
    ) {
        if (!CameraPermissionManager.hasCameraPermission(context)) {
            _connectionState.value = WebRtcConnectionState.FAILED
            return
        }
        val factory = peerConnectionFactory ?: return
        _currentFacing.value = facing
        _currentQuality.value = quality

        stopLocalCamera()

        val capturer = createCameraCapturer(facing) ?: return
        videoCapturer = capturer
        surfaceTextureHelper = SurfaceTextureHelper.create("CameraCaptureThread", eglBase.eglBaseContext)
        videoSource = factory.createVideoSource(capturer.isScreencast)
        capturer.initialize(surfaceTextureHelper, context.applicationContext, videoSource?.capturerObserver)
        capturer.startCapture(quality.width, quality.height, quality.fps)

        localVideoTrack = factory.createVideoTrack("LOCAL_VIDEO_TRACK", videoSource).apply {
            setEnabled(true)
            localRenderer?.let { addSink(it) }
        }
    }

    fun attachRemoteRenderer(renderer: SurfaceViewRenderer) {
        remoteVideoSink = renderer
    }

    fun createPeerConnection(isCameraOwner: Boolean) {
        val factory = peerConnectionFactory ?: return
        _connectionState.value = WebRtcConnectionState.CONNECTING

        val rtcConfig = PeerConnection.RTCConfiguration(IceServerProvider.defaultIceServers()).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
            iceTransportsType = PeerConnection.IceTransportsType.ALL
        }

        peerConnection = factory.createPeerConnection(rtcConfig, object : PeerConnection.Observer {
            override fun onSignalingChange(state: PeerConnection.SignalingState?) {}

            override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {
                when (state) {
                    PeerConnection.IceConnectionState.CONNECTED,
                    PeerConnection.IceConnectionState.COMPLETED -> {
                        _connectionState.value = WebRtcConnectionState.CONNECTED
                    }
                    PeerConnection.IceConnectionState.DISCONNECTED -> {
                        _connectionState.value = WebRtcConnectionState.RECONNECTING
                    }
                    PeerConnection.IceConnectionState.FAILED -> {
                        _connectionState.value = WebRtcConnectionState.FAILED
                    }
                    PeerConnection.IceConnectionState.CLOSED -> {
                        _connectionState.value = WebRtcConnectionState.DISCONNECTED
                    }
                    else -> {}
                }
            }

            override fun onIceConnectionReceivingChange(receiving: Boolean) {}
            override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) {}

            override fun onIceCandidate(candidate: IceCandidate?) {
                candidate ?: return
                onLocalIceCandidate(
                    IceCandidateData(
                        sdpMid = candidate.sdpMid ?: "",
                        sdpMLineIndex = candidate.sdpMLineIndex,
                        sdp = candidate.sdp,
                        senderUid = localUid,
                        sessionToken = sessionToken,
                        timestamp = System.currentTimeMillis()
                    )
                )
            }

            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}
            override fun onAddStream(stream: MediaStream?) {
                stream?.videoTracks?.firstOrNull()?.let { track ->
                    remoteVideoSink?.let { track.addSink(it) }
                }
            }

            override fun onRemoveStream(stream: MediaStream?) {}
            override fun onDataChannel(channel: DataChannel?) {}
            override fun onRenegotiationNeeded() {}
            override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) {
                val track = receiver?.track() as? VideoTrack ?: return
                track.setEnabled(true)
                remoteVideoSink?.let { track.addSink(it) }
            }
        })

        if (isCameraOwner) {
            localVideoTrack?.let { track ->
                peerConnection?.addTrack(track, listOf("CAMERA_STREAM"))
            }
        }
    }

    fun createOffer(iceRestart: Boolean = false) {
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "false"))
            if (iceRestart) {
                mandatory.add(MediaConstraints.KeyValuePair("IceRestart", "true"))
            }
        }
        peerConnection?.createOffer(object : SdpObserverAdapter() {
            override fun onCreateSuccess(sdp: SessionDescription?) {
                sdp ?: return
                peerConnection?.setLocalDescription(SdpObserverAdapter(), sdp)
                onLocalSdpCreated(
                    SessionDescriptionData(
                        type = sdp.type.canonicalForm(),
                        sdp = sdp.description,
                        senderUid = localUid,
                        sessionToken = sessionToken,
                        timestamp = System.currentTimeMillis()
                    )
                )
            }
        }, constraints)
    }

    fun handleRemoteOfferAndCreateAnswer(offer: SessionDescriptionData) {
        val remoteSdp = SessionDescription(SessionDescription.Type.OFFER, offer.sdp)
        peerConnection?.setRemoteDescription(object : SdpObserverAdapter() {
            override fun onSetSuccess() {
                val constraints = MediaConstraints().apply {
                    mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "false"))
                    mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "false"))
                }
                peerConnection?.createAnswer(object : SdpObserverAdapter() {
                    override fun onCreateSuccess(sdp: SessionDescription?) {
                        sdp ?: return
                        peerConnection?.setLocalDescription(SdpObserverAdapter(), sdp)
                        onLocalSdpCreated(
                            SessionDescriptionData(
                                type = sdp.type.canonicalForm(),
                                sdp = sdp.description,
                                senderUid = localUid,
                                sessionToken = sessionToken,
                                timestamp = System.currentTimeMillis()
                            )
                        )
                    }
                }, constraints)
            }
        }, remoteSdp)
    }

    fun handleRemoteAnswer(answer: SessionDescriptionData) {
        val remoteSdp = SessionDescription(SessionDescription.Type.ANSWER, answer.sdp)
        peerConnection?.setRemoteDescription(SdpObserverAdapter(), remoteSdp)
    }

    fun addRemoteIceCandidate(candidate: IceCandidateData) {
        val ice = IceCandidate(candidate.sdpMid, candidate.sdpMLineIndex, candidate.sdp)
        peerConnection?.addIceCandidate(ice)
    }

    fun switchCamera(onSwitched: (CameraFacing) -> Unit = {}) {
        val capturer = videoCapturer ?: return
        capturer.switchCamera(object : CameraVideoCapturer.CameraSwitchHandler {
            override fun onCameraSwitchDone(isFrontCamera: Boolean) {
                val newFacing = if (isFrontCamera) CameraFacing.FRONT else CameraFacing.BACK
                _currentFacing.value = newFacing
                onSwitched(newFacing)
            }

            override fun onCameraSwitchError(errorDescription: String?) {}
        })
    }

    fun updateQuality(preset: VideoQualityPreset) {
        _currentQuality.value = preset
        videoCapturer?.changeCaptureFormat(preset.width, preset.height, preset.fps)
        peerConnection?.senders?.forEach { sender ->
            if (sender.track()?.kind() == "video") {
                val params = sender.parameters
                params.encodings.forEach { encoding ->
                    encoding.maxBitrateBps = preset.maxBitrateKbps * 1000
                }
                sender.parameters = params
            }
        }
    }

    fun stopLocalCamera() {
        runCatching { videoCapturer?.stopCapture() }
        runCatching { videoCapturer?.dispose() }
        videoCapturer = null
        runCatching { localVideoTrack?.dispose() }
        localVideoTrack = null
        runCatching { videoSource?.dispose() }
        videoSource = null
        runCatching { surfaceTextureHelper?.dispose() }
        surfaceTextureHelper = null
    }

    fun close() {
        stopLocalCamera()
        runCatching { peerConnection?.close() }
        runCatching { peerConnection?.dispose() }
        peerConnection = null
        _connectionState.value = WebRtcConnectionState.DISCONNECTED
    }

    fun release() {
        close()
        runCatching { peerConnectionFactory?.dispose() }
        peerConnectionFactory = null
        runCatching { eglBase.release() }
        isInitialized = false
    }

    private fun createCameraCapturer(facing: CameraFacing): CameraVideoCapturer? {
        val enumerator = Camera2Enumerator(context)
        val deviceNames = enumerator.deviceNames
        val targetName = deviceNames.firstOrNull { name ->
            if (facing == CameraFacing.FRONT) enumerator.isFrontFacing(name)
            else enumerator.isBackFacing(name)
        } ?: deviceNames.firstOrNull() ?: return null
        return enumerator.createCapturer(targetName, null)
    }

    private open class SdpObserverAdapter : SdpObserver {
        override fun onCreateSuccess(sdp: SessionDescription?) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(error: String?) {}
        override fun onSetFailure(error: String?) {}
    }
}
