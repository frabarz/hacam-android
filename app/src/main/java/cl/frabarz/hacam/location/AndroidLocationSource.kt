package cl.frabarz.hacam.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import cl.frabarz.hacam.media.PhotoLocation
import java.util.concurrent.Executor
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

internal fun locationProviderCandidates(
    fineGranted: Boolean,
    coarseGranted: Boolean,
    gpsEnabled: Boolean,
    networkEnabled: Boolean,
): List<String> {
    if (!fineGranted && !coarseGranted) return emptyList()
    return buildList {
        if (fineGranted && gpsEnabled) add(LocationManager.GPS_PROVIDER)
        if (networkEnabled) add(LocationManager.NETWORK_PROVIDER)
    }
}

class AndroidLocationSource(context: Context) : LocationSource {
    private val appContext = context.applicationContext

    @SuppressLint("MissingPermission")
    override suspend fun currentLocation(): PhotoLocation? {
        val locationManager =
            appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val fineGranted = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val gpsEnabled = runCatching {
            locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)
        }.getOrDefault(false)
        val networkEnabled = runCatching {
            locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }.getOrDefault(false)
        val providers = locationProviderCandidates(
            fineGranted = fineGranted,
            coarseGranted = coarseGranted,
            gpsEnabled = gpsEnabled,
            networkEnabled = networkEnabled,
        )
        if (providers.isEmpty()) return null

        return suspendCancellableCoroutine { continuation ->
            val lock = Any()
            val signals = List(providers.size) { CancellationSignal() }
            val executor = Executor { command -> command.run() }
            var remaining = providers.size
            var completed = false

            fun cancelAll() {
                signals.forEach { signal -> runCatching { signal.cancel() } }
            }

            fun resolve(location: Location?) {
                val resolved = synchronized(lock) {
                    if (completed) return
                    if (location != null) {
                        completed = true
                        true
                    } else {
                        remaining -= 1
                        if (remaining == 0) {
                            completed = true
                            true
                        } else {
                            false
                        }
                    }
                }
                if (!resolved) return
                cancelAll()
                if (continuation.isActive) {
                    continuation.resume(location?.toPhotoLocation())
                }
            }

            continuation.invokeOnCancellation {
                synchronized(lock) { completed = true }
                cancelAll()
            }

            providers.forEachIndexed { index, provider ->
                if (synchronized(lock) { completed }) return@forEachIndexed
                try {
                    LocationManagerCompat.getCurrentLocation(
                        locationManager,
                        provider,
                        signals[index],
                        executor,
                    ) { location -> resolve(location) }
                } catch (e: Exception) {
                    resolve(null)
                }
            }
        }
    }
}

private fun Location.toPhotoLocation(): PhotoLocation = PhotoLocation(
    latitude = latitude,
    longitude = longitude,
    altitudeMeters = if (hasAltitude()) altitude else null,
    bearingDegrees = if (hasBearing()) bearing else null,
    timestampMillis = time,
)
