package com.soultechnologies.soultermx.radio.wardrive

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import com.soultechnologies.soultermx.Diag

/**
 * The answer to our own USB permission request, and the system's plug-in broadcast.
 *
 * Without this the app asked for permission and never heard the reply: he tapped Allow, the
 * dialog closed, and the scan sat on "waiting for permission" until he tapped the card again.
 * The grant itself is remembered by Android per device, so what was broken was the handover,
 * not the permission.
 */
class UsbPermissionReceiver : BroadcastReceiver() {

    override fun onReceive(ctx: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val app = ctx.applicationContext
        when (action) {
            UsbBeast.ACTION_PERMISSION -> {
                val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                val device = deviceOf(intent)
                Diag.log("USB", "permission result granted=$granted device=${device?.deviceName}")
                if (granted && device != null && UsbBeast.isSupported(device)) {
                    val ok = Wardrive.startSelected(app, device.deviceName)
                    Diag.log("USB", "start after grant ok=$ok status=${Wardrive.status}")
                }
            }
            UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                val device = deviceOf(intent)
                Diag.log("USB", "attached ${device?.deviceName} vid=${device?.vendorId} pid=${device?.productId}")
                if (device != null && UsbBeast.isSupported(device)) {
                    if (UsbBeast.hasPermission(ctx, device)) {
                        val ok = Wardrive.startSelected(app, device.deviceName)
                        Diag.log("USB", "start on attach ok=$ok status=${Wardrive.status}")
                    } else {
                        UsbBeast.requestPermission(ctx, device)
                    }
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun deviceOf(intent: Intent): UsbDevice? =
        if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
        else intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
}
