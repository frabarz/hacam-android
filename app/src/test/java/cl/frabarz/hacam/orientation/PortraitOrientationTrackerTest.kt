package cl.frabarz.hacam.orientation

import android.content.pm.ActivityInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class PortraitOrientationTrackerTest {
    private val tracker = PortraitOrientationTracker()

    @Test fun `starts in normal portrait`() {
        assertEquals(PortraitOrientation.NORMAL, tracker.orientation)
    }

    @Test fun `upright phone is normal portrait`() {
        assertEquals(PortraitOrientation.NORMAL, tracker.update(0f, 9.81f, 0f))
    }

    @Test fun `upside down phone is reverse portrait`() {
        tracker.update(0f, 9.81f, 0f)
        assertEquals(PortraitOrientation.REVERSE, tracker.update(0f, -9.81f, 0f))
    }

    @Test fun `starts upside down as reverse portrait`() {
        assertEquals(PortraitOrientation.REVERSE, tracker.update(0f, -9.81f, 0f))
    }

    @Test fun `lying flat keeps the last orientation`() {
        tracker.update(0f, -9.81f, 0f)
        assertEquals(PortraitOrientation.REVERSE, tracker.update(0f, 0f, 9.81f))
        assertEquals(PortraitOrientation.REVERSE, tracker.update(0f, 0f, -9.81f))
    }

    @Test fun `sideways tilt keeps the last orientation`() {
        assertEquals(PortraitOrientation.NORMAL, tracker.update(9.81f, 0f, 0f))
        tracker.update(0f, -9.81f, 0f)
        assertEquals(PortraitOrientation.REVERSE, tracker.update(-9.81f, 0f, 0f))
    }

    @Test fun `small tilt does not flip from reverse`() {
        tracker.update(0f, -9.81f, 0f)
        assertEquals(PortraitOrientation.REVERSE, tracker.update(0f, 4f, 8.5f))
        assertEquals(PortraitOrientation.NORMAL, tracker.update(0f, 6f, 7.7f))
    }

    @Test fun `weak and non-finite readings are ignored`() {
        tracker.update(0f, -9.81f, 0f)
        assertEquals(PortraitOrientation.REVERSE, tracker.update(0f, 0.1f, 0f))
        assertEquals(PortraitOrientation.REVERSE, tracker.update(Float.NaN, -9.81f, 0f))
        assertEquals(PortraitOrientation.REVERSE, tracker.update(0f, Float.POSITIVE_INFINITY, 0f))
    }

    @Test fun `orientation maps to fixed requested orientation`() {
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
            PortraitOrientation.NORMAL.requestedOrientation(),
        )
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT,
            PortraitOrientation.REVERSE.requestedOrientation(),
        )
    }
}
