package cl.frabarz.hacam.ui.live

import android.view.Surface
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cl.frabarz.hacam.camera.CameraSession
import cl.frabarz.hacam.camera.CameraSessionState
import cl.frabarz.hacam.camera.CameraSetting
import cl.frabarz.hacam.camera.VideoResolution
import cl.frabarz.hacam.camera.LiveResolution
import cl.frabarz.hacam.camera.PhotoOrientation
import cl.frabarz.hacam.media.MediaSink
import cl.frabarz.hacam.media.NoOpMediaSink
import cl.frabarz.hacam.camera.ThermalStatus
import cl.frabarz.hacam.gl.Projection
import cl.frabarz.hacam.usb.CameraConnection
import cl.frabarz.hacam.video.FrameSink
import cl.frabarz.hacam.video.NoOpVideoRecorderFactory
import cl.frabarz.hacam.video.VideoRecorder
import cl.frabarz.hacam.video.VideoRecorderFactory
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class LiveViewModel(
    private val session: CameraSession,
    private val frameSink: FrameSink,
    private val frameDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val mediaSink: MediaSink = NoOpMediaSink,
    private val recorderFactory: VideoRecorderFactory = NoOpVideoRecorderFactory,
    private val createRecordingFile: () -> File = { File("recording.mp4") },
    private val clock: () -> Long = System::currentTimeMillis,
    private val idlePoll: suspend () -> Unit = { delay(IDLE_POLL_MS) },
    private val recordingTick: suspend () -> Unit = { delay(1000) },
) : ViewModel() {
    private val _state = MutableStateFlow(LiveUiState())
    val state: StateFlow<LiveUiState> = _state.asStateFlow()

    private var connection: CameraConnection? = null
    private var connectJob: Job? = null
    private var previewJob: Job? = null
    private var previewSurface: Surface? = null
    private var liveStarted = false
    private var framesInWindow = 0
    private var windowStart = clock()
    @Volatile private var recorder: VideoRecorder? = null
    private var recordingFile: File? = null
    private var recordingTimer: Job? = null

    init {
        viewModelScope.launch {
            session.state.collect { sessionState ->
                when (sessionState) {
                    CameraSessionState.Disconnected -> _state.update {
                        if (it.connection == LiveConnectionState.CONNECTED || it.connection == LiveConnectionState.CONNECTING) {
                            it.copy(connection = LiveConnectionState.DISCONNECTED, cameraInfo = null, isLive = false)
                        } else it
                    }
                    is CameraSessionState.Connected -> _state.update {
                        it.copy(connection = LiveConnectionState.CONNECTED, cameraInfo = sessionState.info, error = null)
                    }
                    is CameraSessionState.Failed -> _state.update {
                        it.copy(connection = LiveConnectionState.ERROR, error = sessionState.message, isLive = false)
                    }
                }
            }
        }
    }

    fun onCameraChanged(present: Boolean) {
        _state.update { it.copy(cameraPresent = present) }
    }

    fun onPermissionDenied() {
        _state.update {
            it.copy(connection = LiveConnectionState.DISCONNECTED, message = "USB permission denied")
        }
    }

    fun connect(newConnection: CameraConnection?) {
        if (newConnection == null) {
            _state.update {
                it.copy(connection = LiveConnectionState.DISCONNECTED, message = "Camera not available")
            }
            return
        }
        connectJob?.cancel()
        cancelPreview()
        closeConnection()
        connection = newConnection
        _state.update { it.copy(connection = LiveConnectionState.CONNECTING, error = null) }
        connectJob = viewModelScope.launch {
            try {
                session.connect(newConnection.fd)
            } catch (e: Exception) {
                closeConnection()
                _state.update {
                    it.copy(
                        connection = LiveConnectionState.ERROR,
                        error = e.message ?: "Could not connect to camera",
                        isLive = false,
                    )
                }
            }
        }
    }

    fun capturePhoto(orientation: PhotoOrientation = PhotoOrientation.Deg0) {
        val current = _state.value
        if (current.connection != LiveConnectionState.CONNECTED ||
            current.isSavingPhoto || current.isRecording
        ) return
        _state.update { it.copy(isSavingPhoto = true, message = null) }
        viewModelScope.launch {
            try {
                val jpeg = session.takePhoto(orientation, liveStarted)
                val name = mediaSink.savePhoto(jpeg)
                _state.update {
                    it.copy(isSavingPhoto = false, lastSavedPhoto = name, message = "Saved $name")
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(isSavingPhoto = false, message = e.message ?: "Could not save photo")
                }
            }
        }
    }

    fun toggleRecording(hasAudioPermission: Boolean) {
        val current = _state.value
        if (current.connection != LiveConnectionState.CONNECTED) return
        if (current.isRecording) {
            viewModelScope.launch { stopRecordingInternal(save = true) }
            return
        }
        if (!hasAudioPermission) {
            _state.update { it.copy(message = "Microphone permission required") }
            return
        }
        viewModelScope.launch { startRecordingInternal() }
    }

    private suspend fun startRecordingInternal() {
        if (_state.value.isRecording || _state.value.isSavingPhoto) return
        var rec: VideoRecorder? = null
        var file: File? = null
        try {
            val videoResolution = VideoResolution.fromCode(session.readSetting(CameraSetting.VIDEO_RESOLUTION))
            cancelPreview()
            recordingTimer?.cancel()
            recordingTimer = null
            if (liveStarted) {
                runCatching { session.stopLive() }
                liveStarted = false
            }
            session.startRecording()
            file = createRecordingFile()
            rec = recorderFactory.create(file)
            rec.start(videoResolution.width, videoResolution.height)
            recorder = rec
            recordingFile = file
            frameSink.configure(previewSurface, videoResolution.width, videoResolution.height)
            _state.update { it.copy(isRecording = true, recordingSeconds = 0, message = null) }
            launchPreviewLoop()
            startRecordingTimer()
        } catch (e: Exception) {
            runCatching { session.stopRecording() }
            runCatching { rec?.close() }
            recorder = null
            file?.delete()
            recordingFile = null
            _state.update { it.copy(isRecording = false, message = e.message ?: "Could not start recording") }
            if (_state.value.connection == LiveConnectionState.CONNECTED) startLive()
        }
    }

    private suspend fun stopRecordingInternal(save: Boolean) {
        cancelPreview()
        recordingTimer?.cancel()
        recordingTimer = null
        val rec = recorder
        recorder = null
        val file = recordingFile
        recordingFile = null
        runCatching { session.stopRecording() }
        rec?.let {
            runCatching { it.stop() }
            runCatching { it.close() }
        }
        _state.update { it.copy(isRecording = false, recordingSeconds = 0) }
        if (save && file != null) {
            try {
                val name = mediaSink.saveVideo(file)
                _state.update { it.copy(message = "Saved $name") }
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "Could not save video") }
            }
        }
        file?.delete()
        if (_state.value.connection == LiveConnectionState.CONNECTED) {
            val liveResolution = _state.value.liveResolution
            frameSink.configure(previewSurface, liveResolution.width, liveResolution.height)
            startLive(liveResolution)
        }
    }

    private fun startRecordingTimer() {
        recordingTimer?.cancel()
        recordingTimer = viewModelScope.launch {
            while (isActive) {
                recordingTick()
                _state.update { it.copy(recordingSeconds = it.recordingSeconds + 1) }
            }
        }
    }

    private fun discardRecording() {
        recordingTimer?.cancel()
        recordingTimer = null
        val rec = recorder
        recorder = null
        rec?.let { runCatching { it.close() } }
        recordingFile?.delete()
        recordingFile = null
        _state.update { it.copy(isRecording = false, recordingSeconds = 0) }
    }

    fun onSurfaceReady(surface: Surface?) {
        previewSurface = surface
        if (surface == null) {
            frameSink.close()
        } else if (liveStarted) {
            val resolution = _state.value.liveResolution
            frameSink.configure(surface, resolution.width, resolution.height)
        }
    }

    fun startLive(resolution: LiveResolution = _state.value.liveResolution) {
        if (_state.value.connection != LiveConnectionState.CONNECTED) return
        viewModelScope.launch {
            previewJob?.cancel()
            previewJob = null
            try {
                session.startLive(resolution)
                liveStarted = true
                framesInWindow = 0
                windowStart = clock()
                frameSink.configure(previewSurface, resolution.width, resolution.height)
                _state.update {
                    it.copy(liveResolution = resolution, isLive = true, fps = 0)
                }
                launchPreviewLoop()
            } catch (e: Exception) {
                reportLiveFailure(e)
            }
        }
    }

    fun stopLive() {
        viewModelScope.launch { stopLiveInternal() }
    }

    fun setLiveResolution(resolution: LiveResolution) {
        if (resolution == _state.value.liveResolution || _state.value.isRecording) return
        viewModelScope.launch {
            val wasLive = liveStarted || _state.value.isLive
            if (wasLive) stopLiveInternal()
            _state.update { it.copy(liveResolution = resolution) }
            if (wasLive && _state.value.connection == LiveConnectionState.CONNECTED) {
                startLive(resolution)
            }
        }
    }

    fun cycleResolution() {
        val all = LiveResolution.entries
        setLiveResolution(all[(all.indexOf(_state.value.liveResolution) + 1) % all.size])
    }

    fun cycleProjection() {
        _state.update { it.copy(projection = it.projection.next()) }
    }

    fun toggleLeveling() {
        _state.update { it.copy(levelEnabled = !it.levelEnabled) }
    }

    fun powerOff() {
        viewModelScope.launch {
            cancelPreview()
            val wasRecording = recorder != null
            discardRecording()
            if (wasRecording) runCatching { session.stopRecording() }
            liveStarted = false
            runCatching { session.powerOff() }
            runCatching { session.disconnect() }
            frameSink.close()
            closeConnection()
            _state.update {
                it.copy(
                    connection = LiveConnectionState.DISCONNECTED,
                    cameraInfo = null,
                    isLive = false,
                    fps = 0,
                    thermalWarning = false,
                    message = "Camera powered off",
                )
            }
        }
    }

    fun disconnect() {
        connectJob?.cancel()
        viewModelScope.launch {
            cancelPreview()
            val wasRecording = recorder != null
            discardRecording()
            if (wasRecording) runCatching { session.stopRecording() }
            liveStarted = false
            runCatching { session.disconnect() }
            frameSink.close()
            closeConnection()
            _state.update {
                it.copy(
                    connection = LiveConnectionState.DISCONNECTED,
                    cameraInfo = null,
                    isLive = false,
                    fps = 0,
                    thermalWarning = false,
                )
            }
        }
    }

    fun dismissMessage() {
        _state.update { it.copy(message = null) }
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    fun shutdown() {
        disconnect()
    }

    private suspend fun stopLiveInternal() {
        previewJob?.cancel()
        previewJob = null
        if (liveStarted) runCatching { session.stopLive() }
        liveStarted = false
        frameSink.close()
        _state.update { it.copy(isLive = false, fps = 0) }
    }

    private fun launchPreviewLoop() {
        previewJob?.cancel()
        previewJob = viewModelScope.launch(frameDispatcher) {
            while (isActive) {
                val frame = try {
                    session.nextFrame()
                } catch (e: Exception) {
                    reportLiveFailure(e)
                    break
                }
                if (frame == null) {
                    idlePoll()
                    continue
                }
                frameSink.feed(frame.data)
                val activeRecorder = recorder
                if (activeRecorder != null) {
                    try {
                        activeRecorder.writeVideo(frame.data)
                    } catch (e: Exception) {
                        reportLiveFailure(e)
                        break
                    }
                }
                recordFrame(frame.thermal)
            }
        }
    }

    private fun recordFrame(thermal: ThermalStatus) {
        framesInWindow += 1
        val now = clock()
        val elapsed = now - windowStart
        var fps = _state.value.fps
        if (elapsed >= 1000) {
            fps = (framesInWindow * 1000L / elapsed).toInt()
            framesInWindow = 0
            windowStart = now
        }
        _state.update {
            it.copy(
                thermal = thermal,
                fps = fps,
                thermalWarning = thermal == ThermalStatus.WARM || thermal == ThermalStatus.HOT,
            )
        }
    }

    private fun reportLiveFailure(e: Exception) {
        previewJob?.cancel()
        previewJob = null
        liveStarted = false
        runCatching { frameSink.close() }
        _state.update {
            it.copy(isLive = false, fps = 0, message = e.message ?: "Live view failed")
        }
    }

    private fun cancelPreview() {
        previewJob?.cancel()
        previewJob = null
    }

    private fun closeConnection() {
        val current = connection
        connection = null
        current?.let { runCatching { it.close() } }
    }

    override fun onCleared() {
        cancelPreview()
        discardRecording()
        closeConnection()
        super.onCleared()
    }

    private companion object {
        const val IDLE_POLL_MS = 8L
    }
}
