package cl.frabarz.hacam.video

/** Aligns audio PTS to the first gated video frame, which defines timeline zero. */
class AvTimeline {
    private var latestAudioPtsUs = 0L
    private var originUs: Long? = null

    fun onAudio(ptsUs: Long) {
        latestAudioPtsUs = ptsUs
    }

    fun startVideo() {
        if (originUs == null) originUs = latestAudioPtsUs
    }

    fun audioPts(ptsUs: Long): Long? {
        val origin = originUs ?: return null
        val adjusted = ptsUs - origin
        return if (adjusted >= 0) adjusted else null
    }
}
