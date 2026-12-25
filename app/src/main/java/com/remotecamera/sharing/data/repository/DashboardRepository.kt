package com.remotecamera.sharing.data.repository

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.remotecamera.sharing.data.model.CameraFacing
import com.remotecamera.sharing.data.model.CameraSession
import com.remotecamera.sharing.data.model.InvitationStatus
import com.remotecamera.sharing.data.model.SessionStatus
import com.remotecamera.sharing.data.model.SharingInvitation
import com.remotecamera.sharing.data.model.UserProfile
import com.remotecamera.sharing.data.model.VideoQualityPreset
import com.remotecamera.sharing.security.SessionTokenManager
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.UUID

interface DashboardRepository {
    fun observeUsers(currentUid: String): Flow<List<UserProfile>>
    fun observeIncomingInvitations(currentUid: String): Flow<List<SharingInvitation>>
    fun observeOutgoingInvitations(currentUid: String): Flow<List<SharingInvitation>>
    fun observeActiveSessions(currentUid: String): Flow<List<CameraSession>>
    fun observeSession(sessionId: String): Flow<CameraSession?>

    suspend fun sendInvitation(
        fromUser: UserProfile,
        targetUser: UserProfile
    ): Result<SharingInvitation>

    suspend fun acceptInvitation(
        invitation: SharingInvitation,
        cameraOwner: UserProfile
    ): Result<CameraSession>

    suspend fun rejectInvitation(invitationId: String): Result<Unit>
    suspend fun cancelInvitation(invitationId: String): Result<Unit>
    suspend fun terminateSession(sessionId: String, terminatedByUid: String): Result<Unit>
}

