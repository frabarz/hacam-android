package cl.frabarz.hacam.video

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class RecordingGateTest {
    private val sps = byteArrayOf(0, 0, 0, 1, 0x67, 0x42, 0x00, 0x1f)
    private val pps = byteArrayOf(0, 0, 0, 1, 0x68, 0xce.toByte(), 0x3c, 0x80.toByte())
    private val idr = byteArrayOf(0, 0, 0, 1, 0x65, 0x88.toByte(), 0x84.toByte(), 0x00)
    private val p = byteArrayOf(0, 0, 0, 1, 0x41, 0x9a.toByte(), 0x22, 0x11)

    @Test fun `drops frames until SPS PPS and IDR arrive`() {
        val gate = RecordingGate()
        assertNull(gate.offer(p))
        assertNull(gate.offer(pps + idr))
        assertNull(gate.offer(sps))
        val sample = gate.offer(pps + idr)
        assertNotNull(sample)
        assertArrayEquals(sps, sample!!.sps)
        assertArrayEquals(pps, sample.pps)
        assertArrayEquals(pps + idr, sample.accessUnit)
    }

    @Test fun `combined SPS PPS IDR frame starts immediately`() {
        val gate = RecordingGate()
        val sample = gate.offer(sps + pps + idr)
        assertNotNull(sample)
        assertArrayEquals(sps, sample!!.sps)
        assertArrayEquals(pps, sample.pps)
        assertArrayEquals(sps + pps + idr, sample.accessUnit)
    }

    @Test fun `subsequent P frames pass through with cached parameter sets`() {
        val gate = RecordingGate()
        gate.offer(sps + pps + idr)
        val sample = gate.offer(p)
        assertNotNull(sample)
        assertFalse(sample!!.isKeyFrame)
        assertArrayEquals(p, sample.accessUnit)
        assertArrayEquals(sps, sample.sps)
    }

    @Test fun `reset clears started state and parameter sets`() {
        val gate = RecordingGate()
        gate.offer(sps + pps + idr)
        gate.reset()
        assertNull(gate.offer(p))
        assertNull(gate.offer(pps + idr))
    }
}
