package cl.frabarz.hacam.ui.live

import android.view.Surface
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cl.frabarz.hacam.camera.CameraSession
import cl.frabarz.hacam.camera.CameraSessionState
import cl.frabarz.hacam.camera.CameraSetting
import cl.frabarz.hacam.camera.LiveResolution
import cl.frabarz.hacam.camera.PhotoOrientation
import cl.frabarz.hacam.camera.ThermalStatus
import cl.frabarz.hacam.camera.VideoResolution
import cl.frabarz.hacam.gl.Projection
import cl.frabarz.hacam.location.LocationSource
import cl.frabarz.hacam.location.NoLocationSource
import cl.frabarz.hacam.media.MediaSink
import cl.frabarz.hacam.media.NoOpMediaSink
import cl.frabarz.hacam.media.PhotoLocation
import cl.frabarz.hacam.media.SavedMedia
import cl.frabarz.hacam.prefs.CapturePreferences
import cl.frabarz.hacam.prefs.InMemoryCapturePreferences
import cl.frabarz.hacam.usb.CameraConnection
import cl.frabarz.hacam.video.FrameSink
import cl.frabarz.hacam.video.NoOpVideoRecorderFactory
import cl.frabarz.hacam.video.VideoRecorder
import cl.frabarz.hacam.video.VideoRecorderFactory
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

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
    private val countdownTick: suspend () -> Unit = { delay(1000) },
    private val capturePreferences: CapturePreferences = InMemoryCapturePreferences(),
    private val noticeDelay: suspend () -> Unit = { delay(4000) },
    private val locationSource: LocationSource = NoLocationSource,
    private val locationWaitMs: Long = 5_000L,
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
    private var countdownJob: Job? = null
    private var captureJob: Job? = null
    private var noticeJob: Job? = null
    private var locationFix: Deferred<PhotoLocation?>? = null
    private var captureSaveLocation = false
    @Volatile private var recordingResolution: VideoResolution? = null

    init {
        viewModelScope.launch {
            session.state.collect { sessionState ->
                when (sessionState) {
                    CameraSessionState.Disconnected -> {
                        val current = _state.value
                        if (current.connection == LiveConnectionState.CONNECTED || current.connection == LiveConnectionState.CONNECTING) {
                            cancelPhotoCapture()
                            resetCaptureTimer()
                            clearNotice()
                            _state.update {
                                it.copy(connection = LiveConnectionState.DISCONNECTED, cameraInfo = null, isLive = false)
                            }
                        }
                    }
                    is CameraSessionState.Connected -> {
                        clearNotice()
                        _state.update {
                            it.copy(connection = LiveConnectionState.CONNECTED, cameraInfo = sessionState.info, error = null)
                        }
                    }
                    is CameraSessionState.Failed -> {
                        val current = _state.value
                        if (current.connection == LiveConnectionState.CONNECTED || current.connection == LiveConnectionState.CONNECTING) {
                            cancelPhotoCapture()
                            resetCaptureTimer()
                        }
                        clearNotice()
                        _state.update {
                            it.copy(connection = LiveConnectionState.ERROR, error = sessionState.message, isLive = false)
                        }
                    }
                }
            }
        }
    }

    fun onCameraChanged(present: Boolean) {
        _state.update { it.copy(cameraPresent = present) }
    }

    fun onPermissionDenied() {
        resetCaptureTimer()
        cancelNoticeDismiss()
        _state.update {
            it.copy(
                connection = LiveConnectionState.DISCONNECTED,
                message = "USB permission denied",
                lastSaved = null,
            )
        }
    }

    fun connect(newConnection: CameraConnection?) {
        if (newConnection == null) {
            resetCaptureTimer()
            cancelNoticeDismiss()
            _state.update {
                it.copy(
                    connection = LiveConnectionState.DISCONNECTED,
                    message = "Camera not available",
                    lastSaved = null,
                )
            }
            return
        }
        connectJob?.cancel()
        resetCaptureTimer()
        val previous = connection
        connection = newConnection
        _state.update { it.copy(connection = LiveConnectionState.CONNECTING, error = null) }
        connectJob = viewModelScope.launch {
            try {
                cancelPreviewAndJoin()
                session.connect(newConnection.fd)
                previous?.let { runCatching { it.close() } }
            } catch (e: CancellationException) {
                previous?.let { runCatching { it.close() } }
                throw e
            } catch (e: Exception) {
                previous?.let { runCatching { it.close() } }
                if (connection === newConnection) {
                    connection = null
                    runCatching { newConnection.close() }
                    _state.update {
                        it.copy(
                            connection = LiveConnectionState.ERROR,
                            error = e.message ?: "Could not connect to camera",
                            isLive = false,
                        )
                    }
                } else {
                    runCatching { newConnection.close() }
                }
            }
        }
    }

    fun cycleTimer() {
        val current = _state.value
        if (current.connection != LiveConnectionState.CONNECTED ||
            current.isSavingPhoto || current.isRecording || current.countdown != null
        ) return
        val options = listOf(0, 3, 10, 20)
        val next = options[(options.indexOf(current.timerSeconds) + 1) % options.size]
        _state.update { it.copy(timerSeconds = next) }
    }

    fun cancelCountdown() {
        cancelCountdownInternal()
    }

    fun capturePhoto(orientation: PhotoOrientation = PhotoOrientation.Deg0) {
        val current = _state.value
        if (current.connection != LiveConnectionState.CONNECTED ||
            current.isSavingPhoto || current.isRecording || current.countdown != null
        ) return
        startLocationFixIfEnabled()
        if (current.timerSeconds > 0) {
            startCountdown(CaptureTarget.PHOTO) { capturePhotoInternal(orientation) }
            return
        }
        capturePhotoInternal(orientation)
    }

    private fun startLocationFixIfEnabled() {
        cancelLocationFix()
        captureSaveLocation = capturePreferences.saveLocation.value
        if (!captureSaveLocation) return
        val fix = viewModelScope.async(start = CoroutineStart.LAZY) {
            locationSource.currentLocation()
        }
        locationFix = fix
        fix.start()
    }

    private fun cancelLocationFix() {
        locationFix?.cancel()
        locationFix = null
    }

    private suspend fun awaitLocationFix(fix: Deferred<PhotoLocation?>?): PhotoLocation? {
        if (fix == null) return null
        val location = try {
            when {
                fix.isCompleted -> fix.await()
                locationWaitMs <= 0L -> null
                else -> withTimeoutOrNull(locationWaitMs) { fix.await() }
            }
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            null
        } catch (e: Exception) {
            null
        }
        if (location == null) fix.cancel()
        return location
    }

    private fun capturePhotoInternal(orientation: PhotoOrientation) {
        val current = _state.value
        if (current.connection != LiveConnectionState.CONNECTED ||
            current.isSavingPhoto || current.isRecording
        ) {
            cancelLocationFix()
            captureSaveLocation = false
            return
        }
        val saveLocation = captureSaveLocation
        val pendingFix = if (saveLocation) locationFix else null
        val total = if (capturePreferences.photosPerShutter.value == 3) 3 else 1
        cancelNoticeDismiss()
        _state.update {
            it.copy(
                isSavingPhoto = true,
                photoSequenceIndex = 0,
                photoSequenceTotal = total,
                message = null,
                lastSaved = null,
            )
        }
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                var lastName: String? = null
                var lastSaved: SavedMedia? = null
                var photoLocation: PhotoLocation? = null
                var locationResolved = !saveLocation
                for (index in 1..total) {
                    ensureActive()
                    _state.update { it.copy(photoSequenceIndex = index) }
                    val jpeg = session.takePhoto(orientation, liveStarted)
                    if (!locationResolved) {
                        photoLocation = awaitLocationFix(pendingFix)
                        locationResolved = true
                    }
                    val saved = mediaSink.savePhoto(jpeg, photoLocation)
                    lastName = saved.name
                    lastSaved = saved
                }
                val baseMessage = if (total == 1) "Saved $lastName" else "Saved $total photos"
                val message = if (saveLocation && photoLocation == null) {
                    "$baseMessage — no location"
                } else {
                    baseMessage
                }
                _state.update { it.copy(lastSavedPhoto = lastName) }
                showNotice(message, lastSaved)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showNotice(e.message ?: "Could not save photo")
            } finally {
                if (captureJob === coroutineContext[Job]) {
                    captureJob = null
                    cancelLocationFix()
                    captureSaveLocation = false
                    _state.update {
                        it.copy(
                            isSavingPhoto = false,
                            photoSequenceIndex = 0,
                            photoSequenceTotal = 0,
                        )
                    }
                }
            }
        }
        captureJob = job
        job.start()
    }

    private fun cancelPhotoCapture() {
        val job = captureJob
        captureJob = null
        job?.cancel()
        cancelLocationFix()
        captureSaveLocation = false
        _state.update {
            if (it.isSavingPhoto || it.photoSequenceIndex != 0 || it.photoSequenceTotal != 0) {
                it.copy(isSavingPhoto = false, photoSequenceIndex = 0, photoSequenceTotal = 0)
            } else {
                it
            }
        }
    }

    fun toggleRecording(hasAudioPermission: Boolean) {
        val current = _state.value
        if (current.connection != LiveConnectionState.CONNECTED || current.countdown != null) return
        if (current.isRecording) {
            viewModelScope.launch { stopRecordingInternal(save = true) }
            return
        }
        if (!hasAudioPermission) {
            showNotice("Microphone permission required")
            return
        }
        if (current.timerSeconds > 0) {
            startCountdown(CaptureTarget.VIDEO) {
                viewModelScope.launch { startRecordingInternal() }
            }
            return
        }
        viewModelScope.launch { startRecordingInternal() }
    }

    private fun startCountdown(target: CaptureTarget, onComplete: () -> Unit) {
        val total = _state.value.timerSeconds
        if (total <= 0) return
        countdownJob?.cancel()
        _state.update { it.copy(countdown = CaptureCountdown(target, total, total)) }
        countdownJob = viewModelScope.launch {
            for (remaining in total - 1 downTo 1) {
                countdownTick()
                ensureActive()
                _state.update { it.copy(countdown = CaptureCountdown(target, remaining, total)) }
            }
            countdownTick()
            ensureActive()
            val current = _state.value
            if (current.connection != LiveConnectionState.CONNECTED ||
                current.countdown?.target != target
            ) return@launch
            countdownJob = null
            _state.update { it.copy(countdown = null) }
            onComplete()
        }
    }

    private fun cancelCountdownInternal() {
        countdownJob?.cancel()
        countdownJob = null
        cancelLocationFix()
        captureSaveLocation = false
        _state.update { it.copy(countdown = null) }
    }

    private fun resetCaptureTimer() {
        cancelCountdownInternal()
        _state.update { it.copy(timerSeconds = 0) }
    }

    private fun canStartRecording(): Boolean {
        val current = _state.value
        return current.connection == LiveConnectionState.CONNECTED &&
            !current.isRecording &&
            !current.isSavingPhoto &&
            current.countdown == null
    }

    private suspend fun startRecordingInternal() {
        if (!canStartRecording()) return
        var rec: VideoRecorder? = null
        var file: File? = null
        var resolution: VideoResolution? = null
        try {
            resolution = VideoResolution.fromCode(session.readSetting(CameraSetting.VIDEO_RESOLUTION))
            if (!canStartRecording()) return
            cancelPreviewAndJoin()
            recordingTimer?.cancel()
            recordingTimer = null
            if (!canStartRecording()) return
            if (liveStarted) {
                runCatching { session.stopLive() }
                liveStarted = false
            }
            if (!canStartRecording()) return
            session.startRecording()
            file = createRecordingFile()
            rec = recorderFactory.create(file)
            rec.start(resolution.width, resolution.height)
            recorder = rec
            recordingFile = file
            recordingResolution = resolution
            frameSink.configure(previewSurface, resolution.width, resolution.height)
            cancelNoticeDismiss()
            _state.update {
                it.copy(
                    isRecording = true,
                    recordingSeconds = 0,
                    message = null,
                    lastSaved = null,
                )
            }
            launchPreviewLoop()
            startRecordingTimer()
        } catch (e: Exception) {
            runCatching { session.stopRecording() }
            runCatching { rec?.close() }
            if (recorder === rec) recorder = null
            file?.delete()
            if (recordingFile === file) recordingFile = null
            recordingResolution = null
            _state.update { it.copy(isRecording = false, recordingSeconds = 0) }
            if (e is CancellationException) throw e
            showNotice(e.message ?: "Could not start recording")
            if (_state.value.connection == LiveConnectionState.CONNECTED) startLive()
        }
    }

    private suspend fun stopRecordingInternal(save: Boolean) {
        cancelPreviewAndJoin()
        recordingTimer?.cancel()
        recordingTimer = null
        val rec = recorder
        recorder = null
        val file = recordingFile
        recordingFile = null
        recordingResolution = null
        runCatching { session.stopRecording() }
        var finalized = rec == null
        var failure: String? = null
        if (rec != null) {
            try {
                rec.stop()
                finalized = true
            } catch (e: Exception) {
                failure = e.message ?: "Recording failed"
            } finally {
                runCatching { rec.close() }
            }
        }
        _state.update { it.copy(isRecording = false, recordingSeconds = 0) }
        if (save && file != null && finalized) {
            try {
                val saved = mediaSink.saveVideo(file)
                showNotice("Saved ${saved.name}", saved)
            } catch (e: Exception) {
                showNotice(e.message ?: "Could not save video")
            }
        } else if (save && failure != null) {
            showNotice(failure)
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
        recordingResolution = null
        _state.update { it.copy(isRecording = false, recordingSeconds = 0) }
    }

    fun onSurfaceReady(surface: Surface?) {
        previewSurface = surface
        if (surface == null) {
            frameSink.close()
        } else if (liveStarted) {
            val recordingRes = recordingResolution
            val width = recordingRes?.width ?: _state.value.liveResolution.width
            val height = recordingRes?.height ?: _state.value.liveResolution.height
            frameSink.configure(surface, width, height)
        }
    }

    fun startLive(resolution: LiveResolution = _state.value.liveResolution) {
        if (_state.value.connection != LiveConnectionState.CONNECTED) return
        viewModelScope.launch {
            cancelPreviewAndJoin()
            try {
                session.startLive(resolution)
                liveStarted = true
                recordingResolution = null
                framesInWindow = 0
                windowStart = clock()
                frameSink.configure(previewSurface, resolution.width, resolution.height)
                _state.update {
                    it.copy(liveResolution = resolution, isLive = true, fps = 0)
                }
                launchPreviewLoop()
            } catch (e: CancellationException) {
                throw e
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
        cancelPhotoCapture()
        resetCaptureTimer()
        clearNotice()
        viewModelScope.launch {
            cancelPreviewAndJoin()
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
                    lastSaved = null,
                )
            }
        }
    }

    fun disconnect() {
        connectJob?.cancel()
        cancelPhotoCapture()
        resetCaptureTimer()
        clearNotice()
        viewModelScope.launch {
            cancelPreviewAndJoin()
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
                    message = null,
                    lastSaved = null,
                )
            }
        }
    }

    fun dismissMessage() {
        clearNotice()
    }

    fun openFailed() {
        showNotice("No app can open this file")
    }

    private fun cancelNoticeDismiss() {
        noticeJob?.cancel()
        noticeJob = null
    }

    private fun clearNotice() {
        cancelNoticeDismiss()
        _state.update { it.copy(message = null, lastSaved = null) }
    }

    private fun showNotice(message: String, saved: SavedMedia? = null) {
        cancelNoticeDismiss()
        _state.update { it.copy(message = message, lastSaved = saved) }
        if (saved == null) return
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            noticeDelay()
            ensureActive()
            if (_state.value.message == message) {
                _state.update { it.copy(message = null, lastSaved = null) }
            }
        }
        noticeJob = job
        job.start()
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    /** Synchronous teardown safe even when the ViewModel scope is being cancelled. */
    fun shutdown() {
        connectJob?.cancel()
        previewJob?.cancel()
        previewJob = null
        recordingTimer?.cancel()
        recordingTimer = null
        cancelPhotoCapture()
        resetCaptureTimer()
        clearNotice()
        val wasRecording = recorder != null
        discardRecording()
        runBlocking {
            withContext(NonCancellable) {
                if (wasRecording) runCatching { session.stopRecording() }
                runCatching { session.disconnect() }
            }
        }
        runCatching { frameSink.close() }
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

    private suspend fun stopLiveInternal() {
        cancelPreviewAndJoin()
        if (liveStarted) runCatching { session.stopLive() }
        liveStarted = false
        recordingResolution = null
        frameSink.close()
        _state.update { it.copy(isLive = false, fps = 0) }
    }

    private fun launchPreviewLoop() {
        previewJob?.cancel()
        previewJob = viewModelScope.launch(frameDispatcher) {
            while (isActive) {
                val frame = try {
                    session.nextFrame()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    reportLiveFailure(e)
                    break
                }
                if (frame == null) {
                    idlePoll()
                    continue
                }
                try {
                    frameSink.feed(frame.data)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    reportLiveFailure(e)
                    break
                }
                val activeRecorder = recorder
                if (activeRecorder != null) {
                    try {
                        activeRecorder.writeVideo(frame.data)
                    } catch (e: CancellationException) {
                        throw e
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
        recordingResolution = null
        runCatching { frameSink.close() }
        _state.update { it.copy(isLive = false, fps = 0) }
        showNotice(e.message ?: "Live view failed")
    }

    private suspend fun cancelPreviewAndJoin() {
        val job = previewJob
        previewJob = null
        job?.cancelAndJoin()
    }

    private fun closeConnection() {
        val current = connection
        connection = null
        current?.let { runCatching { it.close() } }
    }

    override fun onCleared() {
        shutdown()
        super.onCleared()
    }

    private companion object {
        const val IDLE_POLL_MS = 8L
    }
}
