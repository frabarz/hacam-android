package cl.frabarz.hacam.video

data class GatedSample(
    val accessUnit: ByteArray,
    val isKeyFrame: Boolean,
    val sps: ByteArray?,
    val pps: ByteArray?,
)

/** Drops leading non-key frames until SPS/PPS and an IDR are available. */
class RecordingGate {
    private var started = false
    private var sps: ByteArray? = null
    private var pps: ByteArray? = null

    fun offer(accessUnit: ByteArray): GatedSample? {
        H264.sps(accessUnit)?.let { sps = it }
        H264.pps(accessUnit)?.let { pps = it }
        val isIdr = H264.nalTypes(accessUnit).contains(NAL_IDR)
        if (!started) {
            if (sps == null || pps == null || !isIdr) return null
            started = true
        }
        return GatedSample(accessUnit, isIdr, sps, pps)
    }

    fun reset() {
        started = false
        sps = null
        pps = null
    }

    private companion object {
        const val NAL_IDR = 5
    }
}
