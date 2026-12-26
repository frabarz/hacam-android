package cl.frabarz.hacam.media

import android.content.Context
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AndroidMediaSink(context: Context) : MediaSink {
    private val appContext = context.applicationContext
    override suspend fun savePhoto(jpeg: ByteArray, location: PhotoLocation?): SavedMedia =
        withContext(Dispatchers.IO) { Gallery.savePhoto(appContext, jpeg, location) }
    override suspend fun saveVideo(file: File): SavedMedia =
        withContext(Dispatchers.IO) { Gallery.saveVideo(appContext, file) }
}
