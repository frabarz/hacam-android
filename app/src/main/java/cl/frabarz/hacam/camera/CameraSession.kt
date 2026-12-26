package cl.frabarz.hacam.camera

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Serializes all camera engine calls on [dispatcher] and keeps the camera alive while idle. */
class CameraSession(
    private val engine: CameraEngine,
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val _state = MutableStateFlow<CameraSessionState>(CameraSessionState.Disconnected)
    val state: StateFlow<CameraSessionState> = _state.asStateFlow()

    private var handle: Long = 0
    private var keepaliveJob: Job? = null
    private var liveStarted = false
    private var activeResolution: LiveResolution? = null
    private var lastActivity: Long = clock()

    suspend fun connect(fd: Int): CameraInfo = withContext(dispatcher) {
        if (handle != 0L) disconnectInternal()
        var opened = 0L
        try {
            opened = engine.open(fd)
            handle = opened
            val info = CameraInfo(
                model = engine.model(opened),
                firmware = engine.firmware(opened),
                protocolVersion = engine.protocolVersion(opened),
            )
            _state.value = CameraSessionState.Connected(info)
            lastActivity = clock()
            startKeepalive()
            info
        } catch (e: Exception) {
            if (opened != 0L) {
                handle = 0
                runCatching { engine.close(opened) }
            }
            _state.value = if (e is CancellationException) {
                CameraSessionState.Disconnected
            } else {
                CameraSessionState.Failed(e.message ?: "connect failed")
            }
            throw e
        }
    }

    suspend fun disconnect() = withContext(dispatcher) { disconnectInternal() }

    suspend fun startLive(resolution: LiveResolution) = withContext(dispatcher) {
        requireHandle { engine.startLive(it, resolution.code) }
        liveStarted = true
        activeResolution = resolution
        lastActivity = clock()
    }

    suspend fun stopLive() = withContext(dispatcher) {
        requireHandle { engine.stopLive(it) }
        liveStarted = false
        lastActivity = clock()
    }

    suspend fun nextFrame(): LiveFrame? = withContext(dispatcher) {
        if (handle == 0L) return@withContext null
        val frame = engine.nextFrame(handle)
        lastActivity = clock()
        frame?.let {
            LiveFrame(it.data, ThermalStatus.fromCode(it.thermal), it.resolutionCode)
        }
    }

    suspend fun takePhoto(orientation: PhotoOrientation, wasLiveViewInitialized: Boolean): ByteArray =
        withContext(dispatcher) {
            lastActivity = clock()
            requireHandle { engine.takePhoto(it, orientation.code, wasLiveViewInitialized) }
        }

    suspend fun startRecording() = withContext(dispatcher) {
        if (liveStarted) {
            requireHandle { engine.stopLive(it) }
            liveStarted = false
        }
        requireHandle { engine.startRecording(it) }
        lastActivity = clock()
    }

    suspend fun stopRecording() = withContext(dispatcher) {
        requireHandle { engine.stopRecording(it) }
        lastActivity = clock()
    }

    suspend fun powerOff() = withContext(dispatcher) {
        requireHandle { engine.powerOff(it) }
        lastActivity = clock()
    }

    suspend fun readSetting(setting: CameraSetting): Int = withContext(dispatcher) {
        lastActivity = clock()
        requireHandle { engine.readSetting(it, setting.code) }
    }

    suspend fun writeSetting(setting: CameraSetting, value: Int) = withContext(dispatcher) {
        lastActivity = clock()
        requireHandle { engine.writeSetting(it, setting.code, value) }
    }

    suspend fun syncDateTime() = withContext(dispatcher) {
        lastActivity = clock()
        requireHandle { engine.syncDateTime(it) }
    }

    private inline fun <T> requireHandle(block: (Long) -> T): T {
        val current = handle
        if (current == 0L) throw IllegalStateException("Camera is not connected")
        return block(current)
    }

    private fun startKeepalive() {
        keepaliveJob?.cancel()
        keepaliveJob = scope.launch(dispatcher) {
            var failures = 0
            while (isActive && handle != 0L) {
                delay(KEEPALIVE_POLL_MS)
                if (clock() - lastActivity < KEEPALIVE_IDLE_MS) continue
                try {
                    engine.keepAlive(handle)
                    lastActivity = clock()
                    failures = 0
                } catch (e: Exception) {
                    failures += 1
                    if (failures >= KEEPALIVE_MAX_FAILURES) {
                        _state.value = CameraSessionState.Failed(e.message ?: "keepalive failed")
                        break
                    }
                }
            }
        }
    }

    private fun disconnectInternal() {
        keepaliveJob?.cancel()
        keepaliveJob = null
        val current = handle
        handle = 0
        liveStarted = false
        activeResolution = null
        if (current != 0L) {
            runCatching { engine.close(current) }
        }
        _state.value = CameraSessionState.Disconnected
    }

    private companion object {
        const val KEEPALIVE_POLL_MS = 100L
        const val KEEPALIVE_IDLE_MS = 500L
        const val KEEPALIVE_MAX_FAILURES = 3
    }
}
