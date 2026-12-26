package cl.frabarz.hacam.ui.live

import android.view.Surface
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cl.frabarz.hacam.R
import cl.frabarz.hacam.media.SavedMedia
import cl.frabarz.hacam.ui.theme.HaCamBackground
import cl.frabarz.hacam.ui.theme.HaCamError
import cl.frabarz.hacam.ui.theme.HaCamWarning

object LiveTestTags {
    const val CONNECT = "live_connect"
    const val PROGRESS = "live_progress"
    const val PREVIEW = "live_preview"
    const val ERROR = "live_error"
    const val RETRY = "live_retry"
    const val RECORDING_STATUS = "live_recording_status"
    const val SEQUENCE_STATUS = "live_sequence_status"
    const val SHUTTER = "live_shutter"
    const val SHUTTER_DISC = "live_shutter_disc"
    const val SHUTTER_PROGRESS = "live_shutter_progress"
    const val RECORD = "live_record"
    const val RESOLUTION = "live_resolution"
    const val PROJECTION = "live_projection"
    const val LEVEL = "live_level"
    const val TIMER = "live_timer"
    const val COUNTDOWN = "live_countdown"
    const val COUNTDOWN_CANCEL = "live_countdown_cancel"
    const val SETTINGS = "live_settings"
    const val THERMAL_WARNING = "live_thermal_warning"
    const val RETRY_LIVE = "live_retry_live"
    const val SAVED_BANNER = "live_saved_banner"
    const val VIEW_SAVED = "live_view_saved"
    const val DISMISS_MESSAGE = "live_dismiss_message"
}

@Composable
fun LiveScreen(
    uiState: LiveUiState,
    onConnect: () -> Unit,
    onSurfaceReady: (Surface?) -> Unit = {},
    onStartLive: () -> Unit = {},
    onCycleResolution: () -> Unit = {},
    onCycleProjection: () -> Unit = {},
    onToggleLeveling: () -> Unit = {},
    onCapturePhoto: () -> Unit = {},
    onToggleRecording: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onCycleTimer: () -> Unit = {},
    onCancelCountdown: () -> Unit = {},
    previewContent: @Composable (LiveUiState) -> Unit = { state ->
        PanoPreview(uiState = state, onSurfaceReady = onSurfaceReady, modifier = Modifier.fillMaxSize())
    },
    modifier: Modifier = Modifier,
    onViewSaved: (SavedMedia) -> Unit = {},
    onDismissMessage: () -> Unit = {},
) {
    Box(modifier = modifier.fillMaxSize()) {
        when (uiState.connection) {
            LiveConnectionState.DISCONNECTED -> DisconnectedGate(uiState, onConnect)
            LiveConnectionState.CONNECTING -> ConnectingGate()
            LiveConnectionState.ERROR -> ErrorGate(uiState.error ?: "Camera error", onConnect)
            LiveConnectionState.CONNECTED -> ConnectedContent(
                uiState = uiState,
                onStartLive = onStartLive,
                onCycleResolution = onCycleResolution,
                onCycleProjection = onCycleProjection,
                onToggleLeveling = onToggleLeveling,
                onCapturePhoto = onCapturePhoto,
                onToggleRecording = onToggleRecording,
                onOpenSettings = onOpenSettings,
                onCycleTimer = onCycleTimer,
                onCancelCountdown = onCancelCountdown,
                onViewSaved = onViewSaved,
                onDismissMessage = onDismissMessage,
                previewContent = previewContent,
            )
        }
    }
}

