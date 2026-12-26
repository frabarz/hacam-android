package cl.frabarz.hacam.video

import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer

interface VideoRecorder : AutoCloseable {
    fun start(width: Int, height: Int)
    fun writeVideo(accessUnit: ByteArray)
    fun stop()
    override fun close() = stop()
}

fun interface VideoRecorderFactory {
    fun create(output: File): VideoRecorder
}

object NoOpVideoRecorderFactory : VideoRecorderFactory {
    override fun create(output: File): VideoRecorder = object : VideoRecorder {
        override fun start(width: Int, height: Int) = Unit
        override fun writeVideo(accessUnit: ByteArray) = Unit
        override fun stop() = Unit
    }
}

/** Muxes the camera's Annex-B H.264 stream and microphone AAC into an MP4. */
class MediaMuxerVideoRecorder(private val output: File) : VideoRecorder {
    private val lock = Any()
    private val gate = RecordingGate()
    private val pendingAudio = ArrayDeque<AudioSample>()
    private val timeline = AvTimeline()

    private data class AudioSample(val data: ByteArray, val ptsUs: Long, val flags: Int)

    private var muxer: MediaMuxer? = null
    private var audioTrack = -1
    private var videoTrack = -1
    private var muxerStarted = false
    private var videoTrackAdded = false
    private var stopped = false
    private var width = 1280
    private var height = 640
    private var videoIndex = 0L
    private var audioRecorder: AudioRecorder? = null

    override fun start(width: Int, height: Int) {
        synchronized(lock) {
            if (muxer != null) return
            this.width = width
            this.height = height
            muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val audioFormat = MediaFormat.createAudioFormat(
                MediaFormat.MIMETYPE_AUDIO_AAC, SAMPLE_RATE, 1,
            ).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, AAC_LC)
                setInteger(MediaFormat.KEY_BIT_RATE, AUDIO_BIT_RATE)
            }
            audioTrack = muxer!!.addTrack(audioFormat)
            audioRecorder = AudioRecorder(::onAudioSample).also { it.start() }
        }
    }

    private fun onAudioSample(data: ByteArray, ptsUs: Long, flags: Int) {
        synchronized(lock) {
            if (stopped || muxer == null) return
            timeline.onAudio(ptsUs)
            if (!muxerStarted) {
                pendingAudio.addLast(AudioSample(data, ptsUs, flags))
                while (pendingAudio.size > MAX_PENDING_AUDIO) pendingAudio.removeFirst()
                return
            }
            writeAudioLocked(AudioSample(data, ptsUs, flags))
        }
    }

    override fun writeVideo(accessUnit: ByteArray) {
        synchronized(lock) {
            if (stopped || muxer == null) return
            val sample = gate.offer(accessUnit) ?: return
            if (!videoTrackAdded) {
                val sps = sample.sps ?: return
                val pps = sample.pps ?: return
                val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                    setByteBuffer("csd-0", ByteBuffer.wrap(sps))
                    setByteBuffer("csd-1", ByteBuffer.wrap(pps))
                }
                videoTrack = muxer!!.addTrack(format)
                videoTrackAdded = true
                timeline.startVideo()
            }
            if (!muxerStarted) startMuxerLocked()
            if (!muxerStarted) return
            val info = MediaCodec.BufferInfo().apply {
                set(
                    0,
                    accessUnit.size,
                    videoIndex * FRAME_US,
                    if (sample.isKeyFrame) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0,
                )
            }
            muxer!!.writeSampleData(videoTrack, ByteBuffer.wrap(accessUnit), info)
            videoIndex += 1
        }
    }

    private fun startMuxerLocked() {
        val muxer = muxer ?: return
        if (muxerStarted || audioTrack < 0 || videoTrack < 0) return
        muxer.start()
        muxerStarted = true
        while (pendingAudio.isNotEmpty()) writeAudioLocked(pendingAudio.removeFirst())
    }

    private fun writeAudioLocked(sample: AudioSample) {
        val muxer = muxer ?: return
        if (!muxerStarted || sample.data.isEmpty()) return
        val alignedPts = timeline.audioPts(sample.ptsUs) ?: return
        val info = MediaCodec.BufferInfo().apply {
            set(0, sample.data.size, alignedPts, sample.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME)
        }
        muxer.writeSampleData(audioTrack, ByteBuffer.wrap(sample.data), info)
    }

    override fun stop() {
        val recorder: AudioRecorder?
        synchronized(lock) {
            if (stopped) return
            stopped = true
            recorder = audioRecorder
            audioRecorder = null
        }
        recorder?.stop()
        synchronized(lock) {
            val activeMuxer = muxer
            activeMuxer ?: return
            if (muxerStarted) {
                runCatching { activeMuxer.stop() }
                muxerStarted = false
            }
            runCatching { activeMuxer.release() }
            muxer = null
            pendingAudio.clear()
            if (!output.exists() || output.length() == 0L) {
                throw IOException("recording produced no video")
            }
        }
    }

    private companion object {
        const val SAMPLE_RATE = 44100
        const val AUDIO_BIT_RATE = 128_000
        const val AAC_LC = 2
        const val FRAME_US = 33_333L
        const val MAX_PENDING_AUDIO = 512
    }
}
