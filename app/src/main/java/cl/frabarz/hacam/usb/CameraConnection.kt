package cl.frabarz.hacam.usb

import android.hardware.usb.UsbDeviceConnection

/** Owns the Android USB connection whose file descriptor Rust duplicates. */
interface CameraConnection : AutoCloseable {
    val fd: Int
}

class UsbCameraConnection(private val connection: UsbDeviceConnection) : CameraConnection {
    private var closed = false
    override val fd: Int get() = connection.fileDescriptor
    override fun close() {
        if (!closed) {
            closed = true
            connection.close()
        }
    }
}
