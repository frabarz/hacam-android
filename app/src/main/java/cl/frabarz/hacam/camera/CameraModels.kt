package cl.frabarz.hacam.camera

data class CameraInfo(
    val model: String,
    val firmware: String,
    val protocolVersion: String,
)

data class LiveFrame(
    val data: ByteArray,
    val thermal: ThermalStatus,
    val resolutionCode: Int,
)

enum class LiveResolution(val code: Int, val width: Int, val height: Int, val label: String) {
    R1280(10, 1280, 640, "1280"),
    R1920(9, 1920, 960, "1920"),
    R3840(11, 3840, 1920, "4K"),
}

enum class VideoResolution(val code: Int, val width: Int, val height: Int, val label: String) {
    R1280(10, 1280, 640, "1280"),
    R1920(9, 1920, 960, "1920");

    companion object {
        fun fromCode(code: Int): VideoResolution = entries.firstOrNull { it.code == code } ?: R1280
    }
}

enum class PhotoOrientation(val code: Int, val degrees: Int) {
    Deg0(2, 0),
    Deg90(3, 90),
    Deg180(0, 180),
    Deg270(1, 270);

    companion object {
        fun fromDisplayRotation(rotation: Int): PhotoOrientation = when (rotation) {
            1 -> Deg90
            2 -> Deg180
            3 -> Deg270
            else -> Deg0
        }
    }
}

enum class ThermalStatus(val code: Int) {
    OK(0),
    WARM(1),
    HOT(2),
    COLD(3);

    companion object {
        fun fromCode(code: Int): ThermalStatus = entries.firstOrNull { it.code == code } ?: OK
    }
}

enum class CameraSetting(val code: Int) {
    PHOTO_RESOLUTION(3),
    VIDEO_RESOLUTION(4),
    EV(7),
    WHITE_BALANCE(8),
    FILTER(9),
    BITRATE(12),
    LOGO(17),
}

sealed interface CameraSessionState {
    data object Disconnected : CameraSessionState
    data class Connected(val info: CameraInfo) : CameraSessionState
    data class Failed(val message: String) : CameraSessionState
}
