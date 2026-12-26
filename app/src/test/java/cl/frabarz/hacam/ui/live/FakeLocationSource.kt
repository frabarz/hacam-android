package cl.frabarz.hacam.ui.live

import cl.frabarz.hacam.location.LocationSource
import cl.frabarz.hacam.media.PhotoLocation
import kotlinx.coroutines.awaitCancellation

class FakeLocationSource(
    var location: PhotoLocation? = null,
    var calls: Int = 0,
    var suspendForever: Boolean = false,
) : LocationSource {
    var cancellations: Int = 0
        private set

    override suspend fun currentLocation(): PhotoLocation? {
        calls += 1
        if (suspendForever) {
            try {
                awaitCancellation()
            } finally {
                cancellations += 1
            }
        }
        return location
    }
}