@Composable
private fun DisconnectedGate(uiState: LiveUiState, onConnect: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall)
        Text(
            text = if (uiState.cameraPresent) "Camera detected — tap connect" else stringResource(R.string.camera_not_connected),
            modifier = Modifier.padding(12.dp),
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding(),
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
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .padding(24.dp),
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
    onStartLive: () -> Unit,
    onCycleResolution: () -> Unit,
    onCycleProjection: () -> Unit,
    onToggleLeveling: () -> Unit,
    onCapturePhoto: () -> Unit,
    onToggleRecording: () -> Unit,
    onOpenSettings: () -> Unit,
    onCycleTimer: () -> Unit,
    onCancelCountdown: () -> Unit,
    onViewSaved: (SavedMedia) -> Unit,
    onDismissMessage: () -> Unit,
    previewContent: @Composable (LiveUiState) -> Unit,
) {
    LaunchedEffect(uiState.connection) {
        if (uiState.connection == LiveConnectionState.CONNECTED && !uiState.isLive) onStartLive()
    }
    val countdownActive = uiState.countdown != null
    val captureBusy = uiState.isRecording || uiState.isSavingPhoto || countdownActive

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        Box(modifier = Modifier.fillMaxSize().testTag(LiveTestTags.PREVIEW)) {
            previewContent(uiState)
        }

        // Scrims only; no blur or glass panels.
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(150.dp)
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .64f), Color.Transparent))),
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(300.dp)
                .background(
                    Brush.verticalGradient(
                        *bottomScrimStops().map { it.position to it.color }.toTypedArray(),
                    )
                ),
        )

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (uiState.isRecording) RecordingStatus(uiState.recordingSeconds)
                Spacer(Modifier.weight(1f))
                IconButton(
                    onClick = onOpenSettings,
                    enabled = !captureBusy,
                    modifier = Modifier.testTag(LiveTestTags.SETTINGS),
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = "Camera settings",
                        tint = Color.White.copy(alpha = if (captureBusy) .32f else .92f),
                    )
                }
            }
            if (uiState.thermalWarning) ThermalWarning()
            if (uiState.isSavingPhoto && uiState.photoSequenceTotal > 1) {
                SequenceStatus(
                    index = uiState.photoSequenceIndex,
                    total = uiState.photoSequenceTotal,
                )
            }
            uiState.message?.let { message ->
                CaptureNotice(
                    message = message,
                    saved = uiState.lastSaved,
                    viewEnabled = !uiState.isRecording && !uiState.isSavingPhoto,
                    onViewSaved = onViewSaved,
                    onDismissMessage = onDismissMessage,
                )
            }
        }

        if (!uiState.isLive) {
            Button(
                onClick = onStartLive,
                modifier = Modifier.align(Alignment.Center).testTag(LiveTestTags.RETRY_LIVE),
            ) { Text("Retry live") }
        }

        uiState.countdown?.let { countdown ->
            CountdownOverlay(
                countdown = countdown,
                onCancel = onCancelCountdown,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 12.dp),
        ) {
            AdjustmentRow(
                uiState = uiState,
                onCycleProjection = onCycleProjection,
                onCycleResolution = onCycleResolution,
                onToggleLeveling = onToggleLeveling,
                onCycleTimer = onCycleTimer,
            )
            CaptureRow(
                uiState = uiState,
                onCapturePhoto = onCapturePhoto,
                onToggleRecording = onToggleRecording,
            )
        }
    }
}

@Composable
private fun RecordingStatus(seconds: Int) {
    Row(
        modifier = Modifier.testTag(LiveTestTags.RECORDING_STATUS),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(Modifier.size(8.dp).background(HaCamError, CircleShape))
        Text(
            text = "REC ${formatElapsed(seconds)}",
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
        )
    }
}

@Composable
private fun CountdownOverlay(
    countdown: CaptureCountdown,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xCC080B10))
            .padding(horizontal = 28.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = countdown.secondsRemaining.toString(),
            modifier = Modifier.testTag(LiveTestTags.COUNTDOWN),
            color = Color.White,
            style = MaterialTheme.typography.displayMedium.copy(
                fontSize = 56.sp,
                lineHeight = 60.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
        )
        TextButton(
            onClick = onCancel,
            modifier = Modifier.testTag(LiveTestTags.COUNTDOWN_CANCEL),
        ) {
            Text(text = "Cancel", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun SequenceStatus(index: Int, total: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .background(Color(0xCC080B10))
            .testTag(LiveTestTags.SEQUENCE_STATUS)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "Photo $index of $total",
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
        )
    }
}

@Composable
private fun CaptureNotice(
    message: String,
    saved: SavedMedia?,
    viewEnabled: Boolean,
    onViewSaved: (SavedMedia) -> Unit,
    onDismissMessage: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .background(Color(0xCC080B10))
            .testTag(LiveTestTags.SAVED_BANNER),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = message,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier
                .weight(1f)
                .padding(start = 10.dp, top = 7.dp, bottom = 7.dp),
        )
        if (saved != null) {
            TextButton(
                onClick = { onViewSaved(saved) },
                enabled = viewEnabled,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = Color.White,
                    disabledContentColor = Color.White.copy(alpha = .28f),
                ),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier.testTag(LiveTestTags.VIEW_SAVED),
            ) {
                Text(text = "View", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        } else {
            TextButton(
                onClick = onDismissMessage,
                colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier.testTag(LiveTestTags.DISMISS_MESSAGE),
            ) {
                Text(text = "Dismiss", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun ThermalWarning() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .height(IntrinsicSize.Min)
            .background(Color(0xCC080B10)),
    ) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(HaCamWarning))
        Text(
            text = "Camera is warm",
            color = HaCamWarning,
            fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp).testTag(LiveTestTags.THERMAL_WARNING),
        )
    }
}

