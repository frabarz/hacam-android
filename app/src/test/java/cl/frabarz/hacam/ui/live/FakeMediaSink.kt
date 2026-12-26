package cl.frabarz.hacam.ui.live

import cl.frabarz.hacam.media.MediaSink
import java.io.File
import java.io.IOException

class FakeMediaSink : MediaSink {
    var savedPhoto: ByteArray? = null
    var savedVideo: File? = null
    var throwOnPhoto = false

    override suspend fun savePhoto(jpeg: ByteArray): String {
        if (throwOnPhoto) throw IOException("save failed")
        savedPhoto = jpeg
        return "HaCam_photo.jpg"
    }

    override suspend fun saveVideo(file: File): String {
        savedVideo = file
        return "HaCam_video.mp4"
    }
}
