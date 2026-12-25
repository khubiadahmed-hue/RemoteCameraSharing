package com.remotecamera.sharing.data.repository

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.messaging.FirebaseMessaging
import com.remotecamera.sharing.data.model.UserProfile
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

interface AuthRepository {
    val currentUser: Flow<UserProfile?>
    val isSignedIn: Boolean
    val currentUid: String?

    suspend fun signInWithEmail(email: String, password: String): Result<UserProfile>
    suspend fun registerWithEmail(name: String, email: String, password: String): Result<UserProfile>
    suspend fun signInWithGoogleIdToken(idToken: String): Result<UserProfile>
    suspend fun updateDisplayName(name: String): Result<Unit>
    suspend fun refreshFcmToken(): Result<Unit>
    suspend fun setOnlineStatus(isOnline: Boolean)
    suspend fun signOut()
}

class FirebaseAuthRepository(
    private val auth: FirebaseAuth?,
    private val firestore: FirebaseFirestore?,
    private val messaging: FirebaseMessaging?
) : AuthRepository {

    override val isSignedIn: Boolean
        get() = auth?.currentUser != null

    override val currentUid: String?
        get() = auth?.currentUser?.uid

    override val currentUser: Flow<UserProfile?> = callbackFlow {
        if (auth == null) {
            trySend(null)
            awaitClose { }
            return@callbackFlow
        }
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            val user = firebaseAuth.currentUser
            if (user == null) {
                trySend(null)
            } else {
                trySend(user.toProfile(isOnline = true))
            }
        }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    override suspend fun signInWithEmail(email: String, password: String): Result<UserProfile> =
        runCatching {
            val firebaseAuth = requireNotNull(auth) { "Firebase is not configured. Add google-services.json." }
            val result = firebaseAuth.signInWithEmailAndPassword(email.trim(), password).await()
            val user = requireNotNull(result.user) { "Authentication failed." }
            val profile = user.toProfile(isOnline = true)
            upsertUserProfile(profile)
            refreshFcmToken()
            profile
        }

    override suspend fun registerWithEmail(
        name: String,
        email: String,
        password: String
    ): Result<UserProfile> = runCatching {
        val firebaseAuth = requireNotNull(auth) { "Firebase is not configured. Add google-services.json." }
        val result = firebaseAuth.createUserWithEmailAndPassword(email.trim(), password).await()
        val user = requireNotNull(result.user) { "Registration failed." }
        val update = UserProfileChangeRequest.Builder()
            .setDisplayName(name.trim())
            .build()
        user.updateProfile(update).await()
        val profile = user.toProfile(isOnline = true, overrideName = name.trim())
        upsertUserProfile(profile)
        refreshFcmToken()
        profile
    }

    override suspend fun signInWithGoogleIdToken(idToken: String): Result<UserProfile> =
        runCatching {
            val firebaseAuth = requireNotNull(auth) { "Firebase is not configured. Add google-services.json." }
            val credential = GoogleAuthProvider.getCredential(idToken, null)
            val result = firebaseAuth.signInWithCredential(credential).await()
            val user = requireNotNull(result.user) { "Google Sign-In failed." }
            val profile = user.toProfile(isOnline = true)
            upsertUserProfile(profile)
            refreshFcmToken()
            profile
        }

    override suspend fun updateDisplayName(name: String): Result<Unit> = runCatching {
        val firebaseAuth = requireNotNull(auth) { "Firebase is not configured." }
        val user = requireNotNull(firebaseAuth.currentUser) { "No authenticated user." }
        val update = UserProfileChangeRequest.Builder()
            .setDisplayName(name.trim())
            .build()
        user.updateProfile(update).await()
        firestore?.collection("users")?.document(user.uid)
            ?.set(mapOf("displayName" to name.trim()), SetOptions.merge())
            ?.await()
    }

    override suspend fun refreshFcmToken(): Result<Unit> = runCatching {
        val uid = auth?.currentUser?.uid ?: return@runCatching
        val token = messaging?.token?.await() ?: return@runCatching
        firestore?.collection("users")?.document(uid)
            ?.set(mapOf("fcmToken" to token), SetOptions.merge())
            ?.await()
    }

    override suspend fun setOnlineStatus(isOnline: Boolean) {
        val uid = auth?.currentUser?.uid ?: return
        runCatching {
            firestore?.collection("users")?.document(uid)
                ?.set(
                    mapOf(
                        "isOnline" to isOnline,
                        "lastSeen" to System.currentTimeMillis()
                    ),
                    SetOptions.merge()
                )
                ?.await()
        }
    }

    override suspend fun signOut() {
        setOnlineStatus(false)
        auth?.signOut()
    }

    private suspend fun upsertUserProfile(profile: UserProfile) {
        firestore?.collection("users")?.document(profile.uid)
            ?.set(profile, SetOptions.merge())
            ?.await()
    }

    private fun FirebaseUser.toProfile(
        isOnline: Boolean,
        overrideName: String? = null
    ): UserProfile = UserProfile(
        uid = uid,
        email = email.orEmpty(),
        displayName = overrideName ?: displayName.orEmpty().ifBlank { email.orEmpty().substringBefore("@") },
        photoUrl = photoUrl?.toString().orEmpty(),
        isOnline = isOnline,
        lastSeen = System.currentTimeMillis()
    )
}
