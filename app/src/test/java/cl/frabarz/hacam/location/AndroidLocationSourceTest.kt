package cl.frabarz.hacam.location

import android.content.Context
import android.location.LocationManager
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AndroidLocationSourceTest {

    @Test
    fun `fine and coarse permissions with gps and network enabled use both providers`() {
        assertEquals(
            listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER),
            locationProviderCandidates(
                fineGranted = true,
                coarseGranted = true,
                gpsEnabled = true,
                networkEnabled = true,
            ),
        )
    }

    @Test
    fun `coarse only permission skips gps and uses network`() {
        assertEquals(
            listOf(LocationManager.NETWORK_PROVIDER),
            locationProviderCandidates(
                fineGranted = false,
                coarseGranted = true,
                gpsEnabled = true,
                networkEnabled = true,
            ),
        )
    }

    @Test
    fun `no location permission returns no candidates`() {
        assertEquals(
            emptyList<String>(),
            locationProviderCandidates(
                fineGranted = false,
                coarseGranted = false,
                gpsEnabled = true,
                networkEnabled = true,
            ),
        )
    }

    @Test
    fun `no enabled providers returns no candidates`() {
        assertEquals(
            emptyList<String>(),
            locationProviderCandidates(
                fineGranted = true,
                coarseGranted = true,
                gpsEnabled = false,
                networkEnabled = false,
            ),
        )
    }

    @Test
    fun `currentLocation returns null when location permission is denied`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertNull(AndroidLocationSource(context).currentLocation())
    }
}
