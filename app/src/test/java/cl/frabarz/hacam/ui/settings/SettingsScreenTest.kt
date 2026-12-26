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

    @Test fun `loaded state shows all setting rows`() {
        composeRule.setContent {
            SettingsScreen(
                uiState = SettingsUiState(isLoading = false, settings = CameraSettings()),
                onSettingChange = { _, _ -> }, onSyncTime = {}, onBack = {},
            )
        }
        composeRule.onNodeWithTag("settings_photo_resolution").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_video_resolution").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_sync_time").assertIsDisplayed()
    }

    @Test fun `selecting option triggers callback`() {
        var changed: Pair<CameraSetting, Int>? = null
        composeRule.setContent {
            SettingsScreen(
                uiState = SettingsUiState(isLoading = false, settings = CameraSettings()),
                onSettingChange = { setting, value -> changed = setting to value },
                onSyncTime = {}, onBack = {},
            )
        }
        composeRule.onNodeWithTag("settings_photo_resolution").performClick()
        composeRule.onNodeWithText("5376x2688").performClick()
        assertEquals(CameraSetting.PHOTO_RESOLUTION to 3, changed)
    }

    @Test fun `sync button triggers callback`() {
        var synced = 0
        composeRule.setContent {
            SettingsScreen(
                uiState = SettingsUiState(isLoading = false, settings = CameraSettings()),
                onSettingChange = { _, _ -> }, onSyncTime = { synced += 1 }, onBack = {},
            )
        }
        composeRule.onNodeWithTag("settings_sync_time").performClick()
        assertEquals(1, synced)
    }
}
