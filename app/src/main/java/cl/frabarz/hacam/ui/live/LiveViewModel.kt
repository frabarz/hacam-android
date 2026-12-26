package cl.frabarz.hacam.ui.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cl.frabarz.hacam.camera.CameraInfo
import cl.frabarz.hacam.camera.CameraSession
import cl.frabarz.hacam.camera.CameraSessionState
import cl.frabarz.hacam.usb.CameraConnection
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class LiveViewModel(
    private val session: CameraSession,
) : ViewModel() {
    private val _state = MutableStateFlow(LiveUiState())
    val state: StateFlow<LiveUiState> = _state.asStateFlow()

    private var connection: CameraConnection? = null
    private var connectJob: Job? = null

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
                        it.copy(
                            connection = LiveConnectionState.CONNECTED,
                            cameraInfo = sessionState.info,
                            error = null,
                        )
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

    fun disconnect() {
        connectJob?.cancel()
        viewModelScope.launch {
            runCatching { session.disconnect() }
            closeConnection()
            _state.update {
                it.copy(
                    connection = LiveConnectionState.DISCONNECTED,
                    cameraInfo = null,
                    isLive = false,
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

    private fun closeConnection() {
        val current = connection
        connection = null
        current?.let { runCatching { it.close() } }
    }

    override fun onCleared() {
        closeConnection()
        super.onCleared()
    }
}
