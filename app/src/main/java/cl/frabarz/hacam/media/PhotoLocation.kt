package cl.frabarz.hacam.media

data class PhotoLocation(
    val latitude: Double,
    val longitude: Double,
    val altitudeMeters: Double? = null,
    val bearingDegrees: Float? = null,
    val timestampMillis: Long? = null,
)
