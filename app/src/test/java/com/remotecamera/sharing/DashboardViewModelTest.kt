package com.remotecamera.sharing

import com.remotecamera.sharing.data.model.CameraSession
import com.remotecamera.sharing.data.model.SharingInvitation
import com.remotecamera.sharing.data.model.UserProfile
import com.remotecamera.sharing.data.repository.AuthRepository
import com.remotecamera.sharing.data.repository.DashboardRepository
import com.remotecamera.sharing.ui.dashboard.DashboardViewModel
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DashboardViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val owner = UserProfile(uid = "owner-1", email = "owner@test.com", displayName = "Owner")
    private val viewer = UserProfile(uid = "viewer-1", email = "viewer@test.com", displayName = "Viewer", isOnline = true)

    private lateinit var authRepo: AuthRepository
    private lateinit var dashboardRepo: DashboardRepository

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        authRepo = mockk(relaxed = true)
        dashboardRepo = mockk(relaxed = true)

        every { authRepo.currentUser } returns MutableStateFlow(owner)
        every { dashboardRepo.observeUsers(owner.uid) } returns flowOf(listOf(viewer))
        every { dashboardRepo.observeIncomingInvitations(owner.uid) } returns flowOf(emptyList())
        every { dashboardRepo.observeOutgoingInvitations(owner.uid) } returns flowOf(emptyList())
        every { dashboardRepo.observeActiveSessions(owner.uid) } returns flowOf(emptyList())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `sendInvitation delegates to repository and updates status message`() = runTest {
        val invitation = SharingInvitation(id = "inv-1", fromUid = owner.uid, toUid = viewer.uid)
        coEvery { dashboardRepo.sendInvitation(owner, viewer) } returns Result.success(invitation)

        val viewModel = DashboardViewModel(authRepo, dashboardRepo)
        val collectJob = launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        viewModel.sendInvitation(viewer)
        advanceUntilIdle()

        coVerify(exactly = 1) { dashboardRepo.sendInvitation(owner, viewer) }
        assertEquals("Invitation sent to Viewer", viewModel.uiState.value.statusMessage)
        collectJob.cancel()
    }

    @Test
    fun `disconnectSession terminates active session`() = runTest {
        coEvery { dashboardRepo.terminateSession("sess-1", owner.uid) } returns Result.success(Unit)

        val viewModel = DashboardViewModel(authRepo, dashboardRepo)
        val collectJob = launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        viewModel.disconnectSession("sess-1")
        advanceUntilIdle()

        coVerify(exactly = 1) { dashboardRepo.terminateSession("sess-1", owner.uid) }
        assertEquals("Camera session terminated.", viewModel.uiState.value.statusMessage)
        collectJob.cancel()
    }
}
