package cl.frabarz.hacam.media

import android.content.ContentValues
import android.content.Context
import android.graphics.BitmapFactory
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Writes photos and videos through MediaStore (no storage permission needed on API 29+). */
object Gallery {
    fun savePhoto(context: Context, jpeg: ByteArray, location: PhotoLocation? = null): SavedMedia {
        val geotagged = if (location != null) PhotoMetadata.writeGps(jpeg, location) else jpeg
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(geotagged, 0, geotagged.size, options)
        val width = options.outWidth
        val height = options.outHeight
        val bytes = if (width > 0 && height > 0 && width == height * 2) {
            PhotoSphere.tag(geotagged, width, height)
        } else {
            geotagged
        }
        val name = photoFileName()
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, relativePath())
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("could not create $name")
        try {
            resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: throw IOException("could not write $name")
            resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw if (e is IOException) e else IOException(e.message, e)
        }
        return SavedMedia(name, uri, "image/jpeg")
    }

    fun saveVideo(context: Context, file: File): SavedMedia {
        val name = videoFileName()
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, relativePath())
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("could not create $name")
        try {
            resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
                ?: throw IOException("could not write $name")
            resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw if (e is IOException) e else IOException(e.message, e)
        }
        return SavedMedia(name, uri, "video/mp4")
    }

    internal fun photoFileName(time: Date = Date()): String =
        "IMG_${SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(time)}.jpg"

    internal fun videoFileName(time: Date = Date()): String =
        "VID_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(time)}.mp4"

    internal fun relativePath(): String = "${Environment.DIRECTORY_DCIM}/HaCam"
}
