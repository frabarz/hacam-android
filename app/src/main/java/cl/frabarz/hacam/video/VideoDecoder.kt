package cl.frabarz.hacam.video

import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Build
import android.view.Surface

/** Hardware H.264 decoder rendering into [Surface]; waits for a keyframe and drops when behind. */
class VideoDecoder : FrameSink {
    private var codec: MediaCodec? = null
    private var surface: Surface? = null
    private var width = 1280
    private var height = 640
    private var pts = 0L
    private val info = MediaCodec.BufferInfo()

    @Synchronized
    override fun configure(surface: Surface?, width: Int, height: Int) {
        close()
        this.surface = surface
        this.width = width
        this.height = height
        pts = 0L
    }

    @Synchronized
    override fun feed(accessUnit: ByteArray) {
        val target = surface ?: return
        val c = codec ?: if (H264.isKeyFrame(accessUnit)) start(target) else return
        val idx = c.dequeueInputBuffer(INPUT_WAIT_US)
        if (idx >= 0) {
            val buf = c.getInputBuffer(idx)
            if (buf != null && accessUnit.size <= buf.capacity()) {
                buf.clear()
                buf.put(accessUnit)
                c.queueInputBuffer(idx, 0, accessUnit.size, pts, 0)
                pts += FRAME_US
            } else {
                c.queueInputBuffer(idx, 0, 0, pts, 0)
            }
        }
        drain(c)
    }

    private fun start(target: Surface): MediaCodec {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, MAX_INPUT)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
        }
        return MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).also {
            it.configure(format, target, null, 0)
            it.start()
            codec = it
        }
    }

    private fun drain(c: MediaCodec) {
        while (true) {
            val idx = c.dequeueOutputBuffer(info, 0)
            when {
                idx >= 0 -> c.releaseOutputBuffer(idx, true)
                idx == MediaCodec.INFO_TRY_AGAIN_LATER -> return
            }
        }
    }

    @Synchronized
    override fun close() {
        codec?.let {
            runCatching { it.stop() }
            runCatching { it.release() }
        }
        codec = null
    }

    private companion object {
        const val INPUT_WAIT_US = 20_000L
        const val FRAME_US = 40_000L
        const val MAX_INPUT = 4 * 1024 * 1024
    }
}
