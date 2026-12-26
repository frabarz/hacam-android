package cl.frabarz.hacam.camera

class RustCameraEngine : CameraEngine {
    override fun open(fd: Int): Long = RustBridge.nativeOpen(fd)
    override fun close(handle: Long) = RustBridge.nativeClose(handle)
    override fun model(handle: Long): String = RustBridge.nativeModel(handle)
    override fun firmware(handle: Long): String = RustBridge.nativeFirmware(handle)
    override fun protocolVersion(handle: Long): String = RustBridge.nativeProtocolVersion(handle)
    override fun thermal(handle: Long): Int = RustBridge.nativeThermal(handle)
    override fun startLive(handle: Long, resolutionCode: Int) =
        RustBridge.nativeStartLive(handle, resolutionCode)
    override fun stopLive(handle: Long) = RustBridge.nativeStopLive(handle)
    override fun nextFrame(handle: Long): NativeFrame? = RustBridge.nativeNextFrame(handle)
    override fun takePhoto(handle: Long, orientationCode: Int, wasLiveViewInitialized: Boolean): ByteArray =
        RustBridge.nativeTakePhoto(handle, orientationCode, wasLiveViewInitialized)
    override fun startRecording(handle: Long) = RustBridge.nativeStartRecording(handle)
    override fun stopRecording(handle: Long) = RustBridge.nativeStopRecording(handle)
    override fun powerOff(handle: Long) = RustBridge.nativePowerOff(handle)
    override fun keepAlive(handle: Long) = RustBridge.nativeKeepAlive(handle)
    override fun readSetting(handle: Long, settingCode: Int): Int =
        RustBridge.nativeReadSetting(handle, settingCode)
    override fun writeSetting(handle: Long, settingCode: Int, value: Int) =
        RustBridge.nativeWriteSetting(handle, settingCode, value)
    override fun syncDateTime(handle: Long) = RustBridge.nativeSyncDateTime(handle)
}
