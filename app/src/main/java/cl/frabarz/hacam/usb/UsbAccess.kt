package cl.frabarz.hacam.usb

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** Finds the CV60, requests USB permission, and opens its Android USB connection. */
class UsbAccess(
    private val context: Context,
    private val manager: UsbManager? = context.getSystemService(UsbManager::class.java),
) {
    private val _events = MutableSharedFlow<UsbEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<UsbEvent> = _events.asSharedFlow()
    private var registered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            val device = intent.usbDevice() ?: return
            if (!UsbFilter.isCamera(device.vendorId, device.productId)) return
            when (intent.action) {
                ACTION_PERMISSION -> _events.tryEmit(
                    UsbEvent.PermissionResult(
                        device,
                        intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false),
                    )
                )
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> _events.tryEmit(UsbEvent.Attached(device))
                UsbManager.ACTION_USB_DEVICE_DETACHED -> _events.tryEmit(UsbEvent.Detached(device))
            }
        }
    }

    fun register() {
        if (registered) return
        val filter = IntentFilter().apply {
            addAction(ACTION_PERMISSION)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            context.registerReceiver(receiver, filter)
        }
        registered = true
    }

    fun unregister() {
        if (!registered) return
        registered = false
        runCatching { context.unregisterReceiver(receiver) }
    }

    fun findCamera(): UsbDevice? = manager?.deviceList?.values?.firstOrNull {
        UsbFilter.isCamera(it.vendorId, it.productId)
    }

    fun hasPermission(device: UsbDevice): Boolean = manager?.hasPermission(device) == true

    fun requestPermission(device: UsbDevice) {
        if (hasPermission(device)) {
            _events.tryEmit(UsbEvent.PermissionResult(device, true))
            return
        }
        val pending = PendingIntent.getBroadcast(
            context,
            0,
            Intent(ACTION_PERMISSION).setPackage(context.packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        manager?.requestPermission(device, pending)
    }

    fun open(device: UsbDevice): CameraConnection? {
        if (!hasPermission(device)) return null
        val connection = manager?.openDevice(device) ?: return null
        return UsbCameraConnection(connection)
    }

    private fun Intent.usbDevice(): UsbDevice? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            getParcelableExtra(UsbManager.EXTRA_DEVICE)
        }

    companion object {
        const val ACTION_PERMISSION = "cl.frabarz.hacam.USB_PERMISSION"
    }
}
