package cl.frabarz.hacam.ui.settings

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import cl.frabarz.hacam.camera.CameraSetting
import cl.frabarz.hacam.camera.CameraSettings
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsScreenTest {
    @get:Rule val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun content(
        settings: CameraSettings = CameraSettings(),
        photosPerShutter: Int = 1,
        saveLocation: Boolean = false,
        error: String? = null,
        message: String? = null,
        onSettingChange: (CameraSetting, Int) -> Unit = { _, _ -> },
        onPhotosPerShutterChange: (Int) -> Unit = {},
        onSaveLocationChange: (Boolean) -> Unit = {},
        onSyncTime: () -> Unit = {},
        onPowerOff: () -> Unit = {},
        onBack: () -> Unit = {},
    ) {
        composeRule.setContent {
            SettingsScreen(
                uiState = SettingsUiState(
                    isLoading = false,
                    settings = settings,
                    photosPerShutter = photosPerShutter,
                    saveLocation = saveLocation,
                    error = error,
                    message = message,
                ),
                onSettingChange = onSettingChange,
                onPhotosPerShutterChange = onPhotosPerShutterChange,
                onSaveLocationChange = onSaveLocationChange,
                onSyncTime = onSyncTime,
                onPowerOff = onPowerOff,
                onBack = onBack,
            )
        }
    }

    @Test fun `loading state shows progress`() {
        composeRule.setContent {
            SettingsScreen(
                uiState = SettingsUiState(isLoading = true),
                onSettingChange = { _, _ -> },
                onPhotosPerShutterChange = {},
                onSaveLocationChange = {},
                onSyncTime = {},
                onPowerOff = {},
                onBack = {},
            )
        }
        composeRule.onNodeWithTag("settings_loading").assertIsDisplayed()
    }

    @Test fun `system back returns to the live screen`() {
        var backs = 0
        content(onBack = { backs += 1 })
        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        assertEquals(1, backs)
    }

    @Test fun `top bar uses standard title and back icon`() {
        var backs = 0
        content(onBack = { backs += 1 })
        composeRule.onNodeWithText("Settings").assertIsDisplayed()
        composeRule.onNodeWithText("Back").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_back").performClick()
        assertEquals(1, backs)
    }

    @Test fun `sections group camera, solo capture, and camera actions`() {
        content()
        composeRule.onNodeWithText("Camera").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_photo_resolution_4").assertIsDisplayed().assertIsSelected()
        composeRule.onNodeWithTag("settings_video_resolution_10").assertIsDisplayed().assertIsSelected()
        composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("settings_save_location"))
        composeRule.onNodeWithText("Solo capture").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_save_location").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("settings_power_off"))
        composeRule.onNodeWithText("Camera actions").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_sync_time").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_power_off").assertIsDisplayed()
    }

    @Test fun `selecting a segmented option triggers callback`() {
        var changed: Pair<CameraSetting, Int>? = null
        content(onSettingChange = { setting, value -> changed = setting to value })
        composeRule.onNodeWithTag("settings_photo_resolution_3").performClick()
        assertEquals(CameraSetting.PHOTO_RESOLUTION to 3, changed)
    }

    @Test fun `unsupported camera value hides its setting row instead of showing a raw number`() {
        content(settings = CameraSettings(bitrate = 2))
        composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("settings_logo"))
        composeRule.onNodeWithTag("settings_logo").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_bitrate").assertDoesNotExist()
        composeRule.onNodeWithText("2").assertDoesNotExist()
    }

    @Test fun `huawei logo uses a switch and fires callback`() {
        val changes = mutableListOf<Int>()
        var state by mutableStateOf(SettingsUiState(isLoading = false))
        composeRule.setContent {
            SettingsScreen(
                uiState = state,
                onSettingChange = { setting, value ->
                    if (setting == CameraSetting.LOGO) {
                        changes += value
                        state = state.copy(settings = state.settings.copy(logo = value))
                    }
                },
                onPhotosPerShutterChange = {},
                onSaveLocationChange = {},
                onSyncTime = {},
                onPowerOff = {},
                onBack = {},
            )
        }
        composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("settings_logo"))
        composeRule.onNodeWithText("Huawei logo").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_logo").assertIsOff()
        composeRule.onNodeWithTag("settings_logo").performClick()
        assertEquals(listOf(1), changes)
        composeRule.onNodeWithTag("settings_logo").assertIsOn()
        composeRule.onNodeWithTag("settings_logo").performClick()
        assertEquals(listOf(1, 0), changes)
        composeRule.onNodeWithTag("settings_logo").assertIsOff()
    }

    @Test fun `longer option settings keep a dropdown selector`() {
        var changed: Pair<CameraSetting, Int>? = null
        content(onSettingChange = { setting, value -> changed = setting to value })
        composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("settings_bitrate"))
        composeRule.onNodeWithTag("settings_bitrate_16").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_bitrate").performClick()
        composeRule.onNodeWithText("High").performClick()
        assertEquals(CameraSetting.BITRATE to 16, changed)
    }

    @Test fun `EV slider shows the current value and writes the mapped protocol code`() {
        var changed: Pair<CameraSetting, Int>? = null
        content(settings = CameraSettings(ev = 0), onSettingChange = { setting, value -> changed = setting to value })
        composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("settings_ev"))
        composeRule.onNodeWithText("0.0").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_ev").performSemanticsAction(SemanticsActions.SetProgress) { setProgress ->
            setProgress(0f)
        }
        assertEquals(CameraSetting.EV to 1, changed)
    }

    @Test fun `photos per shutter row follows selection and fires callback`() {
        val changes = mutableListOf<Int>()
        var state by mutableStateOf(SettingsUiState(isLoading = false, photosPerShutter = 1))
        composeRule.setContent {
            SettingsScreen(
                uiState = state,
                onSettingChange = { _, _ -> },
                onPhotosPerShutterChange = { value ->
                    changes += value
                    state = state.copy(photosPerShutter = value)
                },
                onSaveLocationChange = {},
                onSyncTime = {},
                onPowerOff = {},
                onBack = {},
            )
        }
        composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("settings_photos_per_shutter_1"))
        composeRule.onNodeWithText("Photos per shutter").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_photos_per_shutter_1").assertIsDisplayed().assertIsSelected()
        composeRule.onNodeWithTag("settings_photos_per_shutter_3").assertIsDisplayed().assertIsNotSelected()
        composeRule.onNodeWithTag("settings_photos_per_shutter_3").performClick()
        assertEquals(listOf(3), changes)
        composeRule.onNodeWithTag("settings_photos_per_shutter_3").assertIsSelected()
        composeRule.onNodeWithTag("settings_photos_per_shutter_1").assertIsNotSelected()
    }

    @Test fun `save photo location uses a switch and fires callback`() {
        val changes = mutableListOf<Boolean>()
        var state by mutableStateOf(SettingsUiState(isLoading = false, saveLocation = false))
        composeRule.setContent {
            SettingsScreen(
                uiState = state,
                onSettingChange = { _, _ -> },
                onPhotosPerShutterChange = {},
                onSaveLocationChange = { value ->
                    changes += value
                    state = state.copy(saveLocation = value)
                },
                onSyncTime = {},
                onPowerOff = {},
                onBack = {},
            )
        }
        composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("settings_save_location"))
        composeRule.onNodeWithText("Save photo location").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_save_location").assertIsOff()
        composeRule.onNodeWithTag("settings_save_location").performClick()
        assertEquals(listOf(true), changes)
        composeRule.onNodeWithTag("settings_save_location").assertIsOn()
        composeRule.onNodeWithTag("settings_save_location").performClick()
        assertEquals(listOf(true, false), changes)
        composeRule.onNodeWithTag("settings_save_location").assertIsOff()
    }

    @Test fun `location permission error renders with the save location row`() {
        content(saveLocation = false, error = "Location permission required")
        composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("settings_save_location"))
        composeRule.onNodeWithText("Save photo location").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_save_location").assertIsOff()
        composeRule.onNodeWithTag("settings_location_error", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Location permission required").assertIsDisplayed()
        composeRule.onAllNodesWithText("Location permission required").assertCountEquals(1)
        composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("settings_power_off"))
        composeRule.onNodeWithTag("settings_sync_time").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_power_off").assertIsDisplayed()
    }

    @Test fun `generic settings error still renders at the top`() {
        content(error = "Could not read settings")
        composeRule.onNodeWithText("Could not read settings").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_location_error").assertDoesNotExist()
    }

    @Test fun `sync action row triggers callback`() {
        var synced = 0
        content(onSyncTime = { synced += 1 })
        composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("settings_sync_time"))
        composeRule.onNodeWithTag("settings_sync_time").performClick()
        assertEquals(1, synced)
    }

    @Test fun `power off requires confirmation and cancel does nothing`() {
        var powerOffCalls = 0
        content(onPowerOff = { powerOffCalls += 1 })
        composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("settings_power_off"))
        composeRule.onNodeWithTag("settings_power_off").performClick()
        composeRule.onNodeWithText("Power off camera?").assertIsDisplayed()
        composeRule.onNodeWithText("HaCam will disconnect and turn the camera off.").assertIsDisplayed()
        assertEquals(0, powerOffCalls)
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.onNodeWithText("Power off camera?").assertDoesNotExist()
        assertEquals(0, powerOffCalls)
    }

    @Test fun `confirming power off invokes callback once`() {
        var powerOffCalls = 0
        content(onPowerOff = { powerOffCalls += 1 })
        composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("settings_power_off"))
        composeRule.onNodeWithTag("settings_power_off").performClick()
        composeRule.onNodeWithText("Power off").performClick()
        assertEquals(1, powerOffCalls)
        composeRule.onNodeWithText("Power off camera?").assertDoesNotExist()
    }
}
