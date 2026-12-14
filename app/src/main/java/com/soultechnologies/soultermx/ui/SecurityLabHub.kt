package com.soultechnologies.soultermx.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Security Lab Hub inside ToolsScreen: hosts dedicated standalone tools requested across
 * DNS/Traffic Monitoring, HTTP Proxy & Replay, PCAP Inspection, APK Auditing, Crypto/JWT Studio,
 * MQTT Publishing, and App Self-Diagnostics.
 */
@Composable
fun SecurityLabHub() {
    var active by rememberSaveable { mutableIntStateOf(0) }
    val items = listOf(
        "DNS والشبكة",
        "HTTP",
        "PCAP",
        "فحص APK",
        "تشفير وJWT",
        "MQTT",
        "صحة التطبيق",
    )

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(Panel)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items.forEachIndexed { idx, title ->
                val selected = active == idx
                Box(
                    Modifier
                        .background(if (selected) PanelHi else Ink, RoundedCornerShape(20.dp))
                        .clickable { active = idx }
                        .heightIn(min = 40.dp)
                        .padding(horizontal = 12.dp)
                        .testTag("lab_tab_$idx"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        title,
                        color = if (selected) Mint else Body2,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    )
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (active) {
                0 -> DnsTrafficScreen()
                1 -> HttpInspectorScreen()
                2 -> PcapViewerScreen()
                3 -> ApkAuditScreen()
                4 -> CryptoScreen()
                5 -> MqttScreen()
                else -> HealthScreen()
            }
        }
    }
}
