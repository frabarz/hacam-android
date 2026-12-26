package cl.frabarz.hacam.media

import java.io.File

/** Saves finished media into the shared gallery. */
interface MediaSink {
    suspend fun savePhoto(jpeg: ByteArray): String
    suspend fun saveVideo(file: File): String
}

object NoOpMediaSink : MediaSink {
    override suspend fun savePhoto(jpeg: ByteArray): String = "unsaved.jpg"
    override suspend fun saveVideo(file: File): String = "unsaved.mp4"
}
