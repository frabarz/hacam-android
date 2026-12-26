package cl.frabarz.hacam.ui.live

import cl.frabarz.hacam.camera.CameraSession
import cl.frabarz.hacam.camera.FakeCameraEngine
import cl.frabarz.hacam.usb.CameraConnection
import cl.frabarz.hacam.util.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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

    @Test fun `connect opens session and enters connected state`() = runTest {
        val engine = FakeCameraEngine(model = "ABILITY")
        val vm = LiveViewModel(session(engine, this, UnconfinedTestDispatcher(testScheduler)))
        val connection = FakeConnection(42)

        vm.connect(connection)

        assertEquals(42, engine.openedFds.single())
        assertEquals(LiveConnectionState.CONNECTED, vm.state.value.connection)
        assertEquals("ABILITY", vm.state.value.cameraInfo?.model)
    }

    @Test fun `permission denied shows a message and stays disconnected`() = runTest {
        val vm = LiveViewModel(session(FakeCameraEngine(), this, UnconfinedTestDispatcher(testScheduler)))
        vm.onPermissionDenied()
        assertEquals(LiveConnectionState.DISCONNECTED, vm.state.value.connection)
        assertNotNull(vm.state.value.message)
    }

    @Test fun `connect failure reports error and closes connection once`() = runTest {
        val engine = FakeCameraEngine(failOpen = true)
        val vm = LiveViewModel(session(engine, this, UnconfinedTestDispatcher(testScheduler)))
        val connection = FakeConnection(42)

        vm.connect(connection)

        assertEquals(LiveConnectionState.ERROR, vm.state.value.connection)
        assertNotNull(vm.state.value.error)
        assertEquals(1, connection.closes)
    }

    @Test fun `disconnect closes connection and session once`() = runTest {
        val engine = FakeCameraEngine()
        val vm = LiveViewModel(session(engine, this, UnconfinedTestDispatcher(testScheduler)))
        val connection = FakeConnection(42)
        vm.connect(connection)

        vm.disconnect()

        assertEquals(1, connection.closes)
        assertEquals(listOf(7L), engine.closedHandles)
        assertEquals(LiveConnectionState.DISCONNECTED, vm.state.value.connection)
        assertTrue(vm.state.value.cameraInfo == null)
    }
}
