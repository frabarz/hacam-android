package cl.frabarz.hacam.camera

/** Blocking native camera operations; callers serialize calls on one thread. */
interface CameraEngine {
    fun open(fd: Int): Long
    fun close(handle: Long)
    fun model(handle: Long): String
    fun firmware(handle: Long): String
    fun protocolVersion(handle: Long): String
    fun thermal(handle: Long): Int
    fun startLive(handle: Long, resolutionCode: Int)
    fun stopLive(handle: Long)
    fun nextFrame(handle: Long): NativeFrame?
    fun takePhoto(handle: Long, orientationCode: Int, wasLiveViewInitialized: Boolean): ByteArray
    fun startRecording(handle: Long)
    fun stopRecording(handle: Long)
    fun powerOff(handle: Long)
    fun keepAlive(handle: Long)
    fun readSetting(handle: Long, settingCode: Int): Int
    fun writeSetting(handle: Long, settingCode: Int, value: Int)
    fun syncDateTime(handle: Long)
}
