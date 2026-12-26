package cl.frabarz.hacam.ui.live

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
    const val POWER = "live_power"
}

@Composable
fun LiveScreen(
    uiState: LiveUiState,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize()) {
        when (uiState.connection) {
            LiveConnectionState.DISCONNECTED -> DisconnectedGate(uiState, onConnect)
            LiveConnectionState.CONNECTING -> ConnectingGate()
            LiveConnectionState.ERROR -> ErrorGate(uiState.error ?: "Camera error", onConnect)
            LiveConnectionState.CONNECTED -> ConnectedContent(uiState, onDisconnect)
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
private fun ConnectedContent(uiState: LiveUiState, onDisconnect: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .testTag(LiveTestTags.PREVIEW),
            contentAlignment = Alignment.Center,
        ) {
            Text("Camera connected")
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = uiState.cameraInfo?.let { "${it.model} · ${it.firmware}" } ?: "HaCam",
                style = MaterialTheme.typography.bodyLarge,
            )
            Button(onClick = onDisconnect, modifier = Modifier.testTag(LiveTestTags.POWER)) {
                Text("Disconnect")
            }
        }
    }
}
