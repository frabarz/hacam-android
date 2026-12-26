package cl.frabarz.hacam.prefs

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CapturePreferencesTest {

    @Test
    fun `in-memory defaults to one photo and no location`() {
        val prefs = InMemoryCapturePreferences()
        assertEquals(1, prefs.photosPerShutter.value)
        assertFalse(prefs.saveLocation.value)
    }

    @Test
    fun `set updates flows and normalizes invalid photo counts`() {
        val prefs = InMemoryCapturePreferences()
        prefs.setPhotosPerShutter(3)
        prefs.setSaveLocation(true)
        assertEquals(3, prefs.photosPerShutter.value)
        assertTrue(prefs.saveLocation.value)

        prefs.setPhotosPerShutter(2)
        assertEquals(1, prefs.photosPerShutter.value)

        prefs.setPhotosPerShutter(3)
        prefs.setPhotosPerShutter(0)
        assertEquals(1, prefs.photosPerShutter.value)
    }

    @Test
    fun `shared preferences persist across instances`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("capture_prefs", Context.MODE_PRIVATE).edit().clear().commit()

        val prefs = SharedCapturePreferences(context)
        prefs.setPhotosPerShutter(3)
        prefs.setSaveLocation(true)

        val reloaded = SharedCapturePreferences(context)
        assertEquals(3, reloaded.photosPerShutter.value)
        assertTrue(reloaded.saveLocation.value)
    }

    @Test
    fun `shared preferences normalize invalid persisted photo counts`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("capture_prefs", Context.MODE_PRIVATE).edit()
            .putInt("photos_per_shutter", 2)
            .putBoolean("save_location", true)
            .commit()

        val prefs = SharedCapturePreferences(context)
        assertEquals(1, prefs.photosPerShutter.value)
        assertTrue(prefs.saveLocation.value)
    }
}
