package cl.frabarz.hacam.video

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class H264Test {
    private val sps = byteArrayOf(0, 0, 0, 1, 0x67, 0x42, 0x00, 0x1f)
    private val pps = byteArrayOf(0, 0, 0, 1, 0x68, 0xce.toByte(), 0x3c, 0x80.toByte())
    private val idr = byteArrayOf(0, 0, 1, 0x65, 0x88.toByte(), 0x84.toByte())

    @Test fun `nalTypes handles three and four byte start codes`() {
        val au = sps + pps + idr
        assertEquals(listOf(7, 8, 5), H264.nalTypes(au))
    }

    @Test fun `isKeyFrame is true for SPS and IDR and false for PPS only`() {
        assertTrue(H264.isKeyFrame(sps))
        assertTrue(H264.isKeyFrame(idr))
        assertFalse(H264.isKeyFrame(pps))
    }

    @Test fun `sps and pps return Annex B units including start codes`() {
        val au = sps + pps + idr
        assertArrayEquals(sps, H264.sps(au))
        assertArrayEquals(pps, H264.pps(au))
    }

    @Test fun `empty or malformed buffers produce empty lists and null parameter sets`() {
        assertTrue(H264.nalTypes(ByteArray(0)).isEmpty())
        assertNull(H264.sps(byteArrayOf(1, 2, 3)))
        assertNull(H264.pps(byteArrayOf(1, 2, 3)))
    }
}
