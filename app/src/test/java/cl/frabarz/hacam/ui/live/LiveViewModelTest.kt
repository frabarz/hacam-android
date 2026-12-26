package cl.frabarz.hacam.ui.live

import cl.frabarz.hacam.camera.CameraSession
import cl.frabarz.hacam.camera.FakeCameraEngine
import cl.frabarz.hacam.camera.LiveResolution
import cl.frabarz.hacam.camera.NativeFrame
import cl.frabarz.hacam.camera.PhotoOrientation
import cl.frabarz.hacam.camera.ThermalStatus
import cl.frabarz.hacam.gl.Projection
import cl.frabarz.hacam.usb.CameraConnection
import cl.frabarz.hacam.util.MainDispatcherRule
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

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
        mediaSink: FakeMediaSink = FakeMediaSink(),
    ): LiveViewModel {
        val dispatcher = UnconfinedTestDispatcher(testScope.testScheduler)
        return LiveViewModel(session(engine, testScope, dispatcher), sink, dispatcher, mediaSink = mediaSink)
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
        assertTrue(vm.state.value.message!!.contains("Saved"))
        assertEquals("HaCam_photo.jpg", vm.state.value.lastSavedPhoto)
        assertTrue(!vm.state.value.isSavingPhoto)
        vm.stopLive()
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
}
