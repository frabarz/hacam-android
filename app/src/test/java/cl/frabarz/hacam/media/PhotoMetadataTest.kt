package cl.frabarz.hacam.media

import android.graphics.Bitmap
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.util.Locale
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhotoMetadataTest {
    private fun jpeg(width: Int = 8, height: Int = 8): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val out = ByteArrayOutputStream()
        assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out))
        return out.toByteArray()
    }

    @Test fun `writeGps stores coordinates altitude direction and time`() {
        val result = PhotoMetadata.writeGps(
            jpeg(),
            PhotoLocation(
                latitude = 48.8566,
                longitude = 2.3522,
                altitudeMeters = 35.0,
                bearingDegrees = 123.5f,
                timestampMillis = 0L,
            ),
        )
        val exif = ExifInterface(result.inputStream())
        val latLong = requireNotNull(exif.latLong)
        assertEquals(48.8566, latLong[0], 1e-4)
        assertEquals(2.3522, latLong[1], 1e-4)
        assertEquals(35.0, exif.getAltitude(0.0), 1e-4)
        val direction = exif.getAttributeDouble(ExifInterface.TAG_GPS_IMG_DIRECTION, 0.0)
        assertEquals(123.5, direction, 1e-4)
        assertEquals("123.50", String.format(Locale.US, "%.2f", direction))
        assertEquals("T", exif.getAttribute(ExifInterface.TAG_GPS_IMG_DIRECTION_REF))
        assertEquals("1970:01:01", exif.getAttribute(ExifInterface.TAG_GPS_DATESTAMP))
        assertEquals("00:00:00", exif.getAttribute(ExifInterface.TAG_GPS_TIMESTAMP))
    }

    @Test fun `null optional fields leave tags absent`() {
        val result = PhotoMetadata.writeGps(jpeg(), PhotoLocation(48.8566, 2.3522))
        val exif = ExifInterface(result.inputStream())
        val latLong = requireNotNull(exif.latLong)
        assertEquals(48.8566, latLong[0], 1e-4)
        assertEquals(2.3522, latLong[1], 1e-4)
        assertNull(exif.getAttribute(ExifInterface.TAG_GPS_ALTITUDE))
        assertNull(exif.getAttribute(ExifInterface.TAG_GPS_IMG_DIRECTION))
        assertNull(exif.getAttribute(ExifInterface.TAG_GPS_IMG_DIRECTION_REF))
        assertNull(exif.getAttribute(ExifInterface.TAG_GPS_DATESTAMP))
        assertNull(exif.getAttribute(ExifInterface.TAG_GPS_TIMESTAMP))
    }

    @Test fun `non JPEG input is returned unchanged`() {
        val bytes = byteArrayOf(1, 2, 3, 4)
        assertArrayEquals(bytes, PhotoMetadata.writeGps(bytes, PhotoLocation(1.0, 2.0)))
    }

    @Test fun `malformed JPEG-like input is returned unchanged`() {
        val bytes = byteArrayOf(0xff.toByte(), 0xd8.toByte(), 0xff.toByte(), 0xe1.toByte(), 0x00, 0x10, 0x45)
        assertArrayEquals(bytes, PhotoMetadata.writeGps(bytes, PhotoLocation(1.0, 2.0)))
    }
}
