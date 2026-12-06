package com.soultechnologies.soultermx.radio.wardrive

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** BLE sightings folded into the same session feed as the Wi-Fi frames. */
object BleScan {
    var note by mutableStateOf("")
        private set
    var count by mutableIntStateOf(0)
        private set

    private var cb: ScanCallback? = null

    @SuppressLint("MissingPermission")
    fun start(ctx: Context): Boolean {
        if (cb != null) return true
        val ad = runCatching {
            (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
        }.getOrNull()
        if (ad == null) {
            note = "الجهاز مش فيه بلوتوث."
            return false
        }
        if (!ad.isEnabled) {
            note = "البلوتوث مقفول. شغّله من إعدادات الموبايل وجرّب تاني."
            return false
        }
        val scanner = ad.bluetoothLeScanner
        if (scanner == null) {
            note = "الجهاز مش بيدعم فحص BLE."
            return false
        }
        val c = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) = take(result)
            override fun onBatchScanResults(results: MutableList<ScanResult>) { for (r in results) take(r) }
            override fun onScanFailed(errorCode: Int) {
                note = "فحص BLE فشل (كود $errorCode)."
            }
        }
        cb = c
        val ok = runCatching { scanner.startScan(c); true }.getOrDefault(false)
        if (!ok) {
            cb = null
            note = "أندرويد رفض تشغيل فحص BLE — محتاج صلاحية الموقع."
            return false
        }
        note = "فحص BLE شغال."
        return true
    }

    @SuppressLint("MissingPermission")
    private fun take(r: ScanResult) {
        runCatching {
            val dev = r.device ?: return
            val addr = dev.address ?: return
            val name = r.scanRecord?.deviceName ?: runCatching { dev.name }.getOrNull()
            Wardrive.feedExternal("ble:" + addr.uppercase(java.util.Locale.US), name, r.rssi, "BLE")
            count++
        }
    }

    fun stop(ctx: Context) {
        val c = cb ?: return
        runCatching {
            val ad = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
            ad?.bluetoothLeScanner?.stopScan(c)
        }
        cb = null
        note = "فحص BLE وقف."
    }

    fun running(): Boolean = cb != null
}
