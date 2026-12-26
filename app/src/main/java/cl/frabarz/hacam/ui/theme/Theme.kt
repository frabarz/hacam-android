package cl.frabarz.hacam.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val HaCamDarkColors = darkColorScheme(
    primary = HaCamPrimary,
    onPrimary = HaCamOnPrimary,
    secondary = HaCamOnSurfaceVariant,
    onSecondary = HaCamBackground,
    background = HaCamBackground,
    onBackground = HaCamOnSurface,
    surface = HaCamSurface,
    onSurface = HaCamOnSurface,
    surfaceVariant = HaCamSurfaceVariant,
    onSurfaceVariant = HaCamOnSurfaceVariant,
    error = HaCamError,
    onError = Color.White,
    outline = HaCamOutline,
    tertiary = HaCamWarning,
)

@Composable
fun HaCamTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = HaCamDarkColors,
        typography = HaCamTypography,
        content = content,
    )
}
