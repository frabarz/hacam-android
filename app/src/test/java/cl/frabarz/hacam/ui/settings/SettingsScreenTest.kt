package cl.frabarz.hacam.ui.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
    @get:Rule val composeRule = createComposeRule()

    private fun content(
        onSettingChange: (CameraSetting, Int) -> Unit = { _, _ -> },
        onSyncTime: () -> Unit = {},
        onPowerOff: () -> Unit = {},
    ) {
        composeRule.setContent {
            SettingsScreen(
                uiState = SettingsUiState(isLoading = false, settings = CameraSettings()),
                onSettingChange = onSettingChange,
                onSyncTime = onSyncTime,
                onPowerOff = onPowerOff,
                onBack = {},
            )
        }
    }

    @Test fun `loaded state shows all setting rows and bottom actions`() {
        content()
        composeRule.onNodeWithTag("settings_photo_resolution").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_video_resolution").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_sync_time").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_power_off").assertIsDisplayed()
    }

    @Test fun `selecting option triggers callback`() {
        var changed: Pair<CameraSetting, Int>? = null
        content(onSettingChange = { setting, value -> changed = setting to value })
        composeRule.onNodeWithTag("settings_photo_resolution").performClick()
        composeRule.onNodeWithText("5376x2688").performClick()
        assertEquals(CameraSetting.PHOTO_RESOLUTION to 3, changed)
    }

    @Test fun `sync button triggers callback`() {
        var synced = 0
        content(onSyncTime = { synced += 1 })
        composeRule.onNodeWithTag("settings_sync_time").performClick()
        assertEquals(1, synced)
    }

    @Test fun `power off requires confirmation and cancel does nothing`() {
        var powerOffCalls = 0
        content(onPowerOff = { powerOffCalls += 1 })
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
        composeRule.onNodeWithTag("settings_power_off").performClick()
        composeRule.onNodeWithText("Power off").performClick()
        assertEquals(1, powerOffCalls)
        composeRule.onNodeWithText("Power off camera?").assertDoesNotExist()
    }
}
