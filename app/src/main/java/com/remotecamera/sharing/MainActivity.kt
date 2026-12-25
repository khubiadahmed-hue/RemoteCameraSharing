package com.remotecamera.sharing

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.remotecamera.sharing.ui.auth.AuthViewModel
import com.remotecamera.sharing.ui.camera.CameraViewModel
import com.remotecamera.sharing.ui.dashboard.DashboardViewModel
import com.remotecamera.sharing.ui.navigation.RemoteCameraNavHost
import com.remotecamera.sharing.ui.theme.RemoteCameraSharingTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* handled gracefully */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNotificationPermissionIfNeeded()

        val app = application as RemoteCameraApp
        val container = app.container

        setContent {
            val systemDark = isSystemInDarkTheme()
            var isDarkTheme by rememberSaveable { mutableStateOf(systemDark) }

            val authViewModel: AuthViewModel = viewModel(
                factory = AuthViewModel.Factory(
                    authRepository = container.authRepository,
                    isFirebaseConfigured = container.isFirebaseConfigured
                )
            )
            val dashboardViewModel: DashboardViewModel = viewModel(
                factory = DashboardViewModel.Factory(
                    authRepository = container.authRepository,
                    dashboardRepository = container.dashboardRepository
                )
            )
            val cameraViewModel: CameraViewModel = viewModel(
                factory = CameraViewModel.Factory(
                    application = app,
                    authRepository = container.authRepository,
                    dashboardRepository = container.dashboardRepository,
                    signalingRepository = container.signalingRepository
                )
            )

            RemoteCameraSharingTheme(darkTheme = isDarkTheme) {
                RemoteCameraNavHost(
                    authViewModel = authViewModel,
                    dashboardViewModel = dashboardViewModel,
                    cameraViewModel = cameraViewModel,
                    isDarkTheme = isDarkTheme,
                    onToggleTheme = { isDarkTheme = it }
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val container = (application as RemoteCameraApp).container
        lifecycleScope.launch {
            container.authRepository.setOnlineStatus(true)
        }
    }

    override fun onStop() {
        super.onStop()
        val container = (application as RemoteCameraApp).container
        lifecycleScope.launch {
            container.authRepository.setOnlineStatus(false)
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
