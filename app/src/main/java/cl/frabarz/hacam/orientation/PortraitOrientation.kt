package cl.frabarz.hacam.orientation

import android.content.pm.ActivityInfo
import kotlin.math.abs
import kotlin.math.sqrt

enum class PortraitOrientation {
    NORMAL,
    REVERSE;

    fun requestedOrientation(): Int = when (this) {
        NORMAL -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        REVERSE -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT
    }
}

/**
 * Chooses between normal and reverse portrait from gravity in device coordinates.
 *
 * Phone upright with the camera below reads +Y; flipped with the camera above
 * reads -Y (see [cl.frabarz.hacam.gl.Level]). Sideways or flat readings keep
 * the current orientation, and a middle deadband prevents jitter.
 */
class PortraitOrientationTracker(
    private val enterFraction: Float = 0.5f,
) {
    var orientation: PortraitOrientation = PortraitOrientation.NORMAL
        private set

    fun update(x: Float, y: Float, z: Float): PortraitOrientation {
        if (!x.isFinite() || !y.isFinite() || !z.isFinite()) return orientation
        val norm = sqrt(x * x + y * y + z * z)
        if (norm < MIN_GRAVITY) return orientation
        val nx = x / norm
        val ny = y / norm
        if (abs(ny) < enterFraction || abs(ny) < abs(nx)) return orientation
        orientation = if (ny > 0f) PortraitOrientation.NORMAL else PortraitOrientation.REVERSE
        return orientation
    }

    private companion object {
        const val MIN_GRAVITY = 1f
    }
}
