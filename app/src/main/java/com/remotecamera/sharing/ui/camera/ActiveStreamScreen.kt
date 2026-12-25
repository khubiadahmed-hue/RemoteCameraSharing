package com.remotecamera.sharing.ui.camera

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.remotecamera.sharing.data.model.VideoQualityPreset
import com.remotecamera.sharing.webrtc.WebRtcConnectionState
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActiveStreamScreen(
    sessionId: String,
    viewModel: CameraViewModel,
    onSessionEnded: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var localRenderer by remember { mutableStateOf<SurfaceViewRenderer?>(null) }
    var remoteRenderer by remember { mutableStateOf<SurfaceViewRenderer?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshPermissionState()
    }

    LaunchedEffect(uiState.sessionEndedReason) {
        if (uiState.sessionEndedReason != null) {
            onSessionEnded()
        }
    }

    DisposableEffect(sessionId) {
        onDispose {
            localRenderer?.release()
            remoteRenderer?.release()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(
                                    if (uiState.connectionState == WebRtcConnectionState.CONNECTED) {
                                        Color(0xFFD32F2F)
                                    } else {
                                        Color(0xFFF57C00)
                                    }
                                )
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = if (uiState.isCameraOwner) "LIVE CAMERA SHARING" else "LIVE REMOTE STREAM",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "WebRTC: ${uiState.connectionState.name}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Visible active-camera banner for transparency
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (uiState.isCameraOwner) {
                        "Your camera is actively streaming to ${uiState.session?.viewerName ?: "viewer"}."
                    } else {
                        "Viewing authorized live camera feed from ${uiState.session?.ownerName ?: "owner"}."
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                AndroidView(
                    factory = { ctx ->
                        SurfaceViewRenderer(ctx).apply {
                            init(viewModel.eglBaseContext, null)
                            setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FIT)
                            if (uiState.isCameraOwner) {
                                localRenderer = this
                            } else {
                                remoteRenderer = this
                            }
                            viewModel.startSession(
                                sessionId = sessionId,
                                localRenderer = this,
                                remoteRenderer = this
                            )
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )

                if (uiState.isCameraOwner && !uiState.hasCameraPermission) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Camera permission required", color = Color.White)
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                            Text("Grant Permission")
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (uiState.isCameraOwner) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VideoQualityPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = uiState.qualityPreset == preset,
                                onClick = { viewModel.changeQuality(preset) },
                                label = { Text(preset.name) }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (uiState.isCameraOwner) {
                        OutlinedButton(
                            onClick = { viewModel.switchCamera() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Cameraswitch, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Switch Camera")
                        }
                    } else {
                        OutlinedButton(
                            onClick = { viewModel.reconnect() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Reconnect")
                        }
                    }

                    Button(
                        onClick = { viewModel.stopSession("Stopped by user") },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.CallEnd, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (uiState.isCameraOwner) "Stop Sharing" else "Disconnect")
                    }
                }
            }
        }
    }
}
