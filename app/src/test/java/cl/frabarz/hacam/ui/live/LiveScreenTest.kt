package cl.frabarz.hacam.ui.live

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import cl.frabarz.hacam.camera.CameraInfo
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

    @Test fun `disconnected state shows connect action`() {
        composeRule.setContent {
            LiveScreen(
                uiState = LiveUiState(connection = LiveConnectionState.DISCONNECTED),
                onConnect = {}, onDisconnect = {},
            )
        }
        composeRule.onNodeWithText("Camera not connected").assertIsDisplayed()
        composeRule.onNodeWithTag(LiveTestTags.CONNECT).assertIsDisplayed()
    }

    @Test fun `connecting state shows progress`() {
        composeRule.setContent {
            LiveScreen(LiveUiState(connection = LiveConnectionState.CONNECTING), {}, {})
        }
        composeRule.onNodeWithTag(LiveTestTags.PROGRESS).assertIsDisplayed()
    }

    @Test fun `connected state shows preview and controls`() {
        composeRule.setContent {
            LiveScreen(
                LiveUiState(
                    connection = LiveConnectionState.CONNECTED,
                    cameraInfo = CameraInfo("ABILITY", "v1", "v2"),
                ),
                {}, {},
            )
        }
        composeRule.onNodeWithTag(LiveTestTags.PREVIEW).assertIsDisplayed()
        composeRule.onNodeWithTag(LiveTestTags.POWER).assertIsDisplayed()
    }

    @Test fun `error state shows message and retry`() {
        composeRule.setContent {
            LiveScreen(LiveUiState(connection = LiveConnectionState.ERROR, error = "boom"), {}, {})
        }
        composeRule.onNodeWithTag(LiveTestTags.ERROR).assertIsDisplayed()
        composeRule.onNodeWithTag(LiveTestTags.RETRY).assertIsDisplayed()
    }
}
