package cl.frabarz.hacam.ui.settings

import cl.frabarz.hacam.camera.CameraSession
import cl.frabarz.hacam.camera.CameraSetting
import cl.frabarz.hacam.camera.FakeCameraEngine
import cl.frabarz.hacam.prefs.InMemoryCapturePreferences
import cl.frabarz.hacam.util.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private fun session(engine: FakeCameraEngine, scope: TestScope): CameraSession =
        CameraSession(engine, scope.backgroundScope, UnconfinedTestDispatcher(scope.testScheduler)).also { s ->
            kotlinx.coroutines.runBlocking { s.connect(7) }
        }

    private fun connectedEngine(values: MutableMap<Int, Int> = mutableMapOf(3 to 3, 4 to 9, 7 to 2, 8 to 1, 9 to 5, 12 to 8, 17 to 1)) =
        FakeCameraEngine(settingValues = values)

    @Test fun `load reads each setting into state`() = runTest {
        val engine = connectedEngine()
        val vm = SettingsViewModel(session(engine, this), InMemoryCapturePreferences())
        vm.load()
        val s = vm.state.value
        assertTrue(!s.isLoading)
        assertEquals(3, s.settings.photoResolution)
        assertEquals(9, s.settings.videoResolution)
        assertEquals(2, s.settings.ev)
        assertEquals(1, s.settings.whiteBalance)
        assertEquals(5, s.settings.filter)
        assertEquals(8, s.settings.bitrate)
        assertEquals(1, s.settings.logo)
    }

    @Test fun `update writes changed setting and updates state`() = runTest {
        val engine = connectedEngine()
        val vm = SettingsViewModel(session(engine, this), InMemoryCapturePreferences())
        vm.load()
        vm.update(CameraSetting.FILTER, 3)
        assertTrue(engine.calls.contains("writeSetting:9=3"))
        assertEquals(3, vm.state.value.settings.filter)
    }

    @Test fun `update failure keeps old value and sets error`() = runTest {
        val engine = connectedEngine()
        val vm = SettingsViewModel(session(engine, this), InMemoryCapturePreferences())
        vm.load()
        engine.failWrite = true
        vm.update(CameraSetting.FILTER, 3)
        assertEquals(5, vm.state.value.settings.filter)
        assertNotNull(vm.state.value.error)
    }

    @Test fun `syncTime calls engine syncDateTime`() = runTest {
        val engine = connectedEngine()
        val vm = SettingsViewModel(session(engine, this), InMemoryCapturePreferences())
        vm.syncTime()
        assertTrue(engine.calls.contains("syncDateTime"))
        assertNotNull(vm.state.value.message)
    }

    @Test fun `photos per shutter updates preference and state`() = runTest {
        val prefs = InMemoryCapturePreferences()
        val vm = SettingsViewModel(session(connectedEngine(), this), prefs)
        assertEquals(1, vm.state.value.photosPerShutter)
        vm.setPhotosPerShutter(3)
        assertEquals(3, prefs.photosPerShutter.value)
        assertEquals(3, vm.state.value.photosPerShutter)
        vm.setPhotosPerShutter(1)
        assertEquals(1, prefs.photosPerShutter.value)
        assertEquals(1, vm.state.value.photosPerShutter)
    }

    @Test fun `save location updates preference and state`() = runTest {
        val prefs = InMemoryCapturePreferences()
        val vm = SettingsViewModel(session(connectedEngine(), this), prefs)
        assertEquals(false, vm.state.value.saveLocation)
        vm.setSaveLocation(true)
        assertEquals(true, prefs.saveLocation.value)
        assertEquals(true, vm.state.value.saveLocation)
        vm.setSaveLocation(false)
        assertEquals(false, prefs.saveLocation.value)
        assertEquals(false, vm.state.value.saveLocation)
    }

    @Test fun `save location starts from stored preference`() = runTest {
        val prefs = InMemoryCapturePreferences(initialLocation = true)
        val vm = SettingsViewModel(session(connectedEngine(), this), prefs)
        assertEquals(true, vm.state.value.saveLocation)
    }

    @Test fun `permission denied reports location error and keeps preference off`() = runTest {
        val prefs = InMemoryCapturePreferences()
        val vm = SettingsViewModel(session(connectedEngine(), this), prefs)
        vm.reportLocationPermissionDenied()
        assertEquals("Location permission required", vm.state.value.error)
        assertEquals(false, prefs.saveLocation.value)
        assertEquals(false, vm.state.value.saveLocation)
    }

    @Test fun `permission denied clears previously enabled save location`() = runTest {
        val prefs = InMemoryCapturePreferences(initialLocation = true)
        val vm = SettingsViewModel(session(connectedEngine(), this), prefs)
        assertEquals(true, prefs.saveLocation.value)
        assertEquals(true, vm.state.value.saveLocation)
        vm.reportLocationPermissionDenied()
        assertEquals("Location permission required", vm.state.value.error)
        assertEquals(false, prefs.saveLocation.value)
        assertEquals(false, vm.state.value.saveLocation)
    }

    @Test fun `load failure sets error and loading false`() = runTest {
        val engine = connectedEngine()
        engine.failRead = true
        val vm = SettingsViewModel(session(engine, this), InMemoryCapturePreferences())
        vm.load()
        assertTrue(!vm.state.value.isLoading)
        assertNotNull(vm.state.value.error)
        assertNull(vm.state.value.message)
    }
}
