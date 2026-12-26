package cl.frabarz.hacam.prefs

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

interface CapturePreferences {
    val photosPerShutter: StateFlow<Int>
    val saveLocation: StateFlow<Boolean>

    fun setPhotosPerShutter(value: Int)
    fun setSaveLocation(enabled: Boolean)
}

private fun normalizePhotosPerShutter(value: Int): Int = if (value == 3) 3 else 1

class SharedCapturePreferences(context: Context) : CapturePreferences {
    private val preferences = context.getSharedPreferences("capture_prefs", Context.MODE_PRIVATE)

    private val mutablePhotosPerShutter = MutableStateFlow(
        normalizePhotosPerShutter(preferences.getInt("photos_per_shutter", 1)),
    )
    private val mutableSaveLocation = MutableStateFlow(
        preferences.getBoolean("save_location", false),
    )

    override val photosPerShutter: StateFlow<Int> = mutablePhotosPerShutter.asStateFlow()
    override val saveLocation: StateFlow<Boolean> = mutableSaveLocation.asStateFlow()

    override fun setPhotosPerShutter(value: Int) {
        val normalized = normalizePhotosPerShutter(value)
        preferences.edit().putInt("photos_per_shutter", normalized).apply()
        mutablePhotosPerShutter.value = normalized
    }

    override fun setSaveLocation(enabled: Boolean) {
        preferences.edit().putBoolean("save_location", enabled).apply()
        mutableSaveLocation.value = enabled
    }
}

class InMemoryCapturePreferences(
    initialPhotos: Int = 1,
    initialLocation: Boolean = false,
) : CapturePreferences {
    private val mutablePhotosPerShutter = MutableStateFlow(normalizePhotosPerShutter(initialPhotos))
    private val mutableSaveLocation = MutableStateFlow(initialLocation)

    override val photosPerShutter: StateFlow<Int> = mutablePhotosPerShutter.asStateFlow()
    override val saveLocation: StateFlow<Boolean> = mutableSaveLocation.asStateFlow()

    override fun setPhotosPerShutter(value: Int) {
        mutablePhotosPerShutter.value = normalizePhotosPerShutter(value)
    }

    override fun setSaveLocation(enabled: Boolean) {
        mutableSaveLocation.value = enabled
    }
}
