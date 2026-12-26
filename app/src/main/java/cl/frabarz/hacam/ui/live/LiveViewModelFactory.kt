package cl.frabarz.hacam.ui.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import cl.frabarz.hacam.camera.CameraSession
import cl.frabarz.hacam.video.FrameSink
import cl.frabarz.hacam.video.VideoDecoder
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

class LiveViewModelFactory(
    private val session: CameraSession,
    private val frameSink: FrameSink = VideoDecoder(),
    private val frameDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(LiveViewModel::class.java)) { "Unknown ViewModel: ${modelClass.name}" }
        return LiveViewModel(session, frameSink, frameDispatcher) as T
    }
}
