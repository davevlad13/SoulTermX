package com.soultechnologies.soultermx.ui

import android.app.Activity
import android.net.VpnService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.collectAsState
import com.soultechnologies.soultermx.mind.Arabic
import com.soultechnologies.soultermx.tools.Connections
import com.soultechnologies.soultermx.tools.DnsVpnService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Live Traffic & DNS Feed:
 * - Real-time DNS lookups intercepted by [DnsVpnService] with 1-tap domain blocking (NXDOMAIN)
 *   and suspicious-domain flagging.
 * - Live open sockets from `/proc/net/tcp*` & `/proc/net/udp` mapped to owning app UID/package.
 */
@Composable
fun DnsTrafficScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val events by DnsVpnService.eventsFlow.collectAsState()
    val blockedSet by DnsVpnService.blockedFlow.collectAsState()

    var vpnRunning by remember { mutableStateOf(DnsVpnService.running) }
    var filterMode by remember { mutableIntStateOf(0) } // 0=الكل, 1=مريب, 2=محظور
    var search by remember { mutableStateOf("") }
    var blockInput by remember { mutableStateOf("") }
    var showSockets by remember { mutableStateOf(false) }
    var conns by remember { mutableStateOf<List<Pair<Connections.Conn, String>>>(emptyList()) }

    val vpnPrepareLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            DnsVpnService.start(ctx)
            vpnRunning = true
        } else {
            Toasts.error("تم رفض إذن VPN — مش هقدر أراقب الـ DNS.")
        }
    }

    fun refreshSockets() {
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                Connections.open(45).map { c -> c to Connections.uidOf(ctx, c.uid) }
            }
            conns = loaded
        }
    }

    LaunchedEffect(showSockets) {
        if (showSockets) refreshSockets()
    }

    val filteredEvents = remember(events, blockedSet, filterMode, search) {
        val q = search.trim().lowercase()
        events.filter { ev ->
            val blocked = ev.blocked || DnsVpnService.isBlocked(ev.domain)
            val passMode = when (filterMode) {
                1 -> ev.suspicious
                2 -> blocked
                else -> true
            }
            passMode && (q.isEmpty() || ev.domain.lowercase().contains(q))
        }
    }

    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text("مراقب الشبكة والـ DNS", color = Mint, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(
                    "${events.size} طلب · ${blockedSet.size} محظور",
                    color = Dim,
                    fontSize = 11.sp,
                )
            }
            Button(
                onClick = {
                    if (DnsVpnService.running || vpnRunning) {
                        DnsVpnService.stop(ctx)
                        vpnRunning = false
                    } else {
                        val prep = runCatching { VpnService.prepare(ctx) }.getOrNull()
                        if (prep == null) {
                            DnsVpnService.start(ctx)
                            vpnRunning = true
                        } else {
                            vpnPrepareLauncher.launch(prep)
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (DnsVpnService.running || vpnRunning) Amber else Mint
                ),
                modifier = Modifier.testTag("dns_vpn_toggle_btn"),
            ) {
                Text(
                    if (DnsVpnService.running || vpnRunning) "إيقاف المراقب" else "تشغيل مراقب DNS",
                    color = OnAccent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                )
            }
        }

        // Toggle between Live DNS Feed and Open Sockets
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterPill("سجل الـ DNS", !showSockets) { showSockets = false }
            FilterPill("الاتصالات المفتوحة", showSockets) { showSockets = true }
            if (!showSockets && events.isNotEmpty()) {
                Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = { DnsVpnService.clear() },
                    modifier = Modifier.testTag("dns_clear_btn"),
                ) { Text("مسح السجل", color = Dim, fontSize = 11.sp) }
            } else if (showSockets) {
                Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = { refreshSockets() },
                    modifier = Modifier.testTag("sockets_refresh_btn"),
                ) { Text("حدّث", color = Mint, fontSize = 11.sp) }
            }
        }

        if (!showSockets) {
            // Manual quick block bar
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = blockInput,
                    onValueChange = { blockInput = it },
                    placeholder = { Text("دومين للحظر (مثال: ads.example.com)", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("dns_block_input"),
                )
                Button(
                    onClick = {
                        if (blockInput.isNotBlank()) {
                            DnsVpnService.blockDomain(blockInput)
                            Toasts.say("اتحظر ${blockInput.trim()}")
                            blockInput = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PanelHi),
                    modifier = Modifier.testTag("dns_add_block_btn"),
                ) { Text("حظر", color = Danger, fontSize = 11.sp) }
            }

            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilterPill("الكل", filterMode == 0) { filterMode = 0 }
                FilterPill("مريب ⚠", filterMode == 1) { filterMode = 1 }
                FilterPill("محظور 🚫 (${blockedSet.size})", filterMode == 2) { filterMode = 2 }
            }

            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("ابحث في الدومينات…", fontSize = 11.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("dns_search_input"),
            )

            if (filterMode == 2 && filteredEvents.isEmpty() && blockedSet.isNotEmpty()) {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    items(blockedSet.sorted()) { domain ->
                        Row(
                            Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(10.dp)).padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(domain, color = Danger, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.weight(1f))
                            TextButton(onClick = { DnsVpnService.unblockDomain(domain) }) {
                                Text("فك الحظر", color = Mint, fontSize = 11.sp)
                            }
                        }
                    }
                }
            } else if (filteredEvents.isEmpty()) {
                EmptyState(
                    title = if (DnsVpnService.running || vpnRunning) "مستني طلبات DNS…" else "المراقب متوقف",
                    body = "شغّل مراقب الـ DNS من الزرار فوق عشان تشوف كل اسم موقع بتطلبه تطبيقات الموبايل لحظة بلحظة وتقدر تحظره بضغطة واحدة.",
                )
            } else {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    items(filteredEvents) { ev ->
                        val isBlocked = ev.blocked || (ev.domain.lowercase() in blockedSet)
                        Row(
                            Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(10.dp)).padding(9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        ev.domain,
                                        color = when {
                                            isBlocked -> Danger
                                            ev.suspicious -> Amber
                                            else -> Body
                                        },
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                                val meta = buildString {
                                    append(Arabic.clock(ev.ts))
                                    if (ev.suspicious) append(" · ⚠ دومين مريب")
                                    if (isBlocked) append(" · 🚫 محظور (NXDOMAIN)")
                                }
                                Text(meta, color = if (ev.suspicious && !isBlocked) Amber else Dim, fontSize = 10.sp)
                            }
                            TextButton(
                                onClick = {
                                    if (isBlocked) DnsVpnService.unblockDomain(ev.domain)
                                    else DnsVpnService.blockDomain(ev.domain)
                                },
                                modifier = Modifier.testTag("dns_toggle_${ev.domain}"),
                            ) {
                                Text(
                                    if (isBlocked) "فك" else "حظر",
                                    color = if (isBlocked) Mint else Danger,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }
        } else {
            if (conns.isEmpty()) {
                EmptyState(
                    title = "مفيش اتصالات مفتوحة مقروءة",
                    body = "بعض إصدارات أندرويد الحديثة بتقفل قراءة /proc/net/tcp لغير النظام، ولو شغّال بروت أو تطبيقات محلية هتظهر هنا.",
                )
            } else {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    items(conns) { (c, appName) ->
                        Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(10.dp)).padding(9.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(appName, color = Mint, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                Text("${c.proto} · ${c.state}", color = Amber, fontSize = 10.sp)
                            }
                            Text(
                                "${c.local} → ${c.remote}",
                                color = Body2,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterPill(label: String, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .background(if (on) PanelHi else Panel, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .heightIn(min = 42.dp)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (on) Mint else Body2, fontSize = 11.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
    }
}
