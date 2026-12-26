package cl.frabarz.hacam.video

/** Small pure helpers over H.264 Annex-B access units. */
object H264 {
    private const val NAL_IDR = 5
    private const val NAL_SPS = 7
    private const val NAL_PPS = 8

    private data class Nal(val type: Int, val bytes: ByteArray)

    private fun nals(au: ByteArray): List<Nal> {
        if (au.size < 4) return emptyList()
        val starts = mutableListOf<Int>()
        var i = 0
        while (i <= au.size - 3) {
            if (au[i].toInt() == 0 && au[i + 1].toInt() == 0) {
                if (au[i + 2].toInt() == 1) { starts += i; i += 3; continue }
                if (i <= au.size - 4 && au[i + 2].toInt() == 0 && au[i + 3].toInt() == 1) {
                    starts += i; i += 4; continue
                }
            }
            i += 1
        }
        if (starts.isEmpty()) return emptyList()
        return starts.mapIndexedNotNull { index, start ->
            val prefix = if (au[start + 2].toInt() == 1) 3 else 4
            val header = start + prefix
            if (header >= au.size) return@mapIndexedNotNull null
            val end = if (index + 1 < starts.size) starts[index + 1] else au.size
            if (end <= header) null else Nal(au[header].toInt() and 0x1f, au.copyOfRange(start, end))
        }
    }

    fun nalTypes(au: ByteArray): List<Int> = nals(au).map { it.type }

    fun isKeyFrame(au: ByteArray): Boolean = nals(au).any { it.type == NAL_IDR || it.type == NAL_SPS }

    fun sps(au: ByteArray): ByteArray? = nals(au).firstOrNull { it.type == NAL_SPS }?.bytes

    fun pps(au: ByteArray): ByteArray? = nals(au).firstOrNull { it.type == NAL_PPS }?.bytes
}
