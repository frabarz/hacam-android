package cl.frabarz.hacam.usb

import android.hardware.usb.UsbDevice

sealed interface UsbEvent {
    data class Attached(val device: UsbDevice) : UsbEvent
    data class Detached(val device: UsbDevice) : UsbEvent
    data class PermissionResult(val device: UsbDevice, val granted: Boolean) : UsbEvent
}

object UsbFilter {
    const val VENDOR_ID = 0x12D1
    const val PRODUCT_ID = 0x109B
    fun isCamera(vendorId: Int, productId: Int): Boolean =
        vendorId == VENDOR_ID && productId == PRODUCT_ID
}
