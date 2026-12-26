package cl.frabarz.hacam.ui.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import cl.frabarz.hacam.camera.CameraSession

class LiveViewModelFactory(
    private val session: CameraSession,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(LiveViewModel::class.java)) { "Unknown ViewModel: ${modelClass.name}" }
        return LiveViewModel(session) as T
    }
}
