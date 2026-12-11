package com.soultechnologies.soultermx.radio.wardrive

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbManager
import com.soultechnologies.soultermx.Diag

/**
 * Handles two USB events:
 * 1. The result of our own permission request (ACTION_PERMISSION).
 * 2. The system broadcast when a USB device is attached.
 *
 * Without this receiver, the app asks for USB permission but never hears the answer,
 * so the user has to tap scan again after granting. It also lets the app auto-start
 * wardriving when a supported adapter is plugged in.
 */
class UsbPermissionReceiver : BroadcastReceiver() {

    override fun onReceive(ctx: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val app = ctx.applicationContext
        when (action) {
            UsbBeast.ACTION_PERMISSION -> {
                val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                val device = intent.getParcelableExtra<android.hardware.usb.UsbDevice>(UsbManager.EXTRA_DEVICE)
                Diag.log("USB", "permission result granted=$granted adapter=${device?.let { UsbBeast.chipsetName(it) }}")
                if (granted && device != null && UsbBeast.isSupported(device)) {
                    Wardrive.start(app)
                }
            }
            UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                val device = intent.getParcelableExtra<android.hardware.usb.UsbDevice>(UsbManager.EXTRA_DEVICE)
                Diag.log("USB", "attached ${device?.deviceName} vid=${device?.vendorId} pid=${device?.productId}")
                if (device != null && UsbBeast.isSupported(device)) {
                    if (UsbBeast.hasPermission(ctx, device)) {
                        Wardrive.start(app)
                    } else {
                        UsbBeast.requestPermission(ctx, device)
                    }
                }
            }
        }
    }
}
