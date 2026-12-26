package cl.frabarz.hacam.ui.live

import android.net.Uri
import cl.frabarz.hacam.media.MediaSink
import cl.frabarz.hacam.media.PhotoLocation
import cl.frabarz.hacam.media.SavedMedia
import java.io.File
import java.io.IOException

class FakeMediaSink : MediaSink {
    var savedPhoto: ByteArray? = null
    var savedVideo: File? = null
    var throwOnPhoto = false
    var beforeSave: suspend () -> Unit = {}
    val savedPhotos = mutableListOf<ByteArray>()
    val savedLocations = mutableListOf<PhotoLocation?>()

    override suspend fun savePhoto(jpeg: ByteArray, location: PhotoLocation?): SavedMedia {
        beforeSave()
        if (throwOnPhoto) throw IOException("save failed")
        savedPhoto = jpeg
        savedPhotos += jpeg
        savedLocations += location
        return SavedMedia(
            name = "HaCam_photo.jpg",
            uri = Uri.parse("content://hacam/test.jpg"),
            mimeType = "image/jpeg",
        )
    }

    override suspend fun saveVideo(file: File): SavedMedia {
        savedVideo = file
        return SavedMedia(
            name = "HaCam_video.mp4",
            uri = Uri.parse("content://hacam/test.mp4"),
            mimeType = "video/mp4",
        )
    }
}
