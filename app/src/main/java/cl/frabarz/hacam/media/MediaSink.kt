package cl.frabarz.hacam.media

import android.net.Uri
import java.io.File

/** Saves finished media into the shared gallery. */
interface MediaSink {
    suspend fun savePhoto(jpeg: ByteArray, location: PhotoLocation? = null): SavedMedia
    suspend fun saveVideo(file: File): SavedMedia
}

object NoOpMediaSink : MediaSink {
    override suspend fun savePhoto(jpeg: ByteArray, location: PhotoLocation?): SavedMedia =
        SavedMedia("unsaved.jpg", Uri.parse("content://hacam/noop.jpg"), "image/jpeg")

    override suspend fun saveVideo(file: File): SavedMedia =
        SavedMedia("unsaved.mp4", Uri.parse("content://hacam/noop.mp4"), "video/mp4")
}
