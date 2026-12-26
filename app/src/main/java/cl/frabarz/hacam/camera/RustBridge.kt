package cl.frabarz.hacam.camera

/** One decoded-provenance live frame returned from Rust (Annex-B H.264 access unit). */
class NativeFrame(
    val data: ByteArray,
    val thermal: Int,
    val resolutionCode: Int,
)

internal object RustBridge {
    init {
        System.loadLibrary("hacam_jni")
    }

    external fun nativeOpen(fd: Int): Long
    external fun nativeClose(handle: Long)
    external fun nativeModel(handle: Long): String
    external fun nativeFirmware(handle: Long): String
    external fun nativeProtocolVersion(handle: Long): String
    external fun nativeThermal(handle: Long): Int
    external fun nativeStartLive(handle: Long, resolutionCode: Int)
    external fun nativeStopLive(handle: Long)
    external fun nativeNextFrame(handle: Long): NativeFrame?
    external fun nativeTakePhoto(handle: Long, orientationCode: Int, wasLiveViewInitialized: Boolean): ByteArray
    external fun nativeStartRecording(handle: Long)
    external fun nativeStopRecording(handle: Long)
    external fun nativePowerOff(handle: Long)
    external fun nativeKeepAlive(handle: Long)
    external fun nativeReadSetting(handle: Long, settingCode: Int): Int
    external fun nativeWriteSetting(handle: Long, settingCode: Int, value: Int)
    external fun nativeSyncDateTime(handle: Long)
}
