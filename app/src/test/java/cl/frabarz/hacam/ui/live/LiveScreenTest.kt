package cl.frabarz.hacam.ui.live

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import cl.frabarz.hacam.camera.ThermalStatus
import cl.frabarz.hacam.media.SavedMedia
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
        onConnect: () -> Unit = {},
        onStartLive: () -> Unit = {},
        onCycleResolution: () -> Unit = {},
        onCycleProjection: () -> Unit = {},
        onToggleLeveling: () -> Unit = {},
        onCapturePhoto: () -> Unit = {},
        onToggleRecording: () -> Unit = {},
        onOpenSettings: () -> Unit = {},
        onCycleTimer: () -> Unit = {},
        onCancelCountdown: () -> Unit = {},
        onViewSaved: (SavedMedia) -> Unit = {},
        onDismissMessage: () -> Unit = {},
    ) {
        composeRule.setContent {
            LiveScreen(
                uiState = state,
                onConnect = onConnect,
                onSurfaceReady = {},
                onStartLive = onStartLive,
                onCycleResolution = onCycleResolution,
                onCycleProjection = onCycleProjection,
                onToggleLeveling = onToggleLeveling,
                onCapturePhoto = onCapturePhoto,
                onToggleRecording = onToggleRecording,
                onOpenSettings = onOpenSettings,
                onCycleTimer = onCycleTimer,
                onCancelCountdown = onCancelCountdown,
                onViewSaved = onViewSaved,
                onDismissMessage = onDismissMessage,
                previewContent = {},
            )
        }
    }

    private fun connected(
        isLive: Boolean = true,
        isRecording: Boolean = false,
        recordingSeconds: Int = 0,
        isSavingPhoto: Boolean = false,
        levelEnabled: Boolean = true,
        thermalWarning: Boolean = false,
        timerSeconds: Int = 0,
        countdown: CaptureCountdown? = null,
        photoSequenceIndex: Int = 0,
        photoSequenceTotal: Int = 0,
        message: String? = null,
        lastSaved: SavedMedia? = null,
    ) = LiveUiState(
        connection = LiveConnectionState.CONNECTED,
        isLive = isLive,
        isRecording = isRecording,
        recordingSeconds = recordingSeconds,
        isSavingPhoto = isSavingPhoto,
        levelEnabled = levelEnabled,
        thermalWarning = thermalWarning,
        thermal = if (thermalWarning) ThermalStatus.WARM else ThermalStatus.OK,
        timerSeconds = timerSeconds,
        countdown = countdown,
        photoSequenceIndex = photoSequenceIndex,
        photoSequenceTotal = photoSequenceTotal,
        message = message,
        lastSaved = lastSaved,
    )

    @Test fun `disconnected state shows connect action`() {
        var connects = 0
        content(LiveUiState(connection = LiveConnectionState.DISCONNECTED), onConnect = { connects += 1 })
        composeRule.onNodeWithText("Camera not connected").assertIsDisplayed()
        composeRule.onNodeWithTag(LiveTestTags.CONNECT).performClick()
        assertEquals(1, connects)
    }

    @Test fun `connecting state shows progress`() {
        content(LiveUiState(connection = LiveConnectionState.CONNECTING))
        composeRule.onNodeWithTag(LiveTestTags.PROGRESS).assertIsDisplayed()
    }

    @Test fun `error state shows message and retry`() {
        content(LiveUiState(connection = LiveConnectionState.ERROR, error = "boom"))
        composeRule.onNodeWithTag(LiveTestTags.ERROR).assertIsDisplayed()
        composeRule.onNodeWithTag(LiveTestTags.RETRY).assertIsDisplayed()
    }

    @Test fun `connected idle state shows only the overlay controls and no telemetry`() {
        content(connected())
        composeRule.onNodeWithTag(LiveTestTags.PREVIEW).assertIsDisplayed()
        composeRule.onNodeWithTag(LiveTestTags.SETTINGS).assertIsDisplayed()
        composeRule.onNodeWithTag(LiveTestTags.SHUTTER).assertIsDisplayed()
        composeRule.onNodeWithTag(LiveTestTags.RECORD).assertIsDisplayed()
        composeRule.onNodeWithTag(LiveTestTags.PROJECTION).assertIsDisplayed()
        composeRule.onNodeWithTag(LiveTestTags.RESOLUTION).assertIsDisplayed()
        composeRule.onNodeWithTag(LiveTestTags.LEVEL).assertIsDisplayed()
        composeRule.onNodeWithTag("live_power").assertDoesNotExist()
        composeRule.onNodeWithText("fps", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("VSC010Z", substring = true).assertDoesNotExist()
        composeRule.onNodeWithTag(LiveTestTags.RECORDING_STATUS).assertDoesNotExist()
        composeRule.onNodeWithTag(LiveTestTags.THERMAL_WARNING).assertDoesNotExist()
    }

    @Test fun `adjustment controls and capture dock invoke callbacks`() {
        var res = 0; var proj = 0; var level = 0; var photo = 0; var record = 0; var settings = 0
        content(
            connected(),
            onCycleResolution = { res += 1 },
            onCycleProjection = { proj += 1 },
            onToggleLeveling = { level += 1 },
            onCapturePhoto = { photo += 1 },
            onToggleRecording = { record += 1 },
            onOpenSettings = { settings += 1 },
        )
        composeRule.onNodeWithTag(LiveTestTags.RESOLUTION).performClick()
        composeRule.onNodeWithTag(LiveTestTags.PROJECTION).performClick()
        composeRule.onNodeWithTag(LiveTestTags.LEVEL).performClick()
        composeRule.onNodeWithTag(LiveTestTags.SHUTTER).performClick()
        composeRule.onNodeWithTag(LiveTestTags.RECORD).performClick()
        composeRule.onNodeWithTag(LiveTestTags.SETTINGS).performClick()
        assertEquals(1, res)
        assertEquals(1, proj)
        assertEquals(1, level)
        assertEquals(1, photo)
        assertEquals(1, record)
        assertEquals(1, settings)
    }

    @Test fun `level control exposes selected state`() {
        content(connected(levelEnabled = true))
        composeRule.onNodeWithTag(LiveTestTags.LEVEL).assertIsSelected()
    }

    @Test fun `level control exposes unselected state`() {
        content(connected(levelEnabled = false))
        composeRule.onNodeWithTag(LiveTestTags.LEVEL).assertIsNotSelected()
    }

    @Test fun `recording shows timer and disables capture-conflicting controls`() {
        content(connected(isRecording = true, recordingSeconds = 12))
        composeRule.onNodeWithTag(LiveTestTags.RECORDING_STATUS).assertIsDisplayed()
        composeRule.onNodeWithText("REC 0:12").assertIsDisplayed()
        composeRule.onNodeWithText("Stop 0:12").assertIsDisplayed()
        composeRule.onNodeWithTag(LiveTestTags.RESOLUTION).assertIsNotEnabled()
        composeRule.onNodeWithTag(LiveTestTags.SETTINGS).assertIsNotEnabled()
        composeRule.onNodeWithTag(LiveTestTags.SHUTTER).assertIsNotEnabled()
        composeRule.onNodeWithTag(LiveTestTags.PROJECTION).assertIsEnabled()
        composeRule.onNodeWithTag(LiveTestTags.LEVEL).assertIsEnabled()
        composeRule.onNodeWithTag(LiveTestTags.RECORD).assertIsEnabled()
    }

    @Test fun `saving photo shows progress and disables settings and capture`() {
        content(connected(isSavingPhoto = true))
        composeRule.onNodeWithTag(LiveTestTags.SHUTTER).assertIsNotEnabled()
        composeRule.onNodeWithTag(LiveTestTags.SETTINGS).assertIsNotEnabled()
        composeRule.onNodeWithTag(LiveTestTags.RECORD).assertIsNotEnabled()
        composeRule.onNodeWithTag(LiveTestTags.SHUTTER_PROGRESS).assertIsDisplayed()
    }

    @Test fun `multi-shot saving shows sequence status`() {
        content(connected(isSavingPhoto = true, photoSequenceIndex = 2, photoSequenceTotal = 3))
        composeRule.onNodeWithTag(LiveTestTags.SEQUENCE_STATUS).assertIsDisplayed()
        composeRule.onNodeWithText("Photo 2 of 3").assertIsDisplayed()
    }

    @Test fun `single photo saving shows no sequence status`() {
        content(connected(isSavingPhoto = true, photoSequenceIndex = 1, photoSequenceTotal = 1))
        composeRule.onNodeWithTag(LiveTestTags.SEQUENCE_STATUS).assertDoesNotExist()
    }

    @Test fun `thermal warning appears only when active`() {
        content(connected(thermalWarning = true))
        composeRule.onNodeWithTag(LiveTestTags.THERMAL_WARNING).assertIsDisplayed()
        composeRule.onNodeWithText("Camera is warm").assertIsDisplayed()
    }

    @Test fun `retry live appears when stream is not live and invokes callback`() {
        var retries = 0
        var state by mutableStateOf(connected())
        composeRule.setContent {
            LiveScreen(
                uiState = state,
                onConnect = {},
                onStartLive = { retries += 1 },
                previewContent = {},
            )
        }
        composeRule.runOnIdle { state = state.copy(isLive = false) }
        composeRule.onNodeWithTag(LiveTestTags.RETRY_LIVE).performClick()
        assertEquals(1, retries)
    }

    @Test fun `bottom scrim goes from transparent at top to dark at bottom`() {
        val stops = bottomScrimStops()
        assertEquals(Color.Transparent, stops.first().color)
        assertEquals(Color(0xEB02050A), stops.last().color)
        assertEquals(stops.map { it.position }.sorted(), stops.map { it.position })
        stops.zipWithNext().forEach { (a, b) -> org.junit.Assert.assertTrue(a.color.alpha <= b.color.alpha) }
    }

    @Test fun `saving keeps the shutter disc behind the progress indicator`() {
        content(connected(isSavingPhoto = true))
        composeRule.onNodeWithTag(LiveTestTags.SHUTTER_DISC, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag(LiveTestTags.SHUTTER_PROGRESS).assertIsDisplayed()
    }

    @Test fun `idle screen shows timer off and invokes cycle callback`() {
        var cycles = 0
        content(connected(), onCycleTimer = { cycles += 1 })
        composeRule.onNodeWithTag(LiveTestTags.TIMER).assertIsDisplayed()
        composeRule.onNodeWithText("Timer off").assertIsDisplayed()
        composeRule.onNodeWithTag(LiveTestTags.TIMER).assertIsNotSelected()
        composeRule.onNodeWithTag(LiveTestTags.TIMER).performClick()
        assertEquals(1, cycles)
    }

    @Test fun `timer state shows selected label and zero is unselected`() {
        var state by mutableStateOf(connected(timerSeconds = 0))
        composeRule.setContent {
            LiveScreen(
                uiState = state,
                onConnect = {},
                previewContent = {},
            )
        }
        composeRule.onNodeWithTag(LiveTestTags.TIMER).assertIsNotSelected()
        composeRule.onNodeWithText("Timer off").assertIsDisplayed()
        composeRule.runOnIdle { state = state.copy(timerSeconds = 10) }
        composeRule.onNodeWithTag(LiveTestTags.TIMER).assertIsSelected()
        composeRule.onNodeWithText("Timer 10s").assertIsDisplayed()
    }

    @Test fun `countdown shows numeral and cancel and disables capture-conflicting controls`() {
        var cancels = 0
        content(
            connected(countdown = CaptureCountdown(CaptureTarget.PHOTO, 7, 10)),
            onCancelCountdown = { cancels += 1 },
        )
        composeRule.onNodeWithTag(LiveTestTags.COUNTDOWN).assertIsDisplayed()
        composeRule.onNodeWithText("7").assertIsDisplayed()
        composeRule.onNodeWithTag(LiveTestTags.COUNTDOWN_CANCEL).performClick()
        assertEquals(1, cancels)
        composeRule.onNodeWithTag(LiveTestTags.SHUTTER).assertIsNotEnabled()
        composeRule.onNodeWithTag(LiveTestTags.RECORD).assertIsNotEnabled()
        composeRule.onNodeWithTag(LiveTestTags.SETTINGS).assertIsNotEnabled()
        composeRule.onNodeWithTag(LiveTestTags.RESOLUTION).assertIsNotEnabled()
        composeRule.onNodeWithTag(LiveTestTags.TIMER).assertIsNotEnabled()
        composeRule.onNodeWithTag(LiveTestTags.PROJECTION).assertIsEnabled()
        composeRule.onNodeWithTag(LiveTestTags.LEVEL).assertIsEnabled()
    }

    private val savedPhoto = SavedMedia(
        name = "HaCam_photo.jpg",
        uri = Uri.parse("content://hacam/test.jpg"),
        mimeType = "image/jpeg",
    )

    @Test fun `saved notice shows banner and view action without dismiss`() {
        var viewed: SavedMedia? = null
        content(
            connected(message = "Saved HaCam_photo.jpg", lastSaved = savedPhoto),
            onViewSaved = { viewed = it },
        )
        composeRule.onNodeWithTag(LiveTestTags.SAVED_BANNER).assertIsDisplayed()
        composeRule.onNodeWithText("Saved HaCam_photo.jpg").assertIsDisplayed()
        composeRule.onNodeWithTag(LiveTestTags.VIEW_SAVED).assertIsDisplayed().performClick()
        assertEquals(savedPhoto, viewed)
        composeRule.onNodeWithTag(LiveTestTags.DISMISS_MESSAGE).assertDoesNotExist()
    }

    @Test fun `error notice shows banner and dismiss action without view`() {
        var dismisses = 0
        content(
            connected(message = "Could not save photo", lastSaved = null),
            onDismissMessage = { dismisses += 1 },
        )
        composeRule.onNodeWithTag(LiveTestTags.SAVED_BANNER).assertIsDisplayed()
        composeRule.onNodeWithText("Could not save photo").assertIsDisplayed()
        composeRule.onNodeWithTag(LiveTestTags.DISMISS_MESSAGE).assertIsDisplayed().performClick()
        assertEquals(1, dismisses)
        composeRule.onNodeWithTag(LiveTestTags.VIEW_SAVED).assertDoesNotExist()
    }

    @Test fun `view saved is disabled while recording`() {
        content(
            connected(
                isRecording = true,
                recordingSeconds = 1,
                message = "Saved HaCam_photo.jpg",
                lastSaved = savedPhoto,
            ),
        )
        composeRule.onNodeWithTag(LiveTestTags.VIEW_SAVED).assertIsNotEnabled()
    }

    @Test fun `view saved is disabled while saving photo`() {
        content(
            connected(
                isSavingPhoto = true,
                message = "Saved HaCam_photo.jpg",
                lastSaved = savedPhoto,
            ),
        )
        composeRule.onNodeWithTag(LiveTestTags.VIEW_SAVED).assertIsNotEnabled()
    }

    @Test fun `notice banner does not render without a message`() {
        content(connected(message = null, lastSaved = null))
        composeRule.onNodeWithTag(LiveTestTags.SAVED_BANNER).assertDoesNotExist()
        composeRule.onNodeWithTag(LiveTestTags.VIEW_SAVED).assertDoesNotExist()
        composeRule.onNodeWithTag(LiveTestTags.DISMISS_MESSAGE).assertDoesNotExist()
    }
}
