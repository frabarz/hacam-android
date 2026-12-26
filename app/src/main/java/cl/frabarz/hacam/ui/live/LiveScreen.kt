package cl.frabarz.hacam.ui.live

import android.view.Surface
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cl.frabarz.hacam.R

object LiveTestTags {
    const val CONNECT = "live_connect"
    const val PROGRESS = "live_progress"
    const val PREVIEW = "live_preview"
    const val ERROR = "live_error"
    const val RETRY = "live_retry"
    const val STATUS = "live_status"
    const val POWER = "live_power"
    const val SHUTTER = "live_shutter"
    const val RECORD = "live_record"
    const val RESOLUTION = "live_resolution"
    const val PROJECTION = "live_projection"
    const val LEVEL = "live_level"
    const val SETTINGS = "live_settings"
    const val THERMAL_WARNING = "live_thermal_warning"
    const val RETRY_LIVE = "live_retry_live"
}

@Composable
fun LiveScreen(
    uiState: LiveUiState,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onPowerOff: () -> Unit = onDisconnect,
    onSurfaceReady: (Surface?) -> Unit = {},
    onStartLive: () -> Unit = {},
    onCycleResolution: () -> Unit = {},
    onCycleProjection: () -> Unit = {},
    onToggleLeveling: () -> Unit = {},
    onCapturePhoto: () -> Unit = {},
    onToggleRecording: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    previewContent: @Composable (LiveUiState) -> Unit = { state ->
        PanoPreview(uiState = state, onSurfaceReady = onSurfaceReady, modifier = Modifier.fillMaxSize())
    },
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize()) {
        when (uiState.connection) {
            LiveConnectionState.DISCONNECTED -> DisconnectedGate(uiState, onConnect)
            LiveConnectionState.CONNECTING -> ConnectingGate()
            LiveConnectionState.ERROR -> ErrorGate(uiState.error ?: "Camera error", onConnect)
            LiveConnectionState.CONNECTED -> ConnectedContent(
                uiState = uiState,
                onDisconnect = onDisconnect,
                onPowerOff = onPowerOff,
                onStartLive = onStartLive,
                onCycleResolution = onCycleResolution,
                onCycleProjection = onCycleProjection,
                onToggleLeveling = onToggleLeveling,
                onCapturePhoto = onCapturePhoto,
                onToggleRecording = onToggleRecording,
                onOpenSettings = onOpenSettings,
                previewContent = previewContent,
            )
        }
    }
}

@Composable
private fun DisconnectedGate(uiState: LiveUiState, onConnect: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall)
        Text(
            text = if (uiState.cameraPresent) "Camera detected — tap connect" else stringResource(R.string.camera_not_connected),
            modifier = Modifier.padding(12.dp),
            textAlign = TextAlign.Center,
        )
        uiState.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(
            onClick = onConnect,
            modifier = Modifier.padding(top = 12.dp).testTag(LiveTestTags.CONNECT),
        ) { Text("Connect camera") }
    }
}

@Composable
private fun ConnectingGate() {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(modifier = Modifier.testTag(LiveTestTags.PROGRESS))
        Text("Connecting…", modifier = Modifier.padding(top = 12.dp))
    }
}

@Composable
private fun ErrorGate(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = message,
            modifier = Modifier.testTag(LiveTestTags.ERROR),
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
        )
        Button(
            onClick = onRetry,
            modifier = Modifier.padding(top = 12.dp).testTag(LiveTestTags.RETRY),
        ) { Text(stringResource(R.string.action_retry)) }
    }
}

@Composable
private fun ConnectedContent(
    uiState: LiveUiState,
    onDisconnect: () -> Unit,
    onPowerOff: () -> Unit,
    onStartLive: () -> Unit,
    onCycleResolution: () -> Unit,
    onCycleProjection: () -> Unit,
    onToggleLeveling: () -> Unit,
    onCapturePhoto: () -> Unit,
    onToggleRecording: () -> Unit,
    onOpenSettings: () -> Unit,
    previewContent: @Composable (LiveUiState) -> Unit,
) {
    LaunchedEffect(uiState.connection) {
        if (uiState.connection == LiveConnectionState.CONNECTED && !uiState.isLive) onStartLive()
    }
    Column(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .testTag(LiveTestTags.PREVIEW),
        ) {
            previewContent(uiState)
            if (uiState.thermalWarning) {
                Text(
                    text = "Camera is warm — watch the temperature",
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 48.dp)
                        .background(MaterialTheme.colorScheme.errorContainer)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag(LiveTestTags.THERMAL_WARNING),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
            Text(
                text = statusText(uiState),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp)
                    .testTag(LiveTestTags.STATUS),
                style = MaterialTheme.typography.labelLarge,
            )
            if (!uiState.isLive) {
                Button(
                    onClick = onStartLive,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .testTag(LiveTestTags.RETRY_LIVE),
                ) { Text("Retry live") }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(onClick = onCycleResolution, modifier = Modifier.testTag(LiveTestTags.RESOLUTION)) {
                Text(uiState.liveResolution.label)
            }
            Button(onClick = onCycleProjection, modifier = Modifier.testTag(LiveTestTags.PROJECTION)) {
                Text(uiState.projection.label)
            }
            Button(onClick = onToggleLeveling, modifier = Modifier.testTag(LiveTestTags.LEVEL)) {
                Text(if (uiState.levelEnabled) "Level on" else "Level off")
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(onClick = onOpenSettings, modifier = Modifier.testTag(LiveTestTags.SETTINGS)) {
                Text("Settings")
            }
            Button(onClick = onPowerOff, modifier = Modifier.testTag(LiveTestTags.POWER)) {
                Text("Power off")
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = onCapturePhoto,
                enabled = !uiState.isSavingPhoto && !uiState.isRecording,
                modifier = Modifier.testTag(LiveTestTags.SHUTTER),
            ) {
                Text(if (uiState.isSavingPhoto) "Saving…" else "Photo")
            }
            Button(
                onClick = onToggleRecording,
                enabled = !uiState.isSavingPhoto,
                modifier = Modifier.testTag(LiveTestTags.RECORD),
            ) {
                Text(if (uiState.isRecording) "Stop ${uiState.recordingSeconds}s" else "Record")
            }
        }
    }
}

private fun statusText(uiState: LiveUiState): String {
    val info = uiState.cameraInfo
    return buildString {
        if (info != null) append(info.model).append(" · ")
        append(uiState.liveResolution.label)
        if (uiState.fps > 0) append(" · ").append(uiState.fps).append(" fps")
        if (uiState.isRecording) append(" · REC ").append(uiState.recordingSeconds).append("s")
        if (uiState.thermal != cl.frabarz.hacam.camera.ThermalStatus.OK) {
            append(" · ").append(uiState.thermal.name)
        }
    }
}
