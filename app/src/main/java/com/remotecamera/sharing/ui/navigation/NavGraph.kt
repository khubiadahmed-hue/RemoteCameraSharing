package com.remotecamera.sharing.ui.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.remotecamera.sharing.ui.auth.AuthScreen
import com.remotecamera.sharing.ui.auth.AuthViewModel
import com.remotecamera.sharing.ui.camera.ActiveStreamScreen
import com.remotecamera.sharing.ui.camera.CameraPreviewScreen
import com.remotecamera.sharing.ui.camera.CameraViewModel
import com.remotecamera.sharing.ui.dashboard.DashboardScreen
import com.remotecamera.sharing.ui.dashboard.DashboardViewModel
import com.remotecamera.sharing.ui.invitations.InvitationsScreen
import com.remotecamera.sharing.ui.profile.ProfileScreen

object Routes {
    const val DASHBOARD = "dashboard"
    const val INVITATIONS = "invitations"
    const val PROFILE = "profile"
    const val CAMERA_PREVIEW = "camera_preview"
    const val ACTIVE_STREAM = "active_stream/{sessionId}"

    fun activeStream(sessionId: String) = "active_stream/$sessionId"
}

@Composable
fun RemoteCameraNavHost(
    authViewModel: AuthViewModel,
    dashboardViewModel: DashboardViewModel,
    cameraViewModel: CameraViewModel,
    isDarkTheme: Boolean,
    onToggleTheme: (Boolean) -> Unit
) {
    val currentUser by authViewModel.currentUser.collectAsStateWithLifecycle()

    if (currentUser == null) {
        AuthScreen(viewModel = authViewModel)
        return
    }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val dashboardState by dashboardViewModel.uiState.collectAsStateWithLifecycle()

    val showBottomBar = currentRoute in setOf(
        Routes.DASHBOARD,
        Routes.INVITATIONS,
        Routes.PROFILE
    )

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    NavigationBarItem(
                        selected = currentRoute == Routes.DASHBOARD,
                        onClick = {
                            navController.navigate(Routes.DASHBOARD) {
                                launchSingleTop = true
                                popUpTo(Routes.DASHBOARD)
                            }
                        },
                        icon = { Icon(Icons.Default.Dashboard, contentDescription = null) },
                        label = { Text("Dashboard") }
                    )
                    NavigationBarItem(
                        selected = currentRoute == Routes.INVITATIONS,
                        onClick = {
                            navController.navigate(Routes.INVITATIONS) {
                                launchSingleTop = true
                            }
                        },
                        icon = {
                            BadgedBox(
                                badge = {
                                    val count = dashboardState.incomingInvitations.size
                                    if (count > 0) {
                                        Badge { Text(count.toString()) }
                                    }
                                }
                            ) {
                                Icon(Icons.Default.Mail, contentDescription = null)
                            }
                        },
                        label = { Text("Invitations") }
                    )
                    NavigationBarItem(
                        selected = currentRoute == Routes.PROFILE,
                        onClick = {
                            navController.navigate(Routes.PROFILE) {
                                launchSingleTop = true
                            }
                        },
                        icon = { Icon(Icons.Default.Person, contentDescription = null) },
                        label = { Text("Profile") }
                    )
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Routes.DASHBOARD,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(Routes.DASHBOARD) {
                DashboardScreen(
                    viewModel = dashboardViewModel,
                    onOpenCameraPreview = { navController.navigate(Routes.CAMERA_PREVIEW) },
                    onJoinSession = { session ->
                        navController.navigate(Routes.activeStream(session.id))
                    },
                    onOpenInvitations = { navController.navigate(Routes.INVITATIONS) }
                )
            }
            composable(Routes.INVITATIONS) {
                InvitationsScreen(
                    viewModel = dashboardViewModel,
                    onSessionApproved = { session ->
                        navController.navigate(Routes.activeStream(session.id))
                    }
                )
            }
            composable(Routes.PROFILE) {
                ProfileScreen(
                    viewModel = dashboardViewModel,
                    isDarkTheme = isDarkTheme,
                    onToggleTheme = onToggleTheme
                )
            }
            composable(Routes.CAMERA_PREVIEW) {
                CameraPreviewScreen(
                    viewModel = cameraViewModel,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(
                route = Routes.ACTIVE_STREAM,
                arguments = listOf(navArgument("sessionId") { type = NavType.StringType })
            ) { entry ->
                val sessionId = entry.arguments?.getString("sessionId").orEmpty()
                ActiveStreamScreen(
                    sessionId = sessionId,
                    viewModel = cameraViewModel,
                    onSessionEnded = {
                        navController.popBackStack(Routes.DASHBOARD, inclusive = false)
                    }
                )
            }
        }
    }
}
