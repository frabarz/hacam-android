package cl.frabarz.hacam.ui.live

import android.view.Surface
import cl.frabarz.hacam.video.FrameSink

class FakeFrameSink : FrameSink {
    val configurations = mutableListOf<Pair<Int, Int>>()
    val frames = mutableListOf<ByteArray>()
    var closes = 0

    override fun configure(surface: Surface?, width: Int, height: Int) {
        configurations += width to height
    }

    override fun feed(accessUnit: ByteArray) {
        frames += accessUnit
    }

    override fun close() {
        closes += 1
    }
}
