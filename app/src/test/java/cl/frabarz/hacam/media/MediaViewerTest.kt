package cl.frabarz.hacam.media

import android.content.Intent
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MediaViewerTest {
    @Test fun `intent views saved media with read permission grant`() {
        val saved = SavedMedia(
            name = "HaCam_photo.jpg",
            uri = Uri.parse("content://media/picker/0/com.android.providers.media.photopicker/media/1"),
            mimeType = "image/jpeg",
        )

        val intent = MediaViewer.intent(saved)

        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(saved.uri, intent.data)
        assertEquals(saved.mimeType, intent.type)
        assertTrue((intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
    }
}
