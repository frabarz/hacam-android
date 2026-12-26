package cl.frabarz.hacam.media

import java.time.Instant
import java.util.Date
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GalleryTest {
    private lateinit var originalTimeZone: TimeZone

    @Before fun useUtc() {
        originalTimeZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }

    @After fun restoreTimeZone() {
        TimeZone.setDefault(originalTimeZone)
    }

    @Test fun `photos use IMG date time with milliseconds`() {
        val time = Date.from(Instant.parse("2026-12-26T18:30:45.123Z"))
        assertEquals("IMG_20261226_183045_123.jpg", Gallery.photoFileName(time))
    }

    @Test fun `videos use VID date time`() {
        val time = Date.from(Instant.parse("2026-12-26T18:30:45.123Z"))
        assertEquals("VID_20261226_183045.mp4", Gallery.videoFileName(time))
    }

    @Test fun `media is saved under DCIM HaCam`() {
        assertEquals("DCIM/HaCam", Gallery.relativePath())
    }
}
