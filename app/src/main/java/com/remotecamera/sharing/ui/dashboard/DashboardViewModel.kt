package com.remotecamera.sharing.ui.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.remotecamera.sharing.data.model.CameraSession
import com.remotecamera.sharing.data.model.SharingInvitation
import com.remotecamera.sharing.data.model.UserProfile
import com.remotecamera.sharing.data.repository.AuthRepository
import com.remotecamera.sharing.data.repository.DashboardRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DashboardUiState(
    val currentUser: UserProfile? = null,
    val connectedUsers: List<UserProfile> = emptyList(),
    val incomingInvitations: List<SharingInvitation> = emptyList(),
    val outgoingInvitations: List<SharingInvitation> = emptyList(),
    val activeSessions: List<CameraSession> = emptyList(),
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class DashboardViewModel(
    private val authRepository: AuthRepository,
    private val dashboardRepository: DashboardRepository
) : ViewModel() {

    private val _transientState = MutableStateFlow(TransientUi())
    private val transientState = _transientState.asStateFlow()

    private data class TransientUi(
        val isBusy: Boolean = false,
        val statusMessage: String? = null,
        val errorMessage: String? = null
    )

    val uiState: StateFlow<DashboardUiState> = authRepository.currentUser
        .flatMapLatest { user ->
            if (user == null) {
                flowOf(DashboardUiState())
            } else {
                combine(
                    dashboardRepository.observeUsers(user.uid),
                    dashboardRepository.observeIncomingInvitations(user.uid),
                    dashboardRepository.observeOutgoingInvitations(user.uid),
                    dashboardRepository.observeActiveSessions(user.uid),
                    transientState
                ) { users, incoming, outgoing, sessions, transient ->
                    DashboardUiState(
                        currentUser = user,
                        connectedUsers = users,
                        incomingInvitations = incoming,
                        outgoingInvitations = outgoing,
                        activeSessions = sessions,
                        isBusy = transient.isBusy,
                        statusMessage = transient.statusMessage,
                        errorMessage = transient.errorMessage
                    )
                }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = DashboardUiState()
        )

    fun sendInvitation(targetUser: UserProfile) {
        val current = uiState.value.currentUser ?: return
        viewModelScope.launch {
            _transientState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
            val result = dashboardRepository.sendInvitation(current, targetUser)
            _transientState.update {
                if (result.isSuccess) {
                    it.copy(
                        isBusy = false,
                        statusMessage = "Invitation sent to ${targetUser.displayName.ifBlank { targetUser.email }}"
                    )
                } else {
                    it.copy(
                        isBusy = false,
                        errorMessage = result.exceptionOrNull()?.localizedMessage ?: "Failed to send invitation."
                    )
                }
            }
        }
    }

    fun acceptInvitation(
        invitation: SharingInvitation,
        onSessionReady: (CameraSession) -> Unit
    ) {
        val current = uiState.value.currentUser ?: return
        viewModelScope.launch {
            _transientState.update { it.copy(isBusy = true, errorMessage = null) }
            val result = dashboardRepository.acceptInvitation(invitation, current)
            _transientState.update {
                it.copy(
                    isBusy = false,
                    errorMessage = result.exceptionOrNull()?.localizedMessage
                )
            }
            result.getOrNull()?.let(onSessionReady)
        }
    }

    fun rejectInvitation(invitationId: String) {
        viewModelScope.launch {
            dashboardRepository.rejectInvitation(invitationId)
            _transientState.update { it.copy(statusMessage = "Invitation rejected.") }
        }
    }

    fun cancelInvitation(invitationId: String) {
        viewModelScope.launch {
            dashboardRepository.cancelInvitation(invitationId)
            _transientState.update { it.copy(statusMessage = "Invitation cancelled.") }
        }
    }

    fun disconnectSession(sessionId: String) {
        val uid = uiState.value.currentUser?.uid ?: return
        viewModelScope.launch {
            dashboardRepository.terminateSession(sessionId, uid)
            _transientState.update { it.copy(statusMessage = "Camera session terminated.") }
        }
    }

    fun updateDisplayName(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val result = authRepository.updateDisplayName(name)
            _transientState.update {
                if (result.isSuccess) it.copy(statusMessage = "Profile updated.")
                else it.copy(errorMessage = result.exceptionOrNull()?.localizedMessage)
            }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            authRepository.signOut()
        }
    }

    fun clearMessages() {
        _transientState.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    class Factory(
        private val authRepository: AuthRepository,
        private val dashboardRepository: DashboardRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return DashboardViewModel(authRepository, dashboardRepository) as T
        }
    }
}
