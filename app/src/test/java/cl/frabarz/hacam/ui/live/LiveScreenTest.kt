package cl.frabarz.hacam.ui.live

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import cl.frabarz.hacam.camera.CameraInfo
import cl.frabarz.hacam.gl.Projection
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
class LiveScreenTest {
    @get:Rule val composeRule = createComposeRule()

    private fun content(
        state: LiveUiState,
        onCycleProjection: () -> Unit = {},
    ) {
        composeRule.setContent {
            LiveScreen(
                uiState = state,
                onConnect = {},
                onDisconnect = {},
                onCycleProjection = onCycleProjection,
                previewContent = {},
            )
        }
    }

    @Test fun `disconnected state shows connect action`() {
        content(LiveUiState(connection = LiveConnectionState.DISCONNECTED))
        composeRule.onNodeWithText("Camera not connected").assertIsDisplayed()
        composeRule.onNodeWithTag(LiveTestTags.CONNECT).assertIsDisplayed()
    }

    @Test fun `connecting state shows progress`() {
        content(LiveUiState(connection = LiveConnectionState.CONNECTING))
        composeRule.onNodeWithTag(LiveTestTags.PROGRESS).assertIsDisplayed()
    }

    @Test fun `connected state shows preview and controls`() {
        content(
            LiveUiState(
                connection = LiveConnectionState.CONNECTED,
                cameraInfo = CameraInfo("ABILITY", "v1", "v2"),
            )
        )
        composeRule.onNodeWithTag(LiveTestTags.PREVIEW).assertIsDisplayed()
        composeRule.onNodeWithTag(LiveTestTags.POWER).assertIsDisplayed()
        composeRule.onNodeWithTag(LiveTestTags.SHUTTER).assertIsDisplayed()
        composeRule.onNodeWithTag(LiveTestTags.RECORD).assertIsDisplayed()
        composeRule.onNodeWithTag(LiveTestTags.RESOLUTION).assertIsDisplayed()
        composeRule.onNodeWithTag(LiveTestTags.PROJECTION).assertIsDisplayed()
        composeRule.onNodeWithTag(LiveTestTags.LEVEL).assertIsDisplayed()
        composeRule.onNodeWithTag(LiveTestTags.SETTINGS).assertIsDisplayed()
    }

    @Test fun `projection button shows current mode and invokes callback`() {
        var changes = 0
        content(
            LiveUiState(connection = LiveConnectionState.CONNECTED, projection = Projection.LITTLE_PLANET),
            onCycleProjection = { changes += 1 },
        )
        composeRule.onNodeWithText(Projection.LITTLE_PLANET.label).assertIsDisplayed()
        composeRule.onNodeWithTag(LiveTestTags.PROJECTION).performClick()
        assertEquals(1, changes)
    }

    @Test fun `error state shows message and retry`() {
        content(LiveUiState(connection = LiveConnectionState.ERROR, error = "boom"))
        composeRule.onNodeWithTag(LiveTestTags.ERROR).assertIsDisplayed()
        composeRule.onNodeWithTag(LiveTestTags.RETRY).assertIsDisplayed()
    }

    @Test fun `connected state shows thermal warning when hot`() {
        content(
            LiveUiState(
                connection = LiveConnectionState.CONNECTED,
                thermal = cl.frabarz.hacam.camera.ThermalStatus.HOT,
                thermalWarning = true,
            )
        )
        composeRule.onNodeWithTag(LiveTestTags.THERMAL_WARNING).assertIsDisplayed()
    }
}
