package cl.frabarz.hacam.ui.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import cl.frabarz.hacam.camera.CameraSession
import cl.frabarz.hacam.location.LocationSource
import cl.frabarz.hacam.location.NoLocationSource
import cl.frabarz.hacam.media.MediaSink
import cl.frabarz.hacam.media.NoOpMediaSink
import cl.frabarz.hacam.prefs.CapturePreferences
import cl.frabarz.hacam.prefs.InMemoryCapturePreferences
import cl.frabarz.hacam.video.NoOpVideoRecorderFactory
import cl.frabarz.hacam.video.VideoRecorderFactory
import java.io.File
import cl.frabarz.hacam.video.FrameSink
import cl.frabarz.hacam.video.VideoDecoder
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

class LiveViewModelFactory(
    private val session: CameraSession,
    private val frameSink: FrameSink = VideoDecoder(),
    private val frameDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val mediaSink: MediaSink = NoOpMediaSink,
    private val recorderFactory: VideoRecorderFactory = NoOpVideoRecorderFactory,
    private val createRecordingFile: () -> File = { File("recording.mp4") },
    private val capturePreferences: CapturePreferences = InMemoryCapturePreferences(),
    private val locationSource: LocationSource = NoLocationSource,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(LiveViewModel::class.java)) { "Unknown ViewModel: ${modelClass.name}" }
        return LiveViewModel(
            session,
            frameSink,
            frameDispatcher,
            mediaSink,
            recorderFactory,
            createRecordingFile,
            capturePreferences = capturePreferences,
            locationSource = locationSource,
        ) as T
    }
}
