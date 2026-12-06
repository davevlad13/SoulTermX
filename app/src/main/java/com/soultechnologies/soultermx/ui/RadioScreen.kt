package com.soultechnologies.soultermx.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soultechnologies.soultermx.radio.Obs
import com.soultechnologies.soultermx.radio.Radio
import com.soultechnologies.soultermx.radio.RadioMemory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope

@Composable
fun RadioScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var exportPath by remember { mutableStateOf<String?>(null) }
    val eye = remember { Radio.eye(ctx) }
    val hasUsb = remember { Radio.hasAdapter(ctx) }
    val live: List<Obs> = Radio.live
    var remembered by remember { mutableStateOf(RadioMemory.countNets()) }

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Card(colors = CardDefaults.cardColors(containerColor = PanelHi), shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).background(if (hasUsb) Mint else Amber, RoundedCornerShape(5.dp)))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (hasUsb) "العين: محول USB — إطارات خام" else "العين: راديو الأندرويد — شبكات ظاهرة بس",
                        color = if (hasUsb) Mint else Amber, fontSize = 13.sp, fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    if (hasUsb) "الكارت بيسمع البروب ريكوستس، فبيشوف أجهزة مش متصلة بأي شبكة. الإرسال مش مدعوم على المسار ده."
                    else "من غير كارت: أسماء الشبكات، الإشارة، تاريخ الأجهزة بالبلوتوث. الأجهزة المخفية محتاجة كارت.",
                    color = Dim, fontSize = 11.sp, lineHeight = 17.sp
                )
                if (Radio.adapterName.isNotBlank()) {
                    Text("الكارت: ${Radio.adapterName}", color = Dim, fontSize = 11.sp)
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    if (busy) return@Button
                    busy = true
                    note = "بسمع 15 ثانية…"
                    scope.launch {
                        val (e, items) = kotlinx.coroutines.withContext(Dispatchers.IO) {
                            Radio.scanOnce(ctx, 15, true)
                        }
                        note = "${e.short} · ${items.count { it.isAp }} شبكة · ${items.count { !it.isAp }} جهاز"
                        remembered = RadioMemory.countNets()
                        busy = false
                    }
                },
                enabled = !busy,
                colors = ButtonDefaults.buttonColors(containerColor = Mint)
            ) { Text(if (busy) "بسمع…" else "مسح 15 ثانية", color = Ink, fontSize = 13.sp) }

            Button(
                onClick = {
                    if (Radio.running) Radio.stop(ctx) else Radio.startWatching(ctx, true)
                    note = if (Radio.running) "مراقبة مستمرة شغالة" else "وقفت"
                },
                colors = ButtonDefaults.buttonColors(containerColor = PanelHi)
            ) { Text(if (Radio.running) "وقّف" else "مراقبة مستمرة", fontSize = 13.sp) }
        }

        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    exportPath = Radio.saveCsv()
                    remembered = RadioMemory.countNets()
                },
                colors = ButtonDefaults.buttonColors(containerColor = PanelHi)
            ) { Text("تصدير WiGLE", fontSize = 13.sp) }
            Text(
                "$remembered شبكة في الذاكرة · ${RadioMemory.countDevices()} جهاز",
                color = Dim, fontSize = 11.sp, modifier = Modifier.padding(top = 12.dp)
            )
        }
        exportPath?.let { Text("اتحفظ: $it", color = Mint, fontSize = 11.sp) }
        if (note.isNotBlank()) Text(note, color = Dim, fontSize = 11.sp)

        Spacer(Modifier.height(8.dp))
        Text("شايف دلوقتي (${live.size})", color = Violet, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(live.sortedByDescending { it.rssi }) { o ->
                Row(
                    Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(10.dp)).padding(9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            o.ssid?.takeIf { it.isNotBlank() } ?: if (o.isAp) "شبكة مخفية" else (o.ssid ?: "جهاز"),
                            color = Color(0xFFE8EDF9), fontSize = 13.sp
                        )
                        Text(
                            "${o.mac} · ${o.kind}${if (o.channel != null) " · ch ${o.channel}" else ""}",
                            color = Dim, fontSize = 10.sp
                        )
                    }
                    Text("${o.rssi} dBm", color = if (o.rssi > -70) Mint else Amber, fontSize = 11.sp)
                }
            }
        }
    }
}
