# Firebase Setup Instructions

1. **Create a Firebase Project** in the [Firebase Console](https://console.firebase.google.com/).
2. **Register the Android App**:
   - Package name: `com.remotecamera.sharing` (and `com.remotecamera.sharing.debug` if testing debug builds with Google Sign-In).
   - Add your debug/release SHA-1 signing certificate fingerprints.
   - Download `google-services.json` and place it at `app/google-services.json`.
   - **Never commit `google-services.json`** to GitHub (it is excluded in `.gitignore`).
3. **Enable Authentication**:
   - Go to **Authentication -> Sign-in method**.
   - Enable **Email/Password**.
   - Enable **Google** sign-in and verify the Web Client ID is present in `google-services.json`.
4. **Enable Cloud Firestore**:
   - Create a Firestore database in production mode.
   - Deploy the rules from `firebase/firestore.rules`:
     ```bash
     firebase deploy --only firestore:rules
     ```
5. **Enable Firebase Cloud Messaging (FCM)**:
   - FCM is enabled automatically with `google-services.json`.
   - Optionally trigger push notifications via Cloud Functions when a new document is created in `invitations/{id}` using the recipient's `fcmToken`.
