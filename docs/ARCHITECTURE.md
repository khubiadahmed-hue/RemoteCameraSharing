# Project Architecture

## Layer Overview

```
com.remotecamera.sharing
├── di/
│   └── AppContainer.kt                # Manual DI container
├── data/
│   ├── model/Models.kt                # UserProfile, SharingInvitation, CameraSession, SDP/ICE
│   └── repository/
│       ├── AuthRepository.kt          # Firebase Auth, Google Sign-In, FCM token, presence
│       ├── DashboardRepository.kt     # Users, invitations, consent approval, sessions
│       └── SignalingRepository.kt     # WebRTC SDP offer/answer & ICE candidate exchange
├── security/
│   ├── SessionTokenManager.kt         # 256-bit short-lived token generator & constant-time verifier
│   └── FirebaseConfigHelper.kt        # Safe detection of google-services.json configuration
├── service/
│   ├── CameraSharingForegroundService.kt  # Visible foreground notification + Stop Sharing action
│   └── RemoteCameraMessagingService.kt    # FCM incoming invitation notifications
├── webrtc/
│   ├── WebRtcClient.kt                # PeerConnection, Camera2Enumerator, switchCamera, quality
│   ├── IceServerProvider.kt           # STUN/TURN ICE server configuration
│   └── CameraPermissionManager.kt     # Runtime camera permission monitoring
└── ui/
    ├── theme/Theme.kt                 # Material 3 Light & Dark color schemes
    ├── navigation/NavGraph.kt         # Authenticated bottom bar & screen routing
    ├── auth/                          # AuthScreen + AuthViewModel
    ├── dashboard/                     # DashboardScreen + DashboardViewModel
    ├── invitations/                   # InvitationsScreen
    ├── profile/                       # ProfileScreen
    └── camera/                        # CameraPreviewScreen, ActiveStreamScreen, CameraViewModel
```

## Session Lifecycle

1. **Discovery**: Authenticated users appear in `users/` on Firestore with online presence.
2. **Invitation**: Viewer sends a `SharingInvitation` (`PENDING`, 5-minute TTL token).
3. **Explicit Consent**: Camera owner reviews the request in `DashboardScreen` or `InvitationsScreen` and taps **Approve & Start** in the consent confirmation dialog.
4. **Session Creation**: `DashboardRepository.acceptInvitation` atomically marks the invitation `ACCEPTED` and creates `sessions/{sessionId}` (`NEGOTIATING`, 30-minute TTL token).
5. **WebRTC Negotiation**: Viewer creates an SDP Offer; owner creates an SDP Answer; both exchange ICE candidates verified against the session token.
6. **Active Streaming**: Owner's `CameraSharingForegroundService` starts with a persistent notification; `ActiveStreamScreen` displays the live indicator, camera switch, quality selector, and immediate **Stop Sharing** button.
7. **Termination**: Tapping **Stop Sharing**, **Disconnect**, the notification action, revoking camera permission, or token expiration immediately closes the `PeerConnection`, stops the camera, and marks the session `ENDED`.
