package cl.frabarz.hacam.media

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
