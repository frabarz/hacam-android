package cl.frabarz.hacam.camera

import java.io.IOException

class FakeCameraEngine(
    private val model: String = "ABILITY HA CAM",
    private val firmware: String = "v1.0",
    private val protocol: String = "v1.0",
    var nextFrames: ArrayDeque<NativeFrame?> = ArrayDeque(),
    var photo: ByteArray = ByteArray(0),
    var failOpen: Boolean = false,
    var failNextFrame: Boolean = false,
    var failPhoto: Boolean = false,
    var failPhotoAtCall: Int? = null,
    var onTakePhoto: (Int) -> Unit = {},
    var failRead: Boolean = false,
    var failWrite: Boolean = false,
    var failModel: Boolean = false,
    var failKeepalive: Boolean = false,
    var settingValues: MutableMap<Int, Int> = mutableMapOf(3 to 4, 4 to 10, 7 to 0, 8 to 0, 9 to 0, 12 to 0, 17 to 0),
) : CameraEngine {
    val openedFds = mutableListOf<Int>()
    val closedHandles = mutableListOf<Long>()
    val calls = mutableListOf<String>()
    val liveCodes = mutableListOf<Int>()
    val photoCalls = mutableListOf<Triple<Int, Boolean, Long>>()
    var keepaliveCount = 0
    var handle: Long = 7
    override fun open(fd: Int): Long {
        openedFds += fd
        if (failOpen) throw IOException("open failed")
        calls += "open"
        return handle
    }

    override fun close(handle: Long) {
        closedHandles += handle
        calls += "close"
    }

    override fun model(handle: Long): String {
        if (failModel) throw IOException("model failed")
        return model
    }
    override fun firmware(handle: Long) = firmware
    override fun protocolVersion(handle: Long) = protocol

    override fun thermal(handle: Long): Int {
        calls += "thermal"
        return 0
    }

    override fun startLive(handle: Long, resolutionCode: Int) {
        calls += "startLive:$resolutionCode"
        liveCodes += resolutionCode
    }

    override fun stopLive(handle: Long) {
        calls += "stopLive"
    }

    override fun nextFrame(handle: Long): NativeFrame? {
        calls += "nextFrame"
        if (failNextFrame) throw IOException("frame failed")
        return if (nextFrames.isEmpty()) null else nextFrames.removeFirst()
    }

    override fun takePhoto(handle: Long, orientationCode: Int, wasLiveViewInitialized: Boolean): ByteArray {
        photoCalls += Triple(orientationCode, wasLiveViewInitialized, handle)
        val call = photoCalls.size
        onTakePhoto(call)
        if (failPhoto || failPhotoAtCall == call) throw IOException("photo failed")
        calls += "takePhoto"
        return photo
    }

    override fun startRecording(handle: Long) {
        calls += "startRecording"
    }

    override fun stopRecording(handle: Long) {
        calls += "stopRecording"
    }

    override fun powerOff(handle: Long) {
        calls += "powerOff"
    }

    override fun keepAlive(handle: Long) {
        keepaliveCount += 1
        calls += "keepAlive"
        if (failKeepalive) throw IOException("keepalive failed")
    }

    override fun readSetting(handle: Long, settingCode: Int): Int {
        calls += "readSetting:$settingCode"
        if (failRead) throw IOException("read setting failed")
        return settingValues[settingCode] ?: 0
    }

    override fun writeSetting(handle: Long, settingCode: Int, value: Int) {
        calls += "writeSetting:$settingCode=$value"
        if (failWrite) throw IOException("write setting failed")
    }

    override fun syncDateTime(handle: Long) {
        calls += "syncDateTime"
    }
}
