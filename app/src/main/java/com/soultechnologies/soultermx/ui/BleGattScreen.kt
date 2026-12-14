package com.soultechnologies.soultermx.ui

import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soultechnologies.soultermx.radio.Dev
import com.soultechnologies.soultermx.radio.Target

private data class GattCharItem(
    val serviceUuid: String,
    val charUuid: String,
    val readable: Boolean,
    val writable: Boolean,
    val notifiable: Boolean,
    val charRef: BluetoothGattCharacteristic,
)

/**
 * Interactive BLE GATT Explorer:
 * Connects to a discovered Bluetooth LE advertiser via [BluetoothManager], enumerates GATT
 * services & characteristics, and reads readable characteristic values (hex + printable UTF-8).
 */
@Composable
fun BleGattScreen(onBack: () -> Unit) {
    BackHandler { onBack() }
    val ctx = LocalContext.current
    val bleObs = remember { Target.list(Dev.Bluetooth).sortedByDescending { it.rssi } }

    var macInput by remember { mutableStateOf(bleObs.firstOrNull()?.mac ?: "") }
    var status by remember { mutableStateOf("اختر جهاز بلوتوث أو اكتب عنوان MAC للاتصال") }
    var activeGatt by remember { mutableStateOf<BluetoothGatt?>(null) }
    var connectedMac by remember { mutableStateOf<String?>(null) }
    val chars = remember { mutableStateListOf<GattCharItem>() }
    var lastRead by remember { mutableStateOf("") }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { activeGatt?.disconnect() }
            runCatching { activeGatt?.close() }
            activeGatt = null
        }
    }

    fun disconnectCurrent() {
        runCatching { activeGatt?.disconnect() }
        runCatching { activeGatt?.close() }
        activeGatt = null
        connectedMac = null
    }

    fun connect(mac: String) {
        val clean = mac.trim().uppercase()
        if (!clean.matches(Regex("^([0-9A-F]{2}:){5}[0-9A-F]{2}$"))) {
            status = "عنوان MAC مش صحيح (مثال: AA:BB:CC:DD:EE:FF)"
            return
        }
        disconnectCurrent()
        chars.clear()
        lastRead = ""
        val bm = ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = bm?.adapter
        if (adapter == null || !adapter.isEnabled) {
            status = "البلوتوث مقفول — افتحه من الجهاز الأول"
            return
        }
        status = "بيحاول يتصل بـ $clean…"
        val mainHandler = Handler(Looper.getMainLooper())
        val cb = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, st: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    mainHandler.post {
                        connectedMac = clean
                        status = "اتصل بـ $clean · بيكشف الخدمات…"
                    }
                    runCatching { gatt.discoverServices() }
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    mainHandler.post {
                        connectedMac = null
                        status = "فصل الاتصال عن $clean (status=$st)"
                    }
                }
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, st: Int) {
                val found = ArrayList<GattCharItem>()
                gatt.services.forEach { svc ->
                    svc.characteristics.forEach { ch ->
                        val p = ch.properties
                        found.add(
                            GattCharItem(
                                serviceUuid = svc.uuid.toString(),
                                charUuid = ch.uuid.toString(),
                                readable = (p and BluetoothGattCharacteristic.PROPERTY_READ) != 0,
                                writable = (p and (BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)) != 0,
                                notifiable = (p and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0,
                                charRef = ch,
                            )
                        )
                    }
                }
                val svcCount = gatt.services.size
                mainHandler.post {
                    chars.clear()
                    chars.addAll(found)
                    status = "تم اكتشاف $svcCount خدمة و ${found.size} خاصية"
                }
            }

            @Deprecated("Deprecated in Android 13")
            override fun onCharacteristicRead(gatt: BluetoothGatt, ch: BluetoothGattCharacteristic, st: Int) {
                @Suppress("DEPRECATION")
                val data = ch.value ?: ByteArray(0)
                val formatted = formatReadResult(ch.uuid.toString(), data, st)
                mainHandler.post { lastRead = formatted }
            }

            override fun onCharacteristicRead(gatt: BluetoothGatt, ch: BluetoothGattCharacteristic, value: ByteArray, st: Int) {
                val formatted = formatReadResult(ch.uuid.toString(), value, st)
                mainHandler.post { lastRead = formatted }
            }
        }
        runCatching {
            val dev = adapter.getRemoteDevice(clean)
            activeGatt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                dev.connectGatt(ctx, false, cb, android.bluetooth.BluetoothDevice.TRANSPORT_LE)
            } else {
                dev.connectGatt(ctx, false, cb)
            }
        }.onFailure { t ->
            status = when (t) {
                is SecurityException -> "مفيش إذن بلوتوث للاتصال (BLUETOOTH / LOCATION)"
                else -> "فشل الاتصال: ${t.message ?: t.javaClass.simpleName}"
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack, modifier = Modifier.testTag("ble_gatt_back_btn")) {
                Text("← رجوع", color = Mint, fontSize = 13.sp)
            }
            Text("فاحص خدمات BLE GATT", color = Mint, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
            if (connectedMac != null) {
                TextButton(onClick = { disconnectCurrent() }) {
                    Text("افصل", color = Danger, fontSize = 11.sp)
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = macInput,
                onValueChange = { macInput = it },
                label = { Text("MAC الجهاز", fontSize = 10.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f).testTag("ble_gatt_mac_input"),
            )
            Button(
                onClick = { connect(macInput) },
                colors = ButtonDefaults.buttonColors(containerColor = Mint),
                modifier = Modifier.testTag("ble_gatt_connect_btn"),
            ) { Text("اتصل", color = OnAccent, fontWeight = FontWeight.Bold, fontSize = 11.sp) }
        }

        Text(status, color = if (connectedMac != null) Mint else Amber, fontSize = 11.sp)

        if (lastRead.isNotBlank()) {
            Column(Modifier.fillMaxWidth().background(PanelHi, RoundedCornerShape(10.dp)).padding(9.dp)) {
                Text("آخر قراءة:", color = Mint, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                Text(lastRead, color = Body, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
            }
        }

        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            if (chars.isNotEmpty()) {
                item {
                    Text("الخصائص المكتشفة (${chars.size})", color = Violet, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                items(chars) { c ->
                    Row(
                        Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(10.dp)).padding(9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(c.charUuid, color = Body, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                            Text("Service: ${c.serviceUuid.take(18)}…", color = Dim, fontFamily = FontFamily.Monospace, fontSize = 9.sp)
                            val caps = buildList {
                                if (c.readable) add("READ")
                                if (c.writable) add("WRITE")
                                if (c.notifiable) add("NOTIFY")
                            }.joinToString(" · ")
                            Text(caps.ifBlank { "—" }, color = Violet, fontSize = 9.sp)
                        }
                        if (c.readable) {
                            TextButton(
                                onClick = {
                                    runCatching {
                                        @Suppress("DEPRECATION")
                                        val ok = activeGatt?.readCharacteristic(c.charRef) == true
                                        if (!ok) status = "تعذر طلب قراءة الخاصية"
                                    }.onFailure { status = "خطأ صلاحية عند القراءة" }
                                }
                            ) { Text("اقرأ", color = Mint, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                        }
                    }
                }
            } else if (bleObs.isNotEmpty()) {
                item {
                    Text("أجهزة بلوتوث المرصودة (${bleObs.size})", color = Violet, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                items(bleObs.take(40)) { o ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(Panel, RoundedCornerShape(10.dp))
                            .clickable {
                                macInput = o.mac
                                connect(o.mac)
                            }
                            .padding(9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(o.ssid?.takeIf { it.isNotBlank() } ?: "جهاز BLE", color = Body, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            Text(o.mac, color = Dim, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                        }
                        Text("${o.rssi} dBm", color = Mint, fontSize = 11.sp)
                    }
                }
            } else {
                item {
                    EmptyState(
                        title = "مفيش أجهزة بلوتوث مرصودة",
                        body = "امسح البلوتوث الأول أو اكتب عنوان MAC لجهاز BLE قريب عشان تكشف خدمات GATT والخصائص بتاعته.",
                    )
                }
            }
        }
    }
}

private fun formatReadResult(uuid: String, data: ByteArray, status: Int): String {
    val hex = data.joinToString(" ") { "%02X".format(it) }.ifBlank { "<empty>" }
    val utf8 = String(data, Charsets.UTF_8).replace(Regex("[^\\x20-\\x7E]"), ".").trim()
    return "UUID: $uuid (status=$status)\nHEX: $hex\nTXT: $utf8"
}
