package cl.frabarz.hacam.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AvTimelineTest {
    @Test fun `video origin is audio clock at first gated frame`() {
        val timeline = AvTimeline()
        timeline.onAudio(0)
        timeline.onAudio(40_000)
        assertNull(timeline.audioPts(40_000))
        timeline.startVideo()
        assertNull(timeline.audioPts(0))
        assertNull(timeline.audioPts(20_000))
        assertEquals(0L, timeline.audioPts(40_000))
        assertEquals(33_000L, timeline.audioPts(73_000))
    }

    @Test fun `later startVideo calls keep the first origin`() {
        val timeline = AvTimeline()
        timeline.onAudio(10_000)
        timeline.startVideo()
        timeline.onAudio(90_000)
        timeline.startVideo()
        assertEquals(80_000L, timeline.audioPts(90_000))
    }
}
