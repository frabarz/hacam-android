package cl.frabarz.hacam.video

internal data class DecoderCandidate(
    val name: String,
    val hardware: Boolean,
    val supportsSize: Boolean,
)

/** Chooses an AVC decoder that fits the frame size, preferring hardware. */
internal fun pickDecoder(candidates: List<DecoderCandidate>): String? =
    candidates.firstOrNull { it.hardware && it.supportsSize }?.name
        ?: candidates.firstOrNull { it.supportsSize }?.name
        ?: candidates.firstOrNull { !it.hardware }?.name
