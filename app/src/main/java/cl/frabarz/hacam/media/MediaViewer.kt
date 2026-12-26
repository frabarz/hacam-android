package cl.frabarz.hacam.media

import android.content.Intent

object MediaViewer {
    fun intent(saved: SavedMedia): Intent =
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(saved.uri, saved.mimeType)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}