class FirestoreDashboardRepository(
    private val firestore: FirebaseFirestore?
) : DashboardRepository {

    override fun observeUsers(currentUid: String): Flow<List<UserProfile>> = callbackFlow {
        val db = firestore
        if (db == null || currentUid.isBlank()) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val registration = db.collection("users")
            .orderBy("isOnline", Query.Direction.DESCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                val users = snapshot.documents.mapNotNull { doc ->
                    doc.toObject(UserProfile::class.java)?.copy(uid = doc.id)
                }.filter { it.uid != currentUid }
                trySend(users)
            }
        awaitClose { registration.remove() }
    }

    override fun observeIncomingInvitations(currentUid: String): Flow<List<SharingInvitation>> =
        callbackFlow {
            val db = firestore
            if (db == null || currentUid.isBlank()) {
                trySend(emptyList())
                awaitClose { }
                return@callbackFlow
            }
            val registration = db.collection("invitations")
                .whereEqualTo("toUid", currentUid)
                .whereEqualTo("status", InvitationStatus.PENDING.name)
                .addSnapshotListener { snapshot, error ->
                    if (error != null || snapshot == null) {
                        trySend(emptyList())
                        return@addSnapshotListener
                    }
                    val now = System.currentTimeMillis()
                    val invitations = snapshot.documents.mapNotNull { doc ->
                        doc.toObject(SharingInvitation::class.java)?.copy(id = doc.id)
                    }.filter { !it.isExpired(now) }
                        .sortedByDescending { it.createdAt }
                    trySend(invitations)
                }
            awaitClose { registration.remove() }
        }

    override fun observeOutgoingInvitations(currentUid: String): Flow<List<SharingInvitation>> =
        callbackFlow {
            val db = firestore
            if (db == null || currentUid.isBlank()) {
                trySend(emptyList())
                awaitClose { }
                return@callbackFlow
            }
            val registration = db.collection("invitations")
                .whereEqualTo("fromUid", currentUid)
                .whereEqualTo("status", InvitationStatus.PENDING.name)
                .addSnapshotListener { snapshot, error ->
                    if (error != null || snapshot == null) {
                        trySend(emptyList())
                        return@addSnapshotListener
                    }
                    val now = System.currentTimeMillis()
                    val invitations = snapshot.documents.mapNotNull { doc ->
                        doc.toObject(SharingInvitation::class.java)?.copy(id = doc.id)
                    }.filter { !it.isExpired(now) }
                        .sortedByDescending { it.createdAt }
                    trySend(invitations)
                }
            awaitClose { registration.remove() }
        }

    override fun observeActiveSessions(currentUid: String): Flow<List<CameraSession>> =
        callbackFlow {
            val db = firestore
            if (db == null || currentUid.isBlank()) {
                trySend(emptyList())
                awaitClose { }
                return@callbackFlow
            }
            val registration = db.collection("sessions")
                .whereIn("status", listOf(SessionStatus.NEGOTIATING.name, SessionStatus.ACTIVE.name))
                .addSnapshotListener { snapshot, error ->
                    if (error != null || snapshot == null) {
                        trySend(emptyList())
                        return@addSnapshotListener
                    }
                    val sessions = snapshot.documents.mapNotNull { doc ->
                        doc.toObject(CameraSession::class.java)?.copy(id = doc.id)
                    }.filter {
                        (it.ownerUid == currentUid || it.viewerUid == currentUid) && it.isTokenValid()
                    }.sortedByDescending { it.createdAt }
                    trySend(sessions)
                }
            awaitClose { registration.remove() }
        }

    override fun observeSession(sessionId: String): Flow<CameraSession?> = callbackFlow {
        val db = firestore
        if (db == null || sessionId.isBlank()) {
            trySend(null)
            awaitClose { }
            return@callbackFlow
        }
        val registration = db.collection("sessions").document(sessionId)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null || !snapshot.exists()) {
                    trySend(null)
                    return@addSnapshotListener
                }
                trySend(snapshot.toObject(CameraSession::class.java)?.copy(id = snapshot.id))
            }
        awaitClose { registration.remove() }
    }

    override suspend fun sendInvitation(
        fromUser: UserProfile,
        targetUser: UserProfile
    ): Result<SharingInvitation> = runCatching {
        val db = requireNotNull(firestore) { "Firestore is not configured." }
        require(fromUser.uid != targetUser.uid) { "Cannot invite yourself." }

        val now = System.currentTimeMillis()
        val invitationId = UUID.randomUUID().toString()
        val invitation = SharingInvitation(
            id = invitationId,
            fromUid = fromUser.uid,
            fromName = fromUser.displayName.ifBlank { fromUser.email },
            fromEmail = fromUser.email,
            toUid = targetUser.uid,
            toEmail = targetUser.email,
            status = InvitationStatus.PENDING.name,
            sessionToken = SessionTokenManager.generateToken(),
            expiresAt = SessionTokenManager.computeExpiry(SessionTokenManager.DEFAULT_INVITATION_TTL_MS, now),
            createdAt = now
        )
        db.collection("invitations").document(invitationId).set(invitation).await()
        invitation
    }

    override suspend fun acceptInvitation(
        invitation: SharingInvitation,
        cameraOwner: UserProfile
    ): Result<CameraSession> = runCatching {
        val db = requireNotNull(firestore) { "Firestore is not configured." }
        require(!invitation.isExpired()) { "This invitation has expired." }
        require(invitation.toUid == cameraOwner.uid) { "Only the invited camera owner can approve this request." }

        val now = System.currentTimeMillis()
        val sessionId = invitation.id
        val session = CameraSession(
            id = sessionId,
            ownerUid = cameraOwner.uid,
            ownerName = cameraOwner.displayName.ifBlank { cameraOwner.email },
            viewerUid = invitation.fromUid,
            viewerName = invitation.fromName.ifBlank { invitation.fromEmail },
            status = SessionStatus.NEGOTIATING.name,
            sessionToken = SessionTokenManager.generateToken(),
            expiresAt = SessionTokenManager.computeExpiry(SessionTokenManager.DEFAULT_SESSION_TTL_MS, now),
            cameraFacing = CameraFacing.BACK.name,
            qualityPreset = VideoQualityPreset.MEDIUM.name,
            createdAt = now
        )

        db.runBatch { batch ->
            batch.update(
                db.collection("invitations").document(invitation.id),
                "status",
                InvitationStatus.ACCEPTED.name
            )
            batch.set(db.collection("sessions").document(sessionId), session)
        }.await()

        session
    }

    override suspend fun rejectInvitation(invitationId: String): Result<Unit> = runCatching {
        val db = requireNotNull(firestore) { "Firestore is not configured." }
        db.collection("invitations").document(invitationId)
            .update("status", InvitationStatus.REJECTED.name)
            .await()
    }

    override suspend fun cancelInvitation(invitationId: String): Result<Unit> = runCatching {
        val db = requireNotNull(firestore) { "Firestore is not configured." }
        db.collection("invitations").document(invitationId)
            .update("status", InvitationStatus.REVOKED.name)
            .await()
    }

    override suspend fun terminateSession(sessionId: String, terminatedByUid: String): Result<Unit> =
        runCatching {
            val db = requireNotNull(firestore) { "Firestore is not configured." }
            db.collection("sessions").document(sessionId)
                .update(
                    mapOf(
                        "status" to SessionStatus.ENDED.name,
                        "endedAt" to System.currentTimeMillis(),
                        "endedByUid" to terminatedByUid
                    )
                )
                .await()
        }
}
