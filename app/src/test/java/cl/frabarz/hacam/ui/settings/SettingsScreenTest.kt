package cl.frabarz.hacam.ui.settings

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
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
    @get:Rule val composeRule = createComposeRule()

    private fun content(
        settings: CameraSettings = CameraSettings(),
        onSettingChange: (CameraSetting, Int) -> Unit = { _, _ -> },
        onSyncTime: () -> Unit = {},
        onPowerOff: () -> Unit = {},
    ) {
        composeRule.setContent {
            SettingsScreen(
                uiState = SettingsUiState(isLoading = false, settings = settings),
                onSettingChange = onSettingChange,
                onSyncTime = onSyncTime,
                onPowerOff = onPowerOff,
                onBack = {},
            )
        }
    }

    @Test fun `loaded state shows radio groups for short lists and bottom actions`() {
        content()
        composeRule.onNodeWithTag("settings_photo_resolution_4").assertIsDisplayed().assertIsSelected()
        composeRule.onNodeWithTag("settings_video_resolution_10").assertIsDisplayed().assertIsSelected()
        composeRule.onNodeWithTag("settings_sync_time").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_power_off").assertIsDisplayed()
    }

    @Test fun `selecting a radio option triggers callback`() {
        var changed: Pair<CameraSetting, Int>? = null
        content(onSettingChange = { setting, value -> changed = setting to value })
        composeRule.onNodeWithTag("settings_photo_resolution_3").performClick()
        assertEquals(CameraSetting.PHOTO_RESOLUTION to 3, changed)
        composeRule.onNodeWithTag("settings_photo_resolution").assertDoesNotExist()
    }

    @Test fun `all non-EV settings expose radio options instead of a dropdown`() {
        content()
        for (setting in CameraSetting.entries.filter { it != CameraSetting.EV }) {
            val tag = "settings_${setting.name.lowercase()}_" + optionValue(setting)
            composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag(tag))
            composeRule.onNodeWithTag(tag).assertIsDisplayed()
        }
    }

    private fun optionValue(setting: CameraSetting): Int = when (setting) {
        CameraSetting.PHOTO_RESOLUTION -> 3
        CameraSetting.VIDEO_RESOLUTION -> 9
        CameraSetting.WHITE_BALANCE -> 4
        CameraSetting.FILTER -> 8
        CameraSetting.BITRATE -> 16
        CameraSetting.LOGO -> 1
        CameraSetting.EV -> 0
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
