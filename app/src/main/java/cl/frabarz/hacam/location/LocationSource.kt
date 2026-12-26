package cl.frabarz.hacam.location

import cl.frabarz.hacam.media.PhotoLocation

interface LocationSource {
    suspend fun currentLocation(): PhotoLocation?
}

object NoLocationSource : LocationSource {
    override suspend fun currentLocation(): PhotoLocation? = null
}
