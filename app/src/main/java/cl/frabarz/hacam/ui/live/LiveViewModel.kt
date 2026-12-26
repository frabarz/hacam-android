package cl.frabarz.hacam.ui.live

import android.view.Surface
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cl.frabarz.hacam.camera.CameraSession
import cl.frabarz.hacam.camera.CameraSessionState
import cl.frabarz.hacam.camera.LiveResolution
import cl.frabarz.hacam.camera.PhotoOrientation
import cl.frabarz.hacam.media.MediaSink
import cl.frabarz.hacam.media.NoOpMediaSink
import cl.frabarz.hacam.camera.ThermalStatus
import cl.frabarz.hacam.gl.Projection
import cl.frabarz.hacam.usb.CameraConnection
import cl.frabarz.hacam.video.FrameSink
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
    private val clock: () -> Long = System::currentTimeMillis,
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
                    it.copy(liveResolution = resolution, isLive = true, fps = 0, message = null)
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
        if (resolution == _state.value.liveResolution) return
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

    fun disconnect() {
        connectJob?.cancel()
        viewModelScope.launch {
            cancelPreview()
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
                    delay(IDLE_POLL_MS)
                    continue
                }
                frameSink.feed(frame.data)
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
        _state.update { it.copy(thermal = thermal, fps = fps) }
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
        closeConnection()
        super.onCleared()
    }

    private companion object {
        const val IDLE_POLL_MS = 8L
    }
}
