package com.soultechnologies.soultermx.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soultechnologies.soultermx.mind.Arabic
import com.soultechnologies.soultermx.tools.Mqtt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class MqttLogItem(val ts: Long, val target: String, val topic: String, val payload: String, val ok: Boolean)

/**
 * Interactive MQTT 3.1.1 QoS 0 publisher screen backed by [Mqtt].
 */
@Composable
fun MqttScreen() {
    val scope = rememberCoroutineScope()
    var host by remember { mutableStateOf("test.mosquitto.org") }
    var port by remember { mutableStateOf("1883") }
    var clientId by remember { mutableStateOf("soultermx") }
    var topic by remember { mutableStateOf("soultermx/test") }
    var payload by remember { mutableStateOf("{\"ping\":true}") }
    var busy by remember { mutableStateOf(false) }
    val logs = remember { mutableStateListOf<MqttLogItem>() }

    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("ناشر رسائل MQTT (QoS 0)", color = Mint, fontWeight = FontWeight.Bold, fontSize = 15.sp)

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = host,
                onValueChange = { host = it.trim() },
                label = { Text("Broker Host", fontSize = 10.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f).testTag("mqtt_host_input"),
            )
            OutlinedTextField(
                value = port,
                onValueChange = { port = it.filter { c -> c.isDigit() } },
                label = { Text("Port", fontSize = 10.sp) },
                singleLine = true,
                modifier = Modifier.width(86.dp).testTag("mqtt_port_input"),
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = clientId,
                onValueChange = { clientId = it.trim() },
                label = { Text("Client ID", fontSize = 10.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = topic,
                onValueChange = { topic = it.trim() },
                label = { Text("Topic", fontSize = 10.sp) },
                singleLine = true,
                modifier = Modifier.weight(1.4f).testTag("mqtt_topic_input"),
            )
        }

        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                "home/light/set" to "{\"state\":\"ON\"}",
                "sensors/temp" to "{\"c\":24.5}",
                "soultermx/ping" to "hello",
            ).forEach { (t, p) ->
                TextButton(onClick = { topic = t; payload = p }) {
                    Text(t, color = Violet, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                }
            }
        }

        OutlinedTextField(
            value = payload,
            onValueChange = { payload = it },
            label = { Text("Payload", fontSize = 10.sp) },
            minLines = 2,
            maxLines = 4,
            modifier = Modifier.fillMaxWidth().testTag("mqtt_payload_input"),
        )

        Button(
            enabled = !busy,
            onClick = {
                if (host.isBlank() || topic.isBlank()) {
                    Toasts.error("اكتب عنوان الـ Broker والـ Topic الأول")
                    return@Button
                }
                busy = true
                val h = host
                val p = port.toIntOrNull() ?: 1883
                val t = topic
                val body = payload
                val cid = clientId.ifBlank { "soultermx" }
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { Mqtt.publish(h, p, t, body, cid) }
                    logs.add(0, MqttLogItem(System.currentTimeMillis(), "$h:$p", t, body, ok))
                    busy = false
                    if (ok) Toasts.say("اتبعتت لـ $t") else Toasts.error("فشل الاتصال بـ $h:$p")
                }
            },
            colors = ButtonDefaults.buttonColors(containerColor = Mint),
            modifier = Modifier.testTag("mqtt_publish_btn"),
        ) { Text(if (busy) "بيبعت…" else "انشر الرسالة", color = OnAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp) }

        if (logs.isEmpty()) {
            EmptyState(
                title = "مفيش رسائل اتنشرت",
                body = "تقدر تختبر أي Broker محلي أو سحابي (MQTT 3.1.1 QoS 0) مباشرة من هنا.",
            )
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                items(logs) { item ->
                    Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(10.dp)).padding(9.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(if (item.ok) "✓ نجح" else "✗ فشل", color = if (item.ok) Mint else Danger, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                            Spacer(Modifier.width(8.dp))
                            Text(item.topic, color = Body, fontFamily = FontFamily.Monospace, fontSize = 11.sp, modifier = Modifier.weight(1f))
                            Text(Arabic.clock(item.ts), color = Dim, fontSize = 10.sp)
                        }
                        Text("${item.target} · ${item.payload.take(120)}", color = Dim, fontSize = 10.sp)
                    }
                }
            }
        }
    }
}
