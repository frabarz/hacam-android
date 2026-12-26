package cl.frabarz.hacam.media

import android.graphics.Bitmap
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhotoSphereTest {
    private val jpeg = byteArrayOf(0xff.toByte(), 0xd8.toByte(), 0xff.toByte(), 0xe0.toByte(), 0x00, 0x02, 0xff.toByte(), 0xd9.toByte())

    @Test fun `tag inserts APP1 after SOI and preserves original bytes`() {
        val tagged = PhotoSphere.tag(jpeg, 5376, 2688)
        assertArrayEquals(byteArrayOf(0xff.toByte(), 0xd8.toByte(), 0xff.toByte(), 0xe1.toByte()), tagged.copyOfRange(0, 4))
        val text = String(tagged, Charsets.ISO_8859_1)
        assertTrue(text.contains("GPano:ProjectionType=\"equirectangular\""))
        assertTrue(text.contains("FullPanoWidthPixels=\"5376\""))
        assertTrue(text.contains("FullPanoHeightPixels=\"2688\""))
        assertArrayEquals(jpeg.copyOfRange(2, jpeg.size), tagged.copyOfRange(tagged.size - (jpeg.size - 2), tagged.size))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `tag rejects non JPEG`() {
        PhotoSphere.tag(byteArrayOf(1, 2, 3), 100, 50)
    }

    @Test fun `combined GPS and panorama metadata both survive`() {
        val bitmap = Bitmap.createBitmap(100, 50, Bitmap.Config.ARGB_8888)
        val out = ByteArrayOutputStream()
        assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out))
        val gps = PhotoMetadata.writeGps(
            out.toByteArray(),
            PhotoLocation(48.8566, 2.3522, altitudeMeters = 35.0),
        )
        val tagged = PhotoSphere.tag(gps, 100, 50)
        val exif = ExifInterface(tagged.inputStream())
        val latLong = requireNotNull(exif.latLong)
        assertEquals(48.8566, latLong[0], 1e-4)
        assertEquals(2.3522, latLong[1], 1e-4)
        assertEquals(35.0, exif.getAltitude(0.0), 1e-4)
        val text = String(tagged, Charsets.ISO_8859_1)
        assertTrue(text.contains("GPano:ProjectionType=\"equirectangular\""))
    }
}
