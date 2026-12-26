package cl.frabarz.hacam.video

import android.view.Surface

/** Destination for decoded preview frames. */
interface FrameSink {
    fun configure(surface: Surface?, width: Int, height: Int)
    fun feed(accessUnit: ByteArray)
    fun close()
}
