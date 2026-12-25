# Remote Camera Sharing (Android)

A consent-first, encrypted Android remote camera-sharing application built with **Kotlin**, **Jetpack Compose (Material Design 3)**, **Firebase (Auth, Firestore, FCM)**, and **WebRTC**.

## Security & Consent Model

- **Explicit Owner Consent**: Camera sharing never starts automatically or silently. Every session requires an explicit approval confirmation by the camera owner.
- **Visible Active Indicator**: While sharing, a persistent high-priority foreground service notification (`CameraSharingForegroundService`) and an in-app `LIVE CAMERA SHARING` banner remain visible with one-tap **Stop Sharing**.
- **Short-Lived Session Tokens**: Every invitation and session uses a cryptographically random 256-bit token (`SessionTokenManager`) with automatic expiration.
- **Automatic Permission Revocation Handling**: If Android camera permission is revoked during an active stream, the session terminates immediately.
- **Strict Firestore Security Rules**: See `firebase/firestore.rules`.

## Tech Stack

- **Language**: Kotlin 2.0.21
- **UI**: Jetpack Compose + Material Design 3 (Light & Dark themes)
- **Auth**: Firebase Authentication (Email/Password + Google Sign-In via Credential Manager)
- **Signaling & State**: Cloud Firestore + Firebase Cloud Messaging (FCM)
- **Live Media**: WebRTC (`io.getstream:stream-webrtc-android`) with Camera2 front/rear switching, quality presets (360p/720p/1080p), and ICE restart reconnection
- **Build**: Gradle Kotlin DSL with Version Catalog (`gradle/libs.versions.toml`)

## Quick Start

1. Clone the repository:
   ```bash
   git clone <your-repo-url>
   cd RemoteCameraSharing
   ```
2. Configure Firebase by following [docs/FIREBASE_SETUP.md](docs/FIREBASE_SETUP.md) and placing your `google-services.json` into `app/google-services.json` (this file is gitignored).
3. Build the debug APK:
   ```bash
   ./gradlew assembleDebug
   ```
   The APK will be generated at `app/build/outputs/apk/debug/app-debug.apk`.
4. Run unit tests:
   ```bash
   ./gradlew testDebugUnitTest
   ```

## Documentation

- [Architecture Guide](docs/ARCHITECTURE.md)
- [Firebase Setup Guide](docs/FIREBASE_SETUP.md)
- [WebRTC & STUN/TURN Configuration](docs/WEBRTC_SETUP.md)
- [Testing & Verification Checklist](docs/TESTING.md)
