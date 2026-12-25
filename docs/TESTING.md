# Testing & Verification Instructions

## 1. Automated Unit Tests

Run all unit tests locally:
```bash
./gradlew testDebugUnitTest
```
Included test suites:
- `SessionTokenManagerTest`: Cryptographic token generation, uniqueness, expiration, and constant-time comparison.
- `ModelsTest`: Camera facing toggle, invitation expiration, and session token validity.
- `DashboardViewModelTest`: Invitation dispatch and immediate session termination with MockK.

## 2. Manual End-to-End Device Verification (2 Android Devices)

1. **Authentication**:
   - Register User A (Email/Password) on Device 1 and User B (Google Sign-In / Gmail) on Device 2.
   - Verify logout and re-login work and profile display name updates persist.
2. **Camera Permissions & Local Preview**:
   - Open **Test Camera** from the Dashboard on Device 1.
   - Grant Camera permission, verify rear camera preview, tap **Switch Camera** to verify front camera, and toggle quality presets.
3. **Explicit Consent Flow**:
   - On Device 2, tap **Invite** next to User A.
   - Verify Device 1 shows the pending invitation and does **not** activate the camera automatically.
   - Tap **Accept** on Device 1 and confirm the explicit consent dialog.
4. **Live WebRTC Streaming & Controls**:
   - Verify Device 1 shows the persistent foreground notification (`Camera Sharing Active`) and `LIVE CAMERA SHARING` banner.
   - Verify Device 2 displays the live video stream.
   - Switch between front and rear cameras on Device 1 during the active stream.
5. **Disconnection & Network Reconnection**:
   - Toggle Wi-Fi/Cellular briefly on Device 2 and tap **Reconnect** (ICE restart).
   - Tap **Stop Sharing** on Device 1 (or **Disconnect** on Device 2, or **Stop Sharing** in the notification) and verify both devices return to the Dashboard immediately.
6. **Permission Revocation & Unauthorized Access**:
   - Start a session, then revoke Camera permission for the app in Android System Settings. Verify the session terminates automatically.
   - Verify Firestore security rules reject unauthenticated reads or third-party reads of `sessions/{id}`.
