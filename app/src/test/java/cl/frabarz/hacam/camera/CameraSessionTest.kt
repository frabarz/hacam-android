package cl.frabarz.hacam.camera

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CameraSessionTest {

    @Test
    fun `connect opens fd and exposes camera info`() = runTest {
        val engine = FakeCameraEngine(model = "ABILITY", firmware = "v1", protocol = "v2")
        val session = CameraSession(engine, backgroundScope, StandardTestDispatcher(testScheduler))
        val info = session.connect(42)
        assertEquals("ABILITY", info.model)
        assertEquals("v1", info.firmware)
        assertEquals("v2", info.protocolVersion)
        assertEquals(listOf(42), engine.openedFds)
        assertEquals(CameraSessionState.Connected(info), session.state.value)
    }

    @Test
    fun `keepalive runs after five hundred milliseconds idle`() = runTest {
        var now = 0L
        val engine = FakeCameraEngine()
        val dispatcher = StandardTestDispatcher(testScheduler)
        val session = CameraSession(engine, backgroundScope, dispatcher, clock = { now })
        session.connect(7)
        advanceTimeBy(450); runCurrent()
        assertEquals(0, engine.keepaliveCount)
        now = 500
        advanceTimeBy(100); runCurrent()
        assertEquals(1, engine.keepaliveCount)
    }

    @Test
    fun `recent activity suppresses keepalive`() = runTest {
        var now = 0L
        val engine = FakeCameraEngine(nextFrames = ArrayDeque(listOf(null)))
        val dispatcher = StandardTestDispatcher(testScheduler)
        val session = CameraSession(engine, backgroundScope, dispatcher, clock = { now })
        session.connect(7)
        now = 300
        session.nextFrame()
        now = 700
        advanceTimeBy(300); runCurrent()
        assertEquals(0, engine.keepaliveCount)
    }

    @Test
    fun `nextFrame maps thermal and resolution metadata`() = runTest {
        val engine = FakeCameraEngine(nextFrames = ArrayDeque(listOf(NativeFrame(byteArrayOf(1), 1, 9))))
        val session = CameraSession(engine, backgroundScope, StandardTestDispatcher(testScheduler))
        session.connect(7)
        val frame = session.nextFrame()!!
        assertEquals(ThermalStatus.WARM, frame.thermal)
        assertEquals(9, frame.resolutionCode)
        assertArrayEquals(byteArrayOf(1), frame.data)
    }

    @Test
    fun `takePhoto forwards orientation and live flag`() = runTest {
        val engine = FakeCameraEngine(photo = byteArrayOf(0xff.toByte(), 0xd8.toByte()))
        val session = CameraSession(engine, backgroundScope, StandardTestDispatcher(testScheduler))
        session.connect(7)
        session.startLive(LiveResolution.R1920)
        val jpeg = session.takePhoto(PhotoOrientation.Deg90, wasLiveViewInitialized = true)
        assertArrayEquals(engine.photo, jpeg)
        assertEquals(listOf(Triple(3, true, 7L)), engine.photoCalls)
    }

    @Test
    fun `startRecording stops live before recording and stopRecording releases`() = runTest {
        val engine = FakeCameraEngine()
        val session = CameraSession(engine, backgroundScope, StandardTestDispatcher(testScheduler))
        session.connect(7)
        session.startLive(LiveResolution.R1920)
        session.startRecording()
        assertEquals(listOf("stopLive", "startRecording"), engine.calls.takeLast(2))
        session.stopRecording()
        assertEquals("stopRecording", engine.calls.last())
    }

    @Test
    fun `disconnect closes exactly once and is idempotent`() = runTest {
        val engine = FakeCameraEngine()
        val session = CameraSession(engine, backgroundScope, StandardTestDispatcher(testScheduler))
        session.connect(7)
        session.disconnect()
        session.disconnect()
        assertEquals(listOf(7L), engine.closedHandles)
        assertEquals(CameraSessionState.Disconnected, session.state.value)
    }

    @Test
    fun `connect failure after open closes the native handle`() = runTest {
        val engine = FakeCameraEngine(failModel = true)
        val session = CameraSession(engine, backgroundScope, StandardTestDispatcher(testScheduler))
        try {
            session.connect(7)
            throw AssertionError("expected connect to fail")
        } catch (expected: java.io.IOException) {
            // expected
        }
        assertEquals(listOf(7L), engine.closedHandles)
        assertEquals(CameraSessionState.Failed("model failed"), session.state.value)
    }
}
