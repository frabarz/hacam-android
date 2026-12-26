package cl.frabarz.hacam.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createComposeRule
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
class ThemeTest {
    @get:Rule val composeRule = createComposeRule()

    @Test fun `theme uses dark camera background and surface tokens`() {
        var background: Color? = null
        var surface: Color? = null
        composeRule.setContent {
            HaCamTheme {
                background = MaterialTheme.colorScheme.background
                surface = MaterialTheme.colorScheme.surface
            }
        }
        assertEquals(Color(0xFF090B10), background)
        assertEquals(Color(0xFF11151F), surface)
    }
}
