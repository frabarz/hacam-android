package cl.frabarz.hacam.video

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaRecorder
import android.os.Build

/** Captures phone microphone PCM and emits AAC LC samples. */
class AudioRecorder(
    private val onSample: (data: ByteArray, ptsUs: Long, flags: Int) -> Unit,
) {
    @Volatile private var running = false
    private var worker: Thread? = null

    fun start() {
        if (worker != null) return
        running = true
        worker = Thread(::run, "hacam-audio").also { it.start() }
    }

    fun stop() {
        running = false
        worker?.let { runCatching { it.join(3000) } }
        worker = null
    }

    @SuppressLint("MissingPermission")
    private fun run() {
        val minBuffer = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
        )
        val record = AudioRecord(
            MediaRecorder.AudioSource.CAMCORDER,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBuffer, BUFFER_BYTES),
        )
        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        try {
            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, SAMPLE_RATE, 1).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()
            record.startRecording()
            var samples = 0L
            while (running) {
                val input = encoder.dequeueInputBuffer(10_000)
                if (input >= 0) {
                    val buffer = encoder.getInputBuffer(input)
                    if (buffer != null) {
                        buffer.clear()
                        val read = record.read(buffer, minOf(buffer.capacity(), 4096))
                        if (read > 0) {
                            val pts = samples * 1_000_000L / SAMPLE_RATE
                            samples += read / 2
                            encoder.queueInputBuffer(input, 0, read, pts, 0)
                        } else {
                            encoder.queueInputBuffer(input, 0, 0, samples * 1_000_000L / SAMPLE_RATE, 0)
                        }
                    }
                }
                drain(encoder, endOfStream = false)
            }
            val input = encoder.dequeueInputBuffer(100_000)
            if (input >= 0) {
                encoder.queueInputBuffer(
                    input, 0, 0, samples * 1_000_000L / SAMPLE_RATE,
                    MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                )
            }
            repeat(40) { if (drain(encoder, endOfStream = true)) return@repeat }
        } finally {
            runCatching { record.stop() }
            runCatching { record.release() }
            runCatching { encoder.stop() }
            runCatching { encoder.release() }
        }
    }

    /** Returns true when the encoder signalled end-of-stream. */
    private fun drain(encoder: MediaCodec, endOfStream: Boolean): Boolean {
        val info = MediaCodec.BufferInfo()
        while (true) {
            val idx = encoder.dequeueOutputBuffer(info, if (endOfStream) 20_000L else 0L)
            when {
                idx >= 0 -> {
                    val buffer = encoder.getOutputBuffer(idx)
                    if (buffer != null && info.size > 0 &&
                        (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0
                    ) {
                        val data = ByteArray(info.size)
                        buffer.position(info.offset)
                        buffer.get(data)
                        onSample(data, info.presentationTimeUs, info.flags)
                    }
                    encoder.releaseOutputBuffer(idx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return true
                }
                idx == MediaCodec.INFO_TRY_AGAIN_LATER -> return false
            }
        }
    }

    private companion object {
        const val SAMPLE_RATE = 44100
        const val BIT_RATE = 128_000
        const val BUFFER_BYTES = 16384
    }
}
