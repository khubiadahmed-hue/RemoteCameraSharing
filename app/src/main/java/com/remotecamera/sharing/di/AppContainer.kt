package com.remotecamera.sharing.di

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging
import com.remotecamera.sharing.data.repository.AuthRepository
import com.remotecamera.sharing.data.repository.DashboardRepository
import com.remotecamera.sharing.data.repository.FirebaseAuthRepository
import com.remotecamera.sharing.data.repository.FirestoreDashboardRepository
import com.remotecamera.sharing.data.repository.FirestoreSignalingRepository
import com.remotecamera.sharing.data.repository.SignalingRepository
import com.remotecamera.sharing.security.FirebaseConfigHelper

class AppContainer(context: Context) {
    val isFirebaseConfigured: Boolean = FirebaseConfigHelper.isFirebaseConfigured(context)

    private val firebaseAuth: FirebaseAuth? =
        if (isFirebaseConfigured) FirebaseAuth.getInstance() else null

    private val firestore: FirebaseFirestore? =
        if (isFirebaseConfigured) FirebaseFirestore.getInstance() else null

    private val messaging: FirebaseMessaging? =
        if (isFirebaseConfigured) FirebaseMessaging.getInstance() else null

    val authRepository: AuthRepository = FirebaseAuthRepository(firebaseAuth, firestore, messaging)
    val dashboardRepository: DashboardRepository = FirestoreDashboardRepository(firestore)
    val signalingRepository: SignalingRepository = FirestoreSignalingRepository(firestore)
}
