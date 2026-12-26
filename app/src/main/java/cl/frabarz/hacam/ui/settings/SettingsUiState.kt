package cl.frabarz.hacam.ui.settings

import cl.frabarz.hacam.camera.CameraSettings

const val LOCATION_PERMISSION_ERROR = "Location permission required"

data class SettingsUiState(
    val isLoading: Boolean = true,
    val settings: CameraSettings = CameraSettings(),
    val photosPerShutter: Int = 1,
    val saveLocation: Boolean = false,
    val error: String? = null,
    val message: String? = null,
)
