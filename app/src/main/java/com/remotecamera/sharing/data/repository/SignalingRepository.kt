package com.remotecamera.sharing.data.repository

import com.google.firebase.firestore.FirebaseFirestore
import com.remotecamera.sharing.data.model.CameraFacing
import com.remotecamera.sharing.data.model.IceCandidateData
import com.remotecamera.sharing.data.model.SessionDescriptionData
import com.remotecamera.sharing.data.model.SessionStatus
import com.remotecamera.sharing.data.model.VideoQualityPreset
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

interface SignalingRepository {
    suspend fun sendOffer(sessionId: String, offer: SessionDescriptionData): Result<Unit>
    suspend fun sendAnswer(sessionId: String, answer: SessionDescriptionData): Result<Unit>
    suspend fun sendIceCandidate(sessionId: String, candidate: IceCandidateData): Result<Unit>
    suspend fun updateSessionStatus(sessionId: String, status: SessionStatus): Result<Unit>
    suspend fun updateCameraFacing(sessionId: String, facing: CameraFacing): Result<Unit>
    suspend fun updateQualityPreset(sessionId: String, preset: VideoQualityPreset): Result<Unit>

    fun observeOffer(sessionId: String): Flow<SessionDescriptionData?>
    fun observeAnswer(sessionId: String): Flow<SessionDescriptionData?>
    fun observeRemoteIceCandidates(sessionId: String, localUid: String): Flow<IceCandidateData>
}

class FirestoreSignalingRepository(
    private val firestore: FirebaseFirestore?
) : SignalingRepository {

    override suspend fun sendOffer(sessionId: String, offer: SessionDescriptionData): Result<Unit> =
        runCatching {
            val db = requireNotNull(firestore) { "Firestore is not configured." }
            db.collection("sessions").document(sessionId)
                .collection("signaling").document("offer")
                .set(offer)
                .await()
        }

    override suspend fun sendAnswer(sessionId: String, answer: SessionDescriptionData): Result<Unit> =
        runCatching {
            val db = requireNotNull(firestore) { "Firestore is not configured." }
            db.collection("sessions").document(sessionId)
                .collection("signaling").document("answer")
                .set(answer)
                .await()
        }

    override suspend fun sendIceCandidate(
        sessionId: String,
        candidate: IceCandidateData
    ): Result<Unit> = runCatching {
        val db = requireNotNull(firestore) { "Firestore is not configured." }
        db.collection("sessions").document(sessionId)
            .collection("iceCandidates")
            .add(candidate)
            .await()
    }

    override suspend fun updateSessionStatus(sessionId: String, status: SessionStatus): Result<Unit> =
        runCatching {
            val db = requireNotNull(firestore) { "Firestore is not configured." }
            db.collection("sessions").document(sessionId)
                .update("status", status.name)
                .await()
        }

    override suspend fun updateCameraFacing(sessionId: String, facing: CameraFacing): Result<Unit> =
        runCatching {
            val db = requireNotNull(firestore) { "Firestore is not configured." }
            db.collection("sessions").document(sessionId)
                .update("cameraFacing", facing.name)
                .await()
        }

    override suspend fun updateQualityPreset(
        sessionId: String,
        preset: VideoQualityPreset
    ): Result<Unit> = runCatching {
        val db = requireNotNull(firestore) { "Firestore is not configured." }
        db.collection("sessions").document(sessionId)
            .update("qualityPreset", preset.name)
            .await()
    }

    override fun observeOffer(sessionId: String): Flow<SessionDescriptionData?> = callbackFlow {
        val db = firestore
        if (db == null) {
            awaitClose { }
            return@callbackFlow
        }
        val reg = db.collection("sessions").document(sessionId)
            .collection("signaling").document("offer")
            .addSnapshotListener { snapshot, error ->
                if (error == null && snapshot != null && snapshot.exists()) {
                    trySend(snapshot.toObject(SessionDescriptionData::class.java))
                }
            }
        awaitClose { reg.remove() }
    }

    override fun observeAnswer(sessionId: String): Flow<SessionDescriptionData?> = callbackFlow {
        val db = firestore
        if (db == null) {
            awaitClose { }
            return@callbackFlow
        }
        val reg = db.collection("sessions").document(sessionId)
            .collection("signaling").document("answer")
            .addSnapshotListener { snapshot, error ->
                if (error == null && snapshot != null && snapshot.exists()) {
                    trySend(snapshot.toObject(SessionDescriptionData::class.java))
                }
            }
        awaitClose { reg.remove() }
    }

    override fun observeRemoteIceCandidates(
        sessionId: String,
        localUid: String
    ): Flow<IceCandidateData> = callbackFlow {
        val db = firestore
        if (db == null) {
            awaitClose { }
            return@callbackFlow
        }
        val seenIds = mutableSetOf<String>()
        val reg = db.collection("sessions").document(sessionId)
            .collection("iceCandidates")
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                for (doc in snapshot.documents) {
                    if (seenIds.add(doc.id)) {
                        val candidate = doc.toObject(IceCandidateData::class.java)?.copy(id = doc.id)
                        if (candidate != null && candidate.senderUid != localUid) {
                            trySend(candidate)
                        }
                    }
                }
            }
        awaitClose { reg.remove() }
    }
}