@Composable
private fun AdjustmentRow(
    uiState: LiveUiState,
    onCycleProjection: () -> Unit,
    onCycleResolution: () -> Unit,
    onToggleLeveling: () -> Unit,
    onCycleTimer: () -> Unit,
) {
    val countdownActive = uiState.countdown != null
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AdjustmentButton(
            label = uiState.projection.label,
            tag = LiveTestTags.PROJECTION,
            enabled = true,
            selected = null,
            onClick = onCycleProjection,
        )
        AdjustmentButton(
            label = uiState.liveResolution.label,
            tag = LiveTestTags.RESOLUTION,
            enabled = !uiState.isRecording && !countdownActive,
            selected = null,
            onClick = onCycleResolution,
        )
        AdjustmentButton(
            label = "Level",
            tag = LiveTestTags.LEVEL,
            enabled = true,
            selected = uiState.levelEnabled,
            onClick = onToggleLeveling,
        )
        AdjustmentButton(
            label = timerLabel(uiState.timerSeconds),
            tag = LiveTestTags.TIMER,
            enabled = !uiState.isRecording && !uiState.isSavingPhoto && !countdownActive,
            selected = uiState.timerSeconds > 0,
            onClick = onCycleTimer,
        )
    }
}

internal fun timerLabel(seconds: Int): String = when (seconds) {
    0 -> "Timer off"
    3 -> "Timer 3s"
    10 -> "Timer 10s"
    20 -> "Timer 20s"
    else -> "Timer ${seconds}s"
}

@Composable
private fun AdjustmentButton(
    label: String,
    tag: String,
    enabled: Boolean,
    selected: Boolean?,
    onClick: () -> Unit,
) {
    val contentColor = when {
        !enabled -> Color.White.copy(alpha = .28f)
        selected == false -> Color.White.copy(alpha = .62f)
        else -> Color.White
    }
    val semanticsModifier = if (selected != null) {
        Modifier.semantics { this.selected = selected }
    } else {
        Modifier
    }
    TextButton(
        onClick = onClick,
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
        colors = ButtonDefaults.textButtonColors(
            contentColor = contentColor,
            disabledContentColor = Color.White.copy(alpha = .28f),
        ),
        modifier = Modifier.testTag(tag).then(semanticsModifier),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text = label, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = contentColor)
            Box(
                Modifier
                    .padding(top = 5.dp)
                    .width(24.dp)
                    .height(2.dp)
                    .background(if (selected == true) Color.White else Color.Transparent),
            )
        }
    }
}

@Composable
private fun CaptureRow(
    uiState: LiveUiState,
    onCapturePhoto: () -> Unit,
    onToggleRecording: () -> Unit,
) {
    val countdownActive = uiState.countdown != null
    val shutterEnabled = !uiState.isSavingPhoto && !uiState.isRecording && !countdownActive
    val shutterAlpha = if (shutterEnabled || uiState.isSavingPhoto) 1f else .34f
    Box(modifier = Modifier.fillMaxWidth().height(82.dp), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(78.dp)
                .border(2.dp, Color.White.copy(alpha = shutterAlpha), CircleShape)
                .clip(CircleShape)
                .clickable(enabled = shutterEnabled, role = Role.Button, onClick = onCapturePhoto)
                .testTag(LiveTestTags.SHUTTER),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(60.dp).background(Color.White.copy(alpha = shutterAlpha), CircleShape).testTag(LiveTestTags.SHUTTER_DISC))
            if (uiState.isSavingPhoto) {
                CircularProgressIndicator(
                    modifier = Modifier.size(30.dp).testTag(LiveTestTags.SHUTTER_PROGRESS),
                    color = HaCamBackground,
                    strokeWidth = 2.5.dp,
                )
            }
        }
        Button(
            onClick = onToggleRecording,
            enabled = !uiState.isSavingPhoto && !countdownActive,
            shape = RoundedCornerShape(12.dp),
            border = if (uiState.isRecording) null else BorderStroke(1.dp, Color.White.copy(alpha = .24f)),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (uiState.isRecording) HaCamError else Color(0xD10C1018),
                contentColor = Color.White,
                disabledContainerColor = Color(0x550C1018),
                disabledContentColor = Color.White.copy(alpha = .34f),
            ),
            contentPadding = PaddingValues(horizontal = 14.dp),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 4.dp)
                .height(46.dp)
                .testTag(LiveTestTags.RECORD),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    Modifier
                        .size(if (uiState.isRecording) 8.dp else 9.dp)
                        .background(if (uiState.isRecording) Color.White else HaCamError, if (uiState.isRecording) RoundedCornerShape(2.dp) else CircleShape),
                )
                Text(
                    text = if (uiState.isRecording) "Stop ${formatElapsed(uiState.recordingSeconds)}" else "Record",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

private fun formatElapsed(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    return "${safe / 60}:${(safe % 60).toString().padStart(2, '0')}"
}

internal data class ScrimStop(val position: Float, val color: Color)

/** Transparent at the top of the dock shade, near-opaque at the bottom edge. */
internal fun bottomScrimStops(): List<ScrimStop> = listOf(
    ScrimStop(0f, Color.Transparent),
    ScrimStop(0.36f, Color(0x3302050A)),
    ScrimStop(0.72f, Color(0xB802050A)),
    ScrimStop(1f, Color(0xEB02050A)),
)
