package cl.frabarz.hacam.ui.live

import cl.frabarz.hacam.video.VideoRecorder
import cl.frabarz.hacam.video.VideoRecorderFactory
import java.io.File

class FakeVideoRecorder : VideoRecorder {
    var width = 0
    var height = 0
    var stopped = 0
    var closed = 0
    val frames = mutableListOf<ByteArray>()

    override fun start(width: Int, height: Int) {
        this.width = width
        this.height = height
    }

    override fun writeVideo(accessUnit: ByteArray) {
        frames += accessUnit
    }

    override fun stop() {
        stopped += 1
    }

    override fun close() {
        closed += 1
        stopped += 1
    }
}

class FakeVideoRecorderFactory(val recorder: FakeVideoRecorder = FakeVideoRecorder()) : VideoRecorderFactory {
    var createdFile: File? = null
    override fun create(output: File): VideoRecorder {
        output.parentFile?.mkdirs()
        output.createNewFile()
        createdFile = output
        return recorder
    }
}
