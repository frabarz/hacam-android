package cl.frabarz.hacam.media

import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Writes GPS EXIF tags into a JPEG without touching the image pixels. */
object PhotoMetadata {
    fun writeGps(jpeg: ByteArray, location: PhotoLocation): ByteArray {
        if (jpeg.size < 2 || jpeg[0] != 0xff.toByte() || jpeg[1] != 0xd8.toByte()) return jpeg
        val temp = runCatching { File.createTempFile("hacam-gps", ".jpg") }.getOrNull() ?: return jpeg
        try {
            temp.writeBytes(jpeg)
            val exif = ExifInterface(temp)
            exif.setLatLong(location.latitude, location.longitude)
            location.altitudeMeters?.let { exif.setAltitude(it) }
            location.bearingDegrees?.let { bearing ->
                // ExifInterface expects a rational string for this tag; a plain
                // decimal is silently rejected because it guesses DOUBLE format.
                val hundredths = String.format(Locale.US, "%.2f", bearing).replace(".", "")
                exif.setAttribute(ExifInterface.TAG_GPS_IMG_DIRECTION, "$hundredths/100")
                exif.setAttribute(ExifInterface.TAG_GPS_IMG_DIRECTION_REF, "T")
            }
            location.timestampMillis?.let { millis ->
                val date = Date(millis)
                val dateFormat = SimpleDateFormat("yyyy:MM:dd", Locale.US)
                val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)
                dateFormat.timeZone = TimeZone.getTimeZone("UTC")
                timeFormat.timeZone = TimeZone.getTimeZone("UTC")
                exif.setAttribute(ExifInterface.TAG_GPS_DATESTAMP, dateFormat.format(date))
                exif.setAttribute(ExifInterface.TAG_GPS_TIMESTAMP, timeFormat.format(date))
            }
            exif.saveAttributes()
            return temp.readBytes()
        } catch (_: IOException) {
            return jpeg
        } finally {
            temp.delete()
        }
    }
}
