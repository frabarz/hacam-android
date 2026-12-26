package cl.frabarz.hacam.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import cl.frabarz.hacam.camera.CameraSession
import cl.frabarz.hacam.prefs.CapturePreferences
import cl.frabarz.hacam.prefs.InMemoryCapturePreferences

class SettingsViewModelFactory(
    private val session: CameraSession,
    private val preferences: CapturePreferences = InMemoryCapturePreferences(),
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(SettingsViewModel::class.java)) { "Unknown ViewModel: ${modelClass.name}" }
        return SettingsViewModel(session, preferences) as T
    }
}
