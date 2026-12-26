package cl.frabarz.hacam.ui.live

import cl.frabarz.hacam.camera.CameraInfo
import cl.frabarz.hacam.camera.LiveResolution
import cl.frabarz.hacam.camera.ThermalStatus

enum class LiveConnectionState { DISCONNECTED, CONNECTING, CONNECTED, ERROR }

data class LiveUiState(
    val connection: LiveConnectionState = LiveConnectionState.DISCONNECTED,
    val cameraPresent: Boolean = false,
    val cameraInfo: CameraInfo? = null,
    val liveResolution: LiveResolution = LiveResolution.R1920,
    val isLive: Boolean = false,
    val fps: Int = 0,
    val thermal: ThermalStatus = ThermalStatus.OK,
    val message: String? = null,
    val error: String? = null,
)
