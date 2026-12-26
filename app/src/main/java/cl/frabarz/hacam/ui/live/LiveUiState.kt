package cl.frabarz.hacam.ui.live

import cl.frabarz.hacam.camera.CameraInfo
import cl.frabarz.hacam.camera.LiveResolution
import cl.frabarz.hacam.camera.ThermalStatus
import cl.frabarz.hacam.gl.Projection
import cl.frabarz.hacam.media.SavedMedia

enum class LiveConnectionState { DISCONNECTED, CONNECTING, CONNECTED, ERROR }

enum class CaptureTarget { PHOTO, VIDEO }

data class CaptureCountdown(
    val target: CaptureTarget,
    val secondsRemaining: Int,
    val totalSeconds: Int,
)

data class LiveUiState(
    val connection: LiveConnectionState = LiveConnectionState.DISCONNECTED,
    val cameraPresent: Boolean = false,
    val cameraInfo: CameraInfo? = null,
    val liveResolution: LiveResolution = LiveResolution.R1920,
    val projection: Projection = Projection.SPHERE,
    val levelEnabled: Boolean = true,
    val isLive: Boolean = false,
    val isRecording: Boolean = false,
    val recordingSeconds: Int = 0,
    val isSavingPhoto: Boolean = false,
    val photoSequenceIndex: Int = 0,
    val photoSequenceTotal: Int = 0,
    val lastSavedPhoto: String? = null,
    val fps: Int = 0,
    val thermal: ThermalStatus = ThermalStatus.OK,
    val thermalWarning: Boolean = false,
    val message: String? = null,
    val error: String? = null,
    val timerSeconds: Int = 0,
    val countdown: CaptureCountdown? = null,
    val lastSaved: SavedMedia? = null,
)
