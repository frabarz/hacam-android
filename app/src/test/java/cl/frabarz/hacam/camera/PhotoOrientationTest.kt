package cl.frabarz.hacam.camera

import org.junit.Assert.assertEquals
import org.junit.Test

class PhotoOrientationTest {
    @Test fun `orientation maps display rotation`() {
        assertEquals(PhotoOrientation.Deg0, PhotoOrientation.fromDisplayRotation(0))
        assertEquals(PhotoOrientation.Deg90, PhotoOrientation.fromDisplayRotation(1))
        assertEquals(PhotoOrientation.Deg180, PhotoOrientation.fromDisplayRotation(2))
        assertEquals(PhotoOrientation.Deg270, PhotoOrientation.fromDisplayRotation(3))
    }

    @Test fun `orientation codes match camera protocol`() {
        assertEquals(2, PhotoOrientation.Deg0.code)
        assertEquals(3, PhotoOrientation.Deg90.code)
        assertEquals(0, PhotoOrientation.Deg180.code)
        assertEquals(1, PhotoOrientation.Deg270.code)
    }
}
