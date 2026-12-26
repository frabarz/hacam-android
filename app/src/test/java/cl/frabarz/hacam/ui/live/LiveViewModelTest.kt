package cl.frabarz.hacam.ui.live

import cl.frabarz.hacam.camera.CameraSession
import cl.frabarz.hacam.camera.FakeCameraEngine
import cl.frabarz.hacam.camera.LiveResolution
import cl.frabarz.hacam.camera.NativeFrame
import cl.frabarz.hacam.camera.PhotoOrientation
import android.net.Uri
import cl.frabarz.hacam.camera.ThermalStatus
import cl.frabarz.hacam.gl.Projection
import cl.frabarz.hacam.location.LocationSource
import cl.frabarz.hacam.location.NoLocationSource
import cl.frabarz.hacam.media.MediaSink
import cl.frabarz.hacam.media.PhotoLocation
import cl.frabarz.hacam.media.SavedMedia
import cl.frabarz.hacam.prefs.CapturePreferences
import cl.frabarz.hacam.prefs.InMemoryCapturePreferences
import cl.frabarz.hacam.usb.CameraConnection
import cl.frabarz.hacam.video.VideoRecorderFactory
import java.io.File
import cl.frabarz.hacam.util.MainDispatcherRule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@OptIn(ExperimentalCoroutinesApi::class)
class LiveViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private class FakeConnection(override val fd: Int) : CameraConnection {
        var closes = 0
        override fun close() { closes += 1 }
    }

    private fun session(engine: FakeCameraEngine, testScope: TestScope, dispatcher: CoroutineDispatcher): CameraSession =
        CameraSession(engine, testScope.backgroundScope, dispatcher)

    private fun viewModel(
        engine: FakeCameraEngine,
        testScope: TestScope,
        sink: FakeFrameSink = FakeFrameSink(),
        mediaSink: MediaSink = FakeMediaSink(),
        recorderFactory: VideoRecorderFactory = FakeVideoRecorderFactory(),
        countdownTick: suspend () -> Unit = { kotlinx.coroutines.delay(1000) },
        sessionFactory: ((CoroutineDispatcher) -> CameraSession)? = null,
        capturePreferences: CapturePreferences = InMemoryCapturePreferences(),
        noticeDelay: suspend () -> Unit = { kotlinx.coroutines.delay(4000) },
        locationSource: LocationSource = NoLocationSource,
        locationWaitMs: Long = 5_000L,
    ): LiveViewModel {
        val dispatcher = UnconfinedTestDispatcher(testScope.testScheduler)
        val cameraSession = sessionFactory?.invoke(dispatcher) ?: session(engine, testScope, dispatcher)
        return LiveViewModel(
            cameraSession,
            sink,
            dispatcher,
            mediaSink = mediaSink,
            recorderFactory = recorderFactory,
            createRecordingFile = { File.createTempFile("hacam-test", ".mp4").also { it.delete() } },
            idlePoll = { awaitCancellation() },
            recordingTick = { awaitCancellation() },
            countdownTick = countdownTick,
            capturePreferences = capturePreferences,
            noticeDelay = noticeDelay,
            locationSource = locationSource,
            locationWaitMs = locationWaitMs,
        )
    }

    @Test fun `connect opens session and enters connected state`() = runTest {
        val engine = FakeCameraEngine(model = "ABILITY")
        val vm = viewModel(engine, this)
        val connection = FakeConnection(42)
        vm.connect(connection)
        assertEquals(42, engine.openedFds.single())
        assertEquals(LiveConnectionState.CONNECTED, vm.state.value.connection)
        assertEquals("ABILITY", vm.state.value.cameraInfo?.model)
    }

    @Test fun `permission denied shows a message and stays disconnected`() = runTest {
        val vm = viewModel(FakeCameraEngine(), this)
        vm.onPermissionDenied()
        assertEquals(LiveConnectionState.DISCONNECTED, vm.state.value.connection)
        assertNotNull(vm.state.value.message)
    }

    @Test fun `connect failure reports error and closes connection once`() = runTest {
        val vm = viewModel(FakeCameraEngine(failOpen = true), this)
        val connection = FakeConnection(42)
        vm.connect(connection)
        assertEquals(LiveConnectionState.ERROR, vm.state.value.connection)
        assertNotNull(vm.state.value.error)
        assertEquals(1, connection.closes)
    }

    @Test fun `disconnect closes connection and session once`() = runTest {
        val engine = FakeCameraEngine()
        val vm = viewModel(engine, this)
        val connection = FakeConnection(42)
        vm.connect(connection)
        vm.disconnect()
        assertEquals(1, connection.closes)
        assertEquals(listOf(7L), engine.closedHandles)
        assertEquals(LiveConnectionState.DISCONNECTED, vm.state.value.connection)
        assertNull(vm.state.value.cameraInfo)
    }

    @Test fun `startLive configures sink and forwards frames with thermal state`() = runTest {
        val engine = FakeCameraEngine(
            nextFrames = ArrayDeque(listOf(NativeFrame(byteArrayOf(1, 2, 3), 2, 9))),
        )
        val sink = FakeFrameSink()
        val vm = viewModel(engine, this, sink)
        vm.connect(FakeConnection(42))
        vm.startLive()
        assertEquals(listOf(1920 to 960), sink.configurations)
        assertEquals(1, sink.frames.size)
        assertArrayEquals(byteArrayOf(1, 2, 3), sink.frames.single())
        assertEquals(ThermalStatus.HOT, vm.state.value.thermal)
        assertTrue(vm.state.value.isLive)
        vm.stopLive()
    }

    @Test fun `resolution change restarts live with new code and dimensions`() = runTest {
        val engine = FakeCameraEngine()
        val sink = FakeFrameSink()
        val vm = viewModel(engine, this, sink)
        vm.connect(FakeConnection(42))
        vm.startLive(LiveResolution.R1920)
        vm.setLiveResolution(LiveResolution.R1280)
        assertEquals(listOf("startLive:9", "stopLive", "startLive:10"), engine.calls.filter { it.startsWith("startLive") || it == "stopLive" })
        assertEquals(1280 to 640, sink.configurations.last())
        assertEquals(LiveResolution.R1280, vm.state.value.liveResolution)
        vm.stopLive()
    }

    @Test fun `preview failure reports message and clears live`() = runTest {
        val engine = FakeCameraEngine(failNextFrame = true)
        val vm = viewModel(engine, this)
        vm.connect(FakeConnection(42))
        vm.startLive()
        assertEquals(LiveConnectionState.CONNECTED, vm.state.value.connection)
        assertNotNull(vm.state.value.message)
        assertTrue(!vm.state.value.isLive)
    }

    @Test fun `projection cycles through all modes`() = runTest {
        val vm = viewModel(FakeCameraEngine(), this)
        assertEquals(Projection.SPHERE, vm.state.value.projection)
        vm.cycleProjection()
        assertEquals(Projection.LITTLE_PLANET, vm.state.value.projection)
    }

    @Test fun `capturePhoto sends live flag and saves jpeg`() = runTest {
        val engine = FakeCameraEngine(photo = byteArrayOf(0xff.toByte(), 0xd8.toByte()))
        val media = FakeMediaSink()
        val vm = viewModel(engine, this, mediaSink = media)
        vm.connect(FakeConnection(42))
        vm.startLive()
        vm.capturePhoto(PhotoOrientation.Deg90)
        assertEquals(listOf(Triple(3, true, 7L)), engine.photoCalls)
        assertArrayEquals(engine.photo, media.savedPhoto)
        assertEquals("Saved HaCam_photo.jpg", vm.state.value.message)
        assertEquals("HaCam_photo.jpg", vm.state.value.lastSavedPhoto)
        assertTrue(!vm.state.value.isSavingPhoto)
        vm.stopLive()
    }

    @Test fun `three-shot sequence saves three photos sequentially`() = runTest {
        val engine = FakeCameraEngine(photo = byteArrayOf(0xff.toByte(), 0xd8.toByte()))
        val media = FakeMediaSink()
        val prefs = InMemoryCapturePreferences(initialPhotos = 3)
        val recordedIndices = mutableListOf<Int>()
        lateinit var vm: LiveViewModel
        engine.onTakePhoto = { _ -> recordedIndices += vm.state.value.photoSequenceIndex }
        vm = viewModel(engine, this, mediaSink = media, capturePreferences = prefs)
        vm.connect(FakeConnection(42))
        vm.capturePhoto()
        assertEquals(3, engine.photoCalls.size)
        assertEquals(3, media.savedPhotos.size)
        assertEquals("Saved 3 photos", vm.state.value.message)
        assertEquals(0, vm.state.value.photoSequenceIndex)
        assertEquals(0, vm.state.value.photoSequenceTotal)
        assertTrue(!vm.state.value.isSavingPhoto)
        assertEquals(listOf(1, 2, 3), recordedIndices)
    }

    @Test fun `failure on second shot stops sequence and reports error`() = runTest {
        val engine = FakeCameraEngine(photo = byteArrayOf(1, 2, 3))
        engine.failPhotoAtCall = 2
        val media = FakeMediaSink()
        val vm = viewModel(
            engine,
            this,
            mediaSink = media,
            capturePreferences = InMemoryCapturePreferences(initialPhotos = 3),
        )
        vm.connect(FakeConnection(42))
        vm.capturePhoto()
        assertEquals(1, media.savedPhotos.size)
        assertTrue(!vm.state.value.isSavingPhoto)
        assertNotNull(vm.state.value.message)
        assertEquals(2, engine.photoCalls.size)
        assertEquals(0, vm.state.value.photoSequenceIndex)
        assertEquals(0, vm.state.value.photoSequenceTotal)
    }

    @Test fun `disconnect during in-flight save clears busy and sequence state`() = runTest {
        val engine = FakeCameraEngine(photo = byteArrayOf(1))
        val media = FakeMediaSink()
        val gate = CompletableDeferred<Unit>()
        media.beforeSave = { gate.await() }
        val vm = viewModel(
            engine,
            this,
            mediaSink = media,
            capturePreferences = InMemoryCapturePreferences(initialPhotos = 3),
        )
        vm.connect(FakeConnection(42))
        vm.capturePhoto()
        assertTrue(vm.state.value.isSavingPhoto)
        assertEquals(3, vm.state.value.photoSequenceTotal)
        vm.disconnect()
        assertTrue(media.savedPhotos.isEmpty())
        assertTrue(!vm.state.value.isSavingPhoto)
        assertEquals(0, vm.state.value.photoSequenceTotal)
        gate.complete(Unit)
        runCurrent()
        assertTrue(media.savedPhotos.isEmpty())
        assertEquals(0, vm.state.value.photoSequenceTotal)
    }

    @Test fun `capturePhoto without live uses false flag`() = runTest {
        val engine = FakeCameraEngine(photo = byteArrayOf(1))
        val vm = viewModel(engine, this)
        vm.connect(FakeConnection(42))
        vm.capturePhoto()
        assertEquals(listOf(Triple(2, false, 7L)), engine.photoCalls)
    }

    @Test fun `photo failure clears busy state and reports message`() = runTest {
        val engine = FakeCameraEngine(failPhoto = true)
        val vm = viewModel(engine, this)
        vm.connect(FakeConnection(42))
        vm.capturePhoto()
        assertTrue(!vm.state.value.isSavingPhoto)
        assertNotNull(vm.state.value.message)
        assertNull(vm.state.value.lastSavedPhoto)
    }

    @Test fun `startRecording stops live starts recorder and feeds frames`() = runTest {
        val engine = FakeCameraEngine(settingValues = mutableMapOf(4 to 10))
        val sink = FakeFrameSink()
        val fakeRecorder = FakeVideoRecorder()
        val factory = FakeVideoRecorderFactory(fakeRecorder)
        val vm = viewModel(engine, this, sink, recorderFactory = factory)
        vm.connect(FakeConnection(42))
        vm.startLive()
        engine.calls.clear()
        engine.nextFrames = ArrayDeque(listOf(NativeFrame(byteArrayOf(9, 8, 7), 1, 10)))
        vm.toggleRecording(true)
        runCurrent()
        assertTrue(vm.state.value.isRecording)
        assertTrue(engine.calls.indexOf("stopLive") < engine.calls.indexOf("startRecording"))
        assertEquals(1280, fakeRecorder.width)
        assertEquals(640, fakeRecorder.height)
        assertEquals(1, fakeRecorder.frames.size)
        assertArrayEquals(byteArrayOf(9, 8, 7), fakeRecorder.frames.single())
        assertEquals(1280 to 640, sink.configurations.last())
        vm.disconnect()
    }

    @Test fun `stopRecording finalizes saves video and restarts live`() = runTest {
        val engine = FakeCameraEngine(settingValues = mutableMapOf(4 to 9))
        val media = FakeMediaSink()
        val fakeRecorder = FakeVideoRecorder()
        val vm = viewModel(engine, this, mediaSink = media, recorderFactory = FakeVideoRecorderFactory(fakeRecorder))
        vm.connect(FakeConnection(42))
        vm.startLive()
        vm.toggleRecording(true)
        runCurrent()
        assertTrue(vm.state.value.isRecording)
        vm.toggleRecording(true)
        runCurrent()
        assertTrue(!vm.state.value.isRecording)
        assertTrue(fakeRecorder.stopped >= 1)
        assertNotNull(media.savedVideo)
        assertEquals("HaCam_video.mp4", vm.state.value.message?.removePrefix("Saved "))
        assertEquals("startLive:9", engine.calls.last { it.startsWith("startLive") })
        vm.stopLive()
    }

    @Test fun `recording without microphone permission reports message and does not start`() = runTest {
        val engine = FakeCameraEngine(settingValues = mutableMapOf(4 to 10))
        val vm = viewModel(engine, this)
        vm.connect(FakeConnection(42))
        vm.startLive()
        vm.toggleRecording(false)
        assertTrue(!vm.state.value.isRecording)
        assertEquals("Microphone permission required", vm.state.value.message)
        vm.stopLive()
    }

    @Test fun `detach during recording discards temp file and releases recorder`() = runTest {
        val engine = FakeCameraEngine(settingValues = mutableMapOf(4 to 10))
        val media = FakeMediaSink()
        val fakeRecorder = FakeVideoRecorder()
        val factory = FakeVideoRecorderFactory(fakeRecorder)
        val vm = viewModel(engine, this, mediaSink = media, recorderFactory = factory)
        vm.connect(FakeConnection(42))
        vm.startLive()
        vm.toggleRecording(true)
        runCurrent()
        val temp = factory.createdFile!!
        assertTrue(temp.exists())
        vm.disconnect()
        assertTrue(fakeRecorder.stopped >= 1)
        assertNull(media.savedVideo)
        assertTrue(!temp.exists())
        assertEquals(LiveConnectionState.DISCONNECTED, vm.state.value.connection)
    }

    @Test fun `powerOff invokes powerOff then disconnects and closes connection once`() = runTest {
        val engine = FakeCameraEngine()
        val vm = viewModel(engine, this)
        val connection = FakeConnection(42)
        vm.connect(connection)
        vm.powerOff()
        assertTrue(engine.calls.indexOf("powerOff") >= 0)
        assertTrue(engine.calls.indexOf("powerOff") < engine.calls.indexOf("close"))
        assertEquals(1, connection.closes)
        assertEquals(LiveConnectionState.DISCONNECTED, vm.state.value.connection)
        assertEquals("Camera powered off", vm.state.value.message)
    }

    @Test fun `shutdown while recording discards temp and releases recorder`() = runTest {
        val engine = FakeCameraEngine(settingValues = mutableMapOf(4 to 10))
        val media = FakeMediaSink()
        val fakeRecorder = FakeVideoRecorder()
        val factory = FakeVideoRecorderFactory(fakeRecorder)
        val vm = viewModel(engine, this, mediaSink = media, recorderFactory = factory)
        val connection = FakeConnection(42)
        vm.connect(connection)
        vm.startLive()
        vm.toggleRecording(true)
        runCurrent()
        val temp = factory.createdFile!!
        vm.shutdown()
        assertTrue(fakeRecorder.stopped >= 1)
        assertNull(media.savedVideo)
        assertTrue(!temp.exists())
        assertEquals(1, connection.closes)
        assertEquals(LiveConnectionState.DISCONNECTED, vm.state.value.connection)
    }

    @Test fun `thermal hot sets warning state`() = runTest {
        val engine = FakeCameraEngine(nextFrames = ArrayDeque(listOf(NativeFrame(byteArrayOf(1), 2, 9))))
        val vm = viewModel(engine, this)
        vm.connect(FakeConnection(42))
        vm.startLive()
        assertEquals(ThermalStatus.HOT, vm.state.value.thermal)
        assertTrue(vm.state.value.thermalWarning)
        vm.stopLive()
    }

    @Test fun `reconnect closes previous connection once after new session opens`() = runTest {
        val engine = FakeCameraEngine()
        val vm = viewModel(engine, this)
        val first = FakeConnection(41)
        val second = FakeConnection(42)
        vm.connect(first)
        vm.connect(second)
        assertEquals(1, first.closes)
        assertEquals(0, second.closes)
        assertEquals(listOf(41, 42), engine.openedFds.takeLast(2))
        vm.disconnect()
        assertEquals(1, second.closes)
    }

    @Test fun `frame sink failure reports message and clears live state`() = runTest {
        val engine = FakeCameraEngine(nextFrames = ArrayDeque(listOf(NativeFrame(byteArrayOf(1), 0, 9))))
        val sink = FakeFrameSink().apply { throwOnFeed = true }
        val vm = viewModel(engine, this, sink)
        vm.connect(FakeConnection(42))
        vm.startLive()
        assertTrue(!vm.state.value.isLive)
        assertNotNull(vm.state.value.message)
        vm.disconnect()
    }

    @Test fun `empty recording failure does not save video`() = runTest {
        val engine = FakeCameraEngine(settingValues = mutableMapOf(4 to 10))
        val media = FakeMediaSink()
        val fakeRecorder = FakeVideoRecorder().apply { failStop = true }
        val vm = viewModel(engine, this, mediaSink = media, recorderFactory = FakeVideoRecorderFactory(fakeRecorder))
        vm.connect(FakeConnection(42))
        vm.startLive()
        vm.toggleRecording(true)
        runCurrent()
        vm.toggleRecording(true)
        runCurrent()
        assertNull(media.savedVideo)
        assertNotNull(vm.state.value.message)
        vm.stopLive()
    }

    @Test fun `shutdown during live closes session and connection once`() = runTest {
        val engine = FakeCameraEngine()
        val vm = viewModel(engine, this)
        val connection = FakeConnection(42)
        vm.connect(connection)
        vm.startLive()
        vm.shutdown()
        assertTrue(engine.closedHandles.isNotEmpty())
        assertEquals(1, connection.closes)
        assertEquals(LiveConnectionState.DISCONNECTED, vm.state.value.connection)
    }

    @Test fun `intentional disconnect does not report live failure`() = runTest {
        val engine = FakeCameraEngine()
        val vm = viewModel(engine, this)
        vm.connect(FakeConnection(42))
        vm.startLive()
        assertTrue(vm.state.value.isLive)
        vm.disconnect()
        runCurrent()
        assertNull(vm.state.value.message)
        assertTrue(!vm.state.value.isLive)
    }

    @Test fun `timer cycles off 3s 10s 20s off`() = runTest {
        val vm = viewModel(FakeCameraEngine(), this)
        vm.connect(FakeConnection(42))
        val seen = mutableListOf(vm.state.value.timerSeconds)
        repeat(4) {
            vm.cycleTimer()
            seen += vm.state.value.timerSeconds
        }
        assertEquals(listOf(0, 3, 10, 20, 0), seen)
    }

    @Test fun `photo timer counts down then captures after zero`() = runTest {
        val engine = FakeCameraEngine(photo = byteArrayOf(1))
        val tick = Channel<Unit>(Channel.UNLIMITED)
        val vm = viewModel(engine, this, countdownTick = { tick.receive() })
        vm.connect(FakeConnection(42))
        vm.cycleTimer()
        vm.capturePhoto(PhotoOrientation.Deg90)
        assertEquals(CaptureCountdown(CaptureTarget.PHOTO, 3, 3), vm.state.value.countdown)
        assertTrue(engine.photoCalls.isEmpty())
        repeat(3) {
            tick.send(Unit)
            runCurrent()
        }
        assertEquals(1, engine.photoCalls.size)
        assertEquals(Triple(3, false, 7L), engine.photoCalls.single())
        assertNull(vm.state.value.countdown)
        assertEquals(3, vm.state.value.timerSeconds)
    }

    @Test fun `video timer counts down then starts recording`() = runTest {
        val engine = FakeCameraEngine(settingValues = mutableMapOf(4 to 10))
        val tick = Channel<Unit>(Channel.UNLIMITED)
        val vm = viewModel(engine, this, countdownTick = { tick.receive() })
        vm.connect(FakeConnection(42))
        vm.cycleTimer()
        vm.toggleRecording(true)
        assertEquals(CaptureCountdown(CaptureTarget.VIDEO, 3, 3), vm.state.value.countdown)
        assertTrue(!vm.state.value.isRecording)
        repeat(3) {
            tick.send(Unit)
            runCurrent()
        }
        assertNull(vm.state.value.countdown)
        assertTrue(vm.state.value.isRecording)
        assertTrue(engine.calls.contains("startRecording"))
        vm.disconnect()
    }

    @Test fun `cancel countdown prevents capture`() = runTest {
        val engine = FakeCameraEngine(photo = byteArrayOf(1))
        val tick = Channel<Unit>(Channel.UNLIMITED)
        val vm = viewModel(engine, this, countdownTick = { tick.receive() })
        vm.connect(FakeConnection(42))
        vm.cycleTimer()
        vm.capturePhoto()
        assertNotNull(vm.state.value.countdown)
        vm.cancelCountdown()
        assertNull(vm.state.value.countdown)
        tick.send(Unit)
        runCurrent()
        assertTrue(engine.photoCalls.isEmpty())
    }

    @Test fun `busy timer cycle is ignored`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val media = object : MediaSink {
            override suspend fun savePhoto(jpeg: ByteArray, location: PhotoLocation?): SavedMedia {
                gate.await()
                return SavedMedia("gated.jpg", Uri.parse("content://hacam/gated.jpg"), "image/jpeg")
            }

            override suspend fun saveVideo(file: File): SavedMedia = error("unused")
        }
        val savingVm = viewModel(FakeCameraEngine(photo = byteArrayOf(1)), this, mediaSink = media)
        savingVm.connect(FakeConnection(42))
        savingVm.capturePhoto()
        assertTrue(savingVm.state.value.isSavingPhoto)
        savingVm.cycleTimer()
        assertEquals(0, savingVm.state.value.timerSeconds)
        gate.complete(Unit)
        runCurrent()
        assertTrue(!savingVm.state.value.isSavingPhoto)

        val recordingVm = viewModel(
            FakeCameraEngine(settingValues = mutableMapOf(4 to 10)),
            this,
        )
        recordingVm.connect(FakeConnection(42))
        recordingVm.toggleRecording(true)
        runCurrent()
        assertTrue(recordingVm.state.value.isRecording)
        recordingVm.cycleTimer()
        assertEquals(0, recordingVm.state.value.timerSeconds)
        recordingVm.disconnect()

        val tick = Channel<Unit>(Channel.UNLIMITED)
        val countdownVm = viewModel(
            FakeCameraEngine(photo = byteArrayOf(1)),
            this,
            countdownTick = { tick.receive() },
        )
        countdownVm.connect(FakeConnection(42))
        countdownVm.cycleTimer()
        countdownVm.capturePhoto()
        assertEquals(CaptureCountdown(CaptureTarget.PHOTO, 3, 3), countdownVm.state.value.countdown)
        countdownVm.cycleTimer()
        assertEquals(3, countdownVm.state.value.timerSeconds)
        countdownVm.cancelCountdown()
    }

    @Test fun `disconnect resets timer and cancels countdown`() = runTest {
        val engine = FakeCameraEngine(photo = byteArrayOf(1))
        val tick = Channel<Unit>(Channel.UNLIMITED)
        val vm = viewModel(engine, this, countdownTick = { tick.receive() })
        vm.connect(FakeConnection(42))
        vm.cycleTimer()
        vm.cycleTimer()
        assertEquals(10, vm.state.value.timerSeconds)
        vm.capturePhoto()
        assertNotNull(vm.state.value.countdown)
        vm.disconnect()
        assertNull(vm.state.value.countdown)
        assertEquals(0, vm.state.value.timerSeconds)
        tick.send(Unit)
        runCurrent()
        assertTrue(engine.photoCalls.isEmpty())
    }

    @Test fun `power off and shutdown reset timer and cancel countdown`() = runTest {
        val powerEngine = FakeCameraEngine(settingValues = mutableMapOf(4 to 10))
        val powerTick = Channel<Unit>(Channel.UNLIMITED)
        val powerVm = viewModel(powerEngine, this, countdownTick = { powerTick.receive() })
        powerVm.connect(FakeConnection(42))
        powerVm.cycleTimer()
        powerVm.cycleTimer()
        powerVm.toggleRecording(true)
        assertNotNull(powerVm.state.value.countdown)
        powerVm.powerOff()
        assertNull(powerVm.state.value.countdown)
        assertEquals(0, powerVm.state.value.timerSeconds)
        powerTick.send(Unit)
        runCurrent()
        assertTrue(!powerVm.state.value.isRecording)
        assertTrue(!powerEngine.calls.contains("startRecording"))

        val shutdownEngine = FakeCameraEngine(photo = byteArrayOf(1))
        val shutdownTick = Channel<Unit>(Channel.UNLIMITED)
        val shutdownVm = viewModel(shutdownEngine, this, countdownTick = { shutdownTick.receive() })
        shutdownVm.connect(FakeConnection(42))
        shutdownVm.cycleTimer()
        shutdownVm.cycleTimer()
        shutdownVm.capturePhoto()
        assertNotNull(shutdownVm.state.value.countdown)
        shutdownVm.shutdown()
        assertNull(shutdownVm.state.value.countdown)
        assertEquals(0, shutdownVm.state.value.timerSeconds)
        shutdownTick.send(Unit)
        runCurrent()
        assertTrue(shutdownEngine.photoCalls.isEmpty())
    }

    @Test fun `session disconnect during video countdown resets timer and prevents recording`() = runTest {
        val engine = FakeCameraEngine(settingValues = mutableMapOf(4 to 10))
        val tick = Channel<Unit>(Channel.UNLIMITED)
        var cameraSession: CameraSession? = null
        val vm = viewModel(
            engine,
            this,
            countdownTick = { tick.receive() },
            sessionFactory = { dispatcher ->
                CameraSession(engine, backgroundScope, dispatcher).also { cameraSession = it }
            },
        )
        vm.connect(FakeConnection(42))
        vm.cycleTimer()
        vm.toggleRecording(true)
        assertNotNull(vm.state.value.countdown)
        cameraSession!!.disconnect()
        runCurrent()
        assertEquals(LiveConnectionState.DISCONNECTED, vm.state.value.connection)
        assertNull(vm.state.value.countdown)
        assertEquals(0, vm.state.value.timerSeconds)
        repeat(3) {
            tick.send(Unit)
            runCurrent()
        }
        assertTrue(!vm.state.value.isRecording)
        assertTrue(!engine.calls.contains("startRecording"))
    }

    @Test fun `session failure during video countdown resets timer and prevents recording`() = runTest {
        var now = 0L
        val engine = FakeCameraEngine(
            settingValues = mutableMapOf(4 to 10),
            failKeepalive = true,
        )
        val tick = Channel<Unit>(Channel.UNLIMITED)
        val vm = viewModel(
            engine,
            this,
            countdownTick = { tick.receive() },
            sessionFactory = { dispatcher ->
                CameraSession(engine, backgroundScope, dispatcher, clock = { now })
            },
        )
        vm.connect(FakeConnection(42))
        vm.cycleTimer()
        vm.toggleRecording(true)
        assertNotNull(vm.state.value.countdown)
        now = 1_000L
        repeat(3) {
            advanceTimeBy(100)
            runCurrent()
        }
        assertEquals(LiveConnectionState.ERROR, vm.state.value.connection)
        assertNull(vm.state.value.countdown)
        assertEquals(0, vm.state.value.timerSeconds)
        repeat(3) {
            tick.send(Unit)
            runCurrent()
        }
        assertTrue(!vm.state.value.isRecording)
        assertTrue(!engine.calls.contains("startRecording"))
    }

    @Test fun `photo success sets saved media notice`() = runTest {
        val engine = FakeCameraEngine(photo = byteArrayOf(0xff.toByte(), 0xd8.toByte()))
        val media = FakeMediaSink()
        val gate = Channel<Unit>(Channel.UNLIMITED)
        val vm = viewModel(engine, this, mediaSink = media, noticeDelay = { gate.receive() })
        vm.connect(FakeConnection(42))
        vm.capturePhoto()
        val saved = vm.state.value.lastSaved
        assertNotNull(saved)
        assertEquals("HaCam_photo.jpg", saved?.name)
        assertEquals(Uri.parse("content://hacam/test.jpg"), saved?.uri)
        assertEquals("image/jpeg", saved?.mimeType)
        assertEquals("Saved HaCam_photo.jpg", vm.state.value.message)
    }

    @Test fun `video success sets saved media notice`() = runTest {
        val engine = FakeCameraEngine(settingValues = mutableMapOf(4 to 9))
        val media = FakeMediaSink()
        val gate = Channel<Unit>(Channel.UNLIMITED)
        val vm = viewModel(
            engine,
            this,
            mediaSink = media,
            recorderFactory = FakeVideoRecorderFactory(FakeVideoRecorder()),
            noticeDelay = { gate.receive() },
        )
        vm.connect(FakeConnection(42))
        vm.startLive()
        vm.toggleRecording(true)
        runCurrent()
        vm.toggleRecording(true)
        runCurrent()
        assertEquals("Saved HaCam_video.mp4", vm.state.value.message)
        val saved = vm.state.value.lastSaved
        assertNotNull(saved)
        assertEquals("HaCam_video.mp4", saved?.name)
        assertEquals(Uri.parse("content://hacam/test.mp4"), saved?.uri)
        assertEquals("video/mp4", saved?.mimeType)
        vm.stopLive()
    }

    @Test fun `saved notice auto dismisses after notice delay`() = runTest {
        val gate = Channel<Unit>(Channel.UNLIMITED)
        val vm = viewModel(
            FakeCameraEngine(photo = byteArrayOf(1)),
            this,
            mediaSink = FakeMediaSink(),
            noticeDelay = { gate.receive() },
        )
        vm.connect(FakeConnection(42))
        vm.capturePhoto()
        assertNotNull(vm.state.value.lastSaved)
        assertEquals("Saved HaCam_photo.jpg", vm.state.value.message)
        gate.send(Unit)
        runCurrent()
        assertNull(vm.state.value.message)
        assertNull(vm.state.value.lastSaved)
    }

    @Test fun `disconnect clears saved notice and reconnect shows no stale view`() = runTest {
        val engine = FakeCameraEngine(photo = byteArrayOf(1))
        val gate = Channel<Unit>(Channel.UNLIMITED)
        val vm = viewModel(
            engine,
            this,
            mediaSink = FakeMediaSink(),
            noticeDelay = { gate.receive() },
        )
        vm.connect(FakeConnection(42))
        vm.capturePhoto()
        assertEquals("Saved HaCam_photo.jpg", vm.state.value.message)
        assertNotNull(vm.state.value.lastSaved)
        vm.disconnect()
        assertNull(vm.state.value.message)
        assertNull(vm.state.value.lastSaved)
        vm.connect(FakeConnection(43))
        assertEquals(LiveConnectionState.CONNECTED, vm.state.value.connection)
        assertNull(vm.state.value.message)
        assertNull(vm.state.value.lastSaved)
        gate.send(Unit)
        runCurrent()
        assertNull(vm.state.value.message)
        assertNull(vm.state.value.lastSaved)
    }

    @Test fun `session disconnect clears saved notice`() = runTest {
        val engine = FakeCameraEngine(photo = byteArrayOf(1))
        val gate = Channel<Unit>(Channel.UNLIMITED)
        var cameraSession: CameraSession? = null
        val vm = viewModel(
            engine,
            this,
            mediaSink = FakeMediaSink(),
            noticeDelay = { gate.receive() },
            sessionFactory = { dispatcher ->
                CameraSession(engine, backgroundScope, dispatcher).also { cameraSession = it }
            },
        )
        vm.connect(FakeConnection(42))
        vm.capturePhoto()
        assertEquals("Saved HaCam_photo.jpg", vm.state.value.message)
        assertNotNull(vm.state.value.lastSaved)
        cameraSession!!.disconnect()
        runCurrent()
        assertEquals(LiveConnectionState.DISCONNECTED, vm.state.value.connection)
        assertNull(vm.state.value.message)
        assertNull(vm.state.value.lastSaved)
    }

    @Test fun `session failure clears saved notice`() = runTest {
        var now = 0L
        val engine = FakeCameraEngine(
            photo = byteArrayOf(1),
            failKeepalive = true,
        )
        val gate = Channel<Unit>(Channel.UNLIMITED)
        val vm = viewModel(
            engine,
            this,
            mediaSink = FakeMediaSink(),
            noticeDelay = { gate.receive() },
            sessionFactory = { dispatcher ->
                CameraSession(engine, backgroundScope, dispatcher, clock = { now })
            },
        )
        vm.connect(FakeConnection(42))
        vm.capturePhoto()
        assertEquals("Saved HaCam_photo.jpg", vm.state.value.message)
        assertNotNull(vm.state.value.lastSaved)
        now = 1_000L
        repeat(3) {
            advanceTimeBy(100)
            runCurrent()
        }
        assertEquals(LiveConnectionState.ERROR, vm.state.value.connection)
        assertNotNull(vm.state.value.error)
        assertNull(vm.state.value.message)
        assertNull(vm.state.value.lastSaved)
    }

    @Test fun `disconnect clears error notice after failed save`() = runTest {
        val media = FakeMediaSink().apply { throwOnPhoto = true }
        val vm = viewModel(FakeCameraEngine(photo = byteArrayOf(1)), this, mediaSink = media)
        vm.connect(FakeConnection(42))
        vm.capturePhoto()
        assertEquals("save failed", vm.state.value.message)
        vm.disconnect()
        assertNull(vm.state.value.message)
        assertNull(vm.state.value.lastSaved)
        vm.connect(FakeConnection(43))
        assertEquals(LiveConnectionState.CONNECTED, vm.state.value.connection)
        assertNull(vm.state.value.message)
        assertNull(vm.state.value.lastSaved)
    }

    @Test fun `reconnect clears old permission denied notice`() = runTest {
        val vm = viewModel(FakeCameraEngine(), this)
        vm.onPermissionDenied()
        assertEquals("USB permission denied", vm.state.value.message)
        vm.connect(FakeConnection(42))
        assertEquals(LiveConnectionState.CONNECTED, vm.state.value.connection)
        assertNull(vm.state.value.message)
        assertNull(vm.state.value.lastSaved)
    }

    @Test fun `new capture cancels previous dismissal so old gate cannot clear new notice`() = runTest {
        val gates = mutableListOf<Channel<Unit>>()
        val vm = viewModel(
            FakeCameraEngine(photo = byteArrayOf(1)),
            this,
            mediaSink = FakeMediaSink(),
            noticeDelay = {
                val gate = Channel<Unit>(Channel.UNLIMITED)
                gates += gate
                gate.receive()
            },
        )
        vm.connect(FakeConnection(42))
        vm.capturePhoto()
        assertEquals(1, gates.size)
        vm.capturePhoto()
        assertEquals(2, gates.size)
        gates[0].send(Unit)
        runCurrent()
        assertEquals("Saved HaCam_photo.jpg", vm.state.value.message)
        assertNotNull(vm.state.value.lastSaved)
        gates[1].send(Unit)
        runCurrent()
        assertNull(vm.state.value.message)
        assertNull(vm.state.value.lastSaved)
    }

    @Test fun `starting a new capture clears prior saved notice`() = runTest {
        val engine = FakeCameraEngine(photo = byteArrayOf(1))
        val media = FakeMediaSink()
        val secondSave = CompletableDeferred<Unit>()
        var saves = 0
        media.beforeSave = {
            saves += 1
            if (saves == 2) secondSave.await()
        }
        val gate = Channel<Unit>(Channel.UNLIMITED)
        val vm = viewModel(
            engine,
            this,
            mediaSink = media,
            noticeDelay = { gate.receive() },
        )
        vm.connect(FakeConnection(42))
        vm.capturePhoto()
        assertNotNull(vm.state.value.lastSaved)
        vm.capturePhoto()
        assertNull(vm.state.value.message)
        assertNull(vm.state.value.lastSaved)
        secondSave.complete(Unit)
        runCurrent()
        assertEquals("Saved HaCam_photo.jpg", vm.state.value.message)
        assertNotNull(vm.state.value.lastSaved)
    }

    @Test fun `dismissMessage clears notice and saved media`() = runTest {
        val gate = Channel<Unit>(Channel.UNLIMITED)
        val vm = viewModel(
            FakeCameraEngine(photo = byteArrayOf(1)),
            this,
            mediaSink = FakeMediaSink(),
            noticeDelay = { gate.receive() },
        )
        vm.connect(FakeConnection(42))
        vm.capturePhoto()
        vm.dismissMessage()
        assertNull(vm.state.value.message)
        assertNull(vm.state.value.lastSaved)
        gate.send(Unit)
        runCurrent()
        assertNull(vm.state.value.message)
        assertNull(vm.state.value.lastSaved)
    }

    @Test fun `photo save failure reports error without saved media`() = runTest {
        val media = FakeMediaSink().apply { throwOnPhoto = true }
        val vm = viewModel(
            FakeCameraEngine(photo = byteArrayOf(1)),
            this,
            mediaSink = media,
        )
        vm.connect(FakeConnection(42))
        vm.capturePhoto()
        assertEquals("save failed", vm.state.value.message)
        assertNull(vm.state.value.lastSaved)
    }

    @Test fun `openFailed reports error and clears saved media`() = runTest {
        val gate = Channel<Unit>(Channel.UNLIMITED)
        val vm = viewModel(
            FakeCameraEngine(photo = byteArrayOf(1)),
            this,
            mediaSink = FakeMediaSink(),
            noticeDelay = { gate.receive() },
        )
        vm.connect(FakeConnection(42))
        vm.capturePhoto()
        assertNotNull(vm.state.value.lastSaved)
        vm.openFailed()
        assertEquals("No app can open this file", vm.state.value.message)
        assertNull(vm.state.value.lastSaved)
        gate.send(Unit)
        runCurrent()
        assertEquals("No app can open this file", vm.state.value.message)
    }

    @Test fun `three photo notice carries last saved media uri`() = runTest {
        var count = 0
        val media = object : MediaSink {
            override suspend fun savePhoto(jpeg: ByteArray, location: PhotoLocation?): SavedMedia {
                count += 1
                return SavedMedia(
                    name = "HaCam_photo_$count.jpg",
                    uri = Uri.parse("content://hacam/photo_$count.jpg"),
                    mimeType = "image/jpeg",
                )
            }

            override suspend fun saveVideo(file: File): SavedMedia = error("unused")
        }
        val gate = Channel<Unit>(Channel.UNLIMITED)
        val vm = viewModel(
            FakeCameraEngine(photo = byteArrayOf(1)),
            this,
            mediaSink = media,
            capturePreferences = InMemoryCapturePreferences(initialPhotos = 3),
            noticeDelay = { gate.receive() },
        )
        vm.connect(FakeConnection(42))
        vm.capturePhoto()
        assertEquals("Saved 3 photos", vm.state.value.message)
        val saved = vm.state.value.lastSaved
        assertNotNull(saved)
        assertEquals("HaCam_photo_3.jpg", saved?.name)
        assertEquals(Uri.parse("content://hacam/photo_3.jpg"), saved?.uri)
        assertEquals("image/jpeg", saved?.mimeType)
        assertEquals("HaCam_photo_3.jpg", vm.state.value.lastSavedPhoto)
    }

    @Test fun `location off does not request fix and passes null`() = runTest {
        val locationSource = FakeLocationSource(location = PhotoLocation(48.8566, 2.3522))
        val media = FakeMediaSink()
        val vm = viewModel(
            FakeCameraEngine(photo = byteArrayOf(1)),
            this,
            mediaSink = media,
            capturePreferences = InMemoryCapturePreferences(initialLocation = false),
            locationSource = locationSource,
        )
        vm.connect(FakeConnection(42))
        vm.capturePhoto()
        assertEquals(0, locationSource.calls)
        assertEquals(listOf<PhotoLocation?>(null), media.savedLocations)
        assertEquals("Saved HaCam_photo.jpg", vm.state.value.message)
        assertTrue(vm.state.value.message?.contains("no location") == false)
        assertTrue(!vm.state.value.isSavingPhoto)
    }

    @Test fun `location on passes fix and reuses one fix for three shots`() = runTest {
        val fix = PhotoLocation(48.8566, 2.3522)
        val locationSource = FakeLocationSource(location = fix)
        val media = FakeMediaSink()
        val vm = viewModel(
            FakeCameraEngine(photo = byteArrayOf(1)),
            this,
            mediaSink = media,
            capturePreferences = InMemoryCapturePreferences(initialPhotos = 3, initialLocation = true),
            locationSource = locationSource,
        )
        vm.connect(FakeConnection(42))
        vm.capturePhoto()
        assertEquals(1, locationSource.calls)
        assertEquals(listOf<PhotoLocation?>(fix, fix, fix), media.savedLocations)
        assertEquals("Saved 3 photos", vm.state.value.message)
        assertTrue(!vm.state.value.isSavingPhoto)
    }

    @Test fun `location request starts at shutter tap before countdown ends`() = runTest {
        val locationSource = FakeLocationSource(suspendForever = true)
        val tick = Channel<Unit>(Channel.UNLIMITED)
        val media = FakeMediaSink()
        val vm = viewModel(
            FakeCameraEngine(photo = byteArrayOf(1)),
            this,
            mediaSink = media,
            countdownTick = { tick.receive() },
            capturePreferences = InMemoryCapturePreferences(initialLocation = true),
            locationSource = locationSource,
        )
        vm.connect(FakeConnection(42))
        vm.cycleTimer()
        vm.cycleTimer()
        assertEquals(10, vm.state.value.timerSeconds)
        vm.capturePhoto()
        assertEquals(1, locationSource.calls)
        assertNotNull(vm.state.value.countdown)
        assertEquals(CaptureTarget.PHOTO, vm.state.value.countdown?.target)
        assertTrue(media.savedPhotos.isEmpty())
        vm.cancelCountdown()
        assertNull(vm.state.value.countdown)
        runCurrent()
        assertEquals(1, locationSource.cancellations)
    }

    @Test fun `missing location saves with suffix and clears request`() = runTest {
        val locationSource = FakeLocationSource(suspendForever = true)
        val media = FakeMediaSink()
        val vm = viewModel(
            FakeCameraEngine(photo = byteArrayOf(1)),
            this,
            mediaSink = media,
            capturePreferences = InMemoryCapturePreferences(initialLocation = true),
            locationSource = locationSource,
            locationWaitMs = 0L,
        )
        vm.connect(FakeConnection(42))
        vm.capturePhoto()
        runCurrent()
        assertEquals(1, locationSource.calls)
        assertEquals(1, locationSource.cancellations)
        assertEquals(listOf<PhotoLocation?>(null), media.savedLocations)
        val message = vm.state.value.message
        assertNotNull(message)
        assertTrue(message!!.endsWith(" — no location"))
        assertTrue(!vm.state.value.isSavingPhoto)
    }

    @Test fun `cancel countdown cancels location request`() = runTest {
        val locationSource = FakeLocationSource(suspendForever = true)
        val tick = Channel<Unit>(Channel.UNLIMITED)
        val engine = FakeCameraEngine(photo = byteArrayOf(1))
        val media = FakeMediaSink()
        val vm = viewModel(
            engine,
            this,
            mediaSink = media,
            countdownTick = { tick.receive() },
            capturePreferences = InMemoryCapturePreferences(initialLocation = true),
            locationSource = locationSource,
        )
        vm.connect(FakeConnection(42))
        vm.cycleTimer()
        vm.capturePhoto()
        assertNotNull(vm.state.value.countdown)
        assertEquals(1, locationSource.calls)
        vm.cancelCountdown()
        assertNull(vm.state.value.countdown)
        runCurrent()
        assertEquals(1, locationSource.cancellations)
        tick.send(Unit)
        runCurrent()
        assertTrue(engine.photoCalls.isEmpty())
        assertTrue(media.savedPhotos.isEmpty())
    }

    @Test fun `disconnect during countdown cancels location request`() = runTest {
        val locationSource = FakeLocationSource(suspendForever = true)
        val tick = Channel<Unit>(Channel.UNLIMITED)
        val engine = FakeCameraEngine(photo = byteArrayOf(1))
        val media = FakeMediaSink()
        val vm = viewModel(
            engine,
            this,
            mediaSink = media,
            countdownTick = { tick.receive() },
            capturePreferences = InMemoryCapturePreferences(initialLocation = true),
            locationSource = locationSource,
        )
        vm.connect(FakeConnection(42))
        vm.cycleTimer()
        vm.capturePhoto()
        assertNotNull(vm.state.value.countdown)
        assertEquals(1, locationSource.calls)
        vm.disconnect()
        assertNull(vm.state.value.countdown)
        assertEquals(0, vm.state.value.timerSeconds)
        runCurrent()
        assertEquals(1, locationSource.cancellations)
        tick.send(Unit)
        runCurrent()
        assertTrue(engine.photoCalls.isEmpty())
        assertTrue(media.savedPhotos.isEmpty())
        assertEquals(LiveConnectionState.DISCONNECTED, vm.state.value.connection)
    }

    @Test fun `one fix timing out is not awaited again`() = runTest {
        val locationSource = FakeLocationSource(suspendForever = true)
        val media = FakeMediaSink()
        val vm = viewModel(
            FakeCameraEngine(photo = byteArrayOf(1)),
            this,
            mediaSink = media,
            capturePreferences = InMemoryCapturePreferences(initialPhotos = 3, initialLocation = true),
            locationSource = locationSource,
            locationWaitMs = 0L,
        )
        vm.connect(FakeConnection(42))
        vm.capturePhoto()
        runCurrent()
        assertEquals(1, locationSource.calls)
        assertEquals(listOf<PhotoLocation?>(null, null, null), media.savedLocations)
        assertEquals("Saved 3 photos — no location", vm.state.value.message)
        assertTrue(!vm.state.value.isSavingPhoto)
    }

    @Test fun `slow location fix is awaited before first save`() = runTest {
        val gate = CompletableDeferred<PhotoLocation>()
        val fix = PhotoLocation(40.4168, -3.7038)
        var calls = 0
        val locationSource = object : LocationSource {
            override suspend fun currentLocation(): PhotoLocation? {
                calls += 1
                return gate.await()
            }
        }
        val media = FakeMediaSink()
        val vm = viewModel(
            FakeCameraEngine(photo = byteArrayOf(1)),
            this,
            mediaSink = media,
            capturePreferences = InMemoryCapturePreferences(initialLocation = true),
            locationSource = locationSource,
        )
        vm.connect(FakeConnection(42))
        vm.capturePhoto()
        assertEquals(1, calls)
        assertTrue(vm.state.value.isSavingPhoto)
        assertTrue(media.savedPhotos.isEmpty())
        gate.complete(fix)
        runCurrent()
        assertEquals(listOf<PhotoLocation?>(fix), media.savedLocations)
        assertEquals("Saved HaCam_photo.jpg", vm.state.value.message)
        assertTrue(!vm.state.value.isSavingPhoto)
    }

    @Test fun `location wait times out after locationWaitMs`() = runTest {
        val locationSource = FakeLocationSource(suspendForever = true)
        val media = FakeMediaSink()
        val vm = viewModel(
            FakeCameraEngine(photo = byteArrayOf(1)),
            this,
            mediaSink = media,
            capturePreferences = InMemoryCapturePreferences(initialLocation = true),
            locationSource = locationSource,
            locationWaitMs = 5_000L,
        )
        vm.connect(FakeConnection(42))
        vm.capturePhoto()
        assertTrue(vm.state.value.isSavingPhoto)
        assertTrue(media.savedPhotos.isEmpty())
        advanceTimeBy(4_999L)
        runCurrent()
        assertTrue(media.savedPhotos.isEmpty())
        advanceTimeBy(1L)
        runCurrent()
        assertEquals(1, locationSource.calls)
        assertEquals(1, locationSource.cancellations)
        assertEquals(listOf<PhotoLocation?>(null), media.savedLocations)
        assertTrue(vm.state.value.message?.endsWith(" — no location") == true)
        assertTrue(!vm.state.value.isSavingPhoto)
    }
}
