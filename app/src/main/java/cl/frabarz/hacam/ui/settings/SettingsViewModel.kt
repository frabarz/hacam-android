package cl.frabarz.hacam.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cl.frabarz.hacam.camera.CameraSession
import cl.frabarz.hacam.camera.CameraSetting
import cl.frabarz.hacam.camera.CameraSettings
import cl.frabarz.hacam.camera.with
import cl.frabarz.hacam.prefs.CapturePreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val session: CameraSession,
    private val preferences: CapturePreferences,
) : ViewModel() {
    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            preferences.photosPerShutter.collect { value ->
                _state.update { it.copy(photosPerShutter = value) }
            }
        }
        viewModelScope.launch {
            preferences.saveLocation.collect { enabled ->
                _state.update { it.copy(saveLocation = enabled) }
            }
        }
    }

    fun setPhotosPerShutter(value: Int) {
        preferences.setPhotosPerShutter(value)
    }

    fun setSaveLocation(enabled: Boolean) {
        preferences.setSaveLocation(enabled)
        _state.update { it.copy(error = null) }
    }

    fun reportLocationPermissionDenied() {
        preferences.setSaveLocation(false)
        _state.update { it.copy(saveLocation = false, error = LOCATION_PERMISSION_ERROR) }
    }

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                var settings = CameraSettings()
                for (setting in CameraSetting.entries) {
                    settings = settings.with(setting, session.readSetting(setting))
                }
                _state.update { it.copy(isLoading = false, settings = settings, error = null) }
            } catch (e: Exception) {
                _state.update { it.copy(isLoading = false, error = e.message ?: "Could not read settings") }
            }
        }
    }

    fun update(setting: CameraSetting, value: Int) {
        viewModelScope.launch {
            try {
                session.writeSetting(setting, value)
                _state.update { it.copy(settings = it.settings.with(setting, value), error = null) }
            } catch (e: Exception) {
                _state.update { it.copy(error = e.message ?: "Could not write ${setting.name}") }
            }
        }
    }

    fun syncTime() {
        viewModelScope.launch {
            try {
                session.syncDateTime()
                _state.update { it.copy(message = "Camera clock synced", error = null) }
            } catch (e: Exception) {
                _state.update { it.copy(error = e.message ?: "Could not sync camera clock") }
            }
        }
    }

    fun clearMessage() {
        _state.update { it.copy(message = null) }
    }
}
