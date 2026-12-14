package com.soultechnologies.soultermx.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import com.soultechnologies.soultermx.DState
import com.soultechnologies.soultermx.Debian
import com.soultechnologies.soultermx.term.Session
import com.soultechnologies.soultermx.tools.DebianTools
import com.soultechnologies.soultermx.tools.SysTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun DebianManagerScreen(onOpenTerminal: () -> Unit = {}) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var installInput by remember { mutableStateOf("") }
    var pkgs by remember { mutableStateOf<List<DebianTools.DebianPkg>>(emptyList()) }
    var cacheBytes by remember { mutableStateOf(0L) }
    var procs by remember { mutableStateOf<List<String>>(emptyList()) }
    var statusMsg by remember { mutableStateOf("") }
    var pendingCmd by remember { mutableStateOf<Pair<String, String>?>(null) }

    fun reload() {
        scope.launch {
            Debian.refresh()
            val (p, c, pr) = withContext(Dispatchers.IO) {
                Triple(
                    DebianTools.installedPackages(),
                    DebianTools.aptCacheBytes(),
                    DebianTools.runningProcesses(),
                )
            }
            pkgs = p
            cacheBytes = c
            procs = pr
        }
    }

    LaunchedEffect(Unit) { reload() }

    val dstate = Debian.state
    val filtered = remember(pkgs, query) {
        if (query.isBlank()) pkgs.take(80)
        else pkgs.filter {
            it.name.contains(query, ignoreCase = true) ||
                it.description.contains(query, ignoreCase = true)
        }.take(80)
    }

    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("مدير ديبيان والحزم", color = Mint, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { reload() }, modifier = Modifier.testTag("debian_refresh_btn")) {
                Text("حدّث", color = Mint, fontSize = 12.sp)
            }
        }

        Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(10.dp)) {
            val stateText = when (dstate) {
                is DState.Ready -> "ديبيان جاهز · ${pkgs.size} حزمة مثبتة · كاش apt: ${DebianTools.humanBytes(cacheBytes)}"
                is DState.Missing -> "ديبيان مش متثبت — تقدر تثبته بضغطة واحدة (محتاج ~700 ميجا)"
                is DState.Working -> "${dstate.phase} ${(dstate.progress * 100).toInt()}% ${dstate.detail}"
                is DState.Failed -> "فشل: ${dstate.msg}"
            }
            Text(stateText, color = Body, fontSize = 11.sp)
            if (dstate is DState.Working) {
                LinearProgressIndicator(progress = { dstate.progress }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (dstate !is DState.Ready) {
                    Button(
                        onClick = { Debian.install() },
                        enabled = dstate !is DState.Working,
                        colors = ButtonDefaults.buttonColors(containerColor = Mint),
                    ) { Text("ثبّت ديبيان", color = Ink, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                } else {
                    Button(
                        onClick = { pendingCmd = "تحديث قوائم الحزم" to "apt-get update" },
                        colors = ButtonDefaults.buttonColors(containerColor = Mint),
                    ) { Text("apt update", color = Ink, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                    Button(
                        onClick = {
                            scope.launch {
                                val freed = withContext(Dispatchers.IO) { DebianTools.cleanAptCache() }
                                statusMsg = "اتنضف كاش apt · وفّر ${DebianTools.humanBytes(freed)}"
                                reload()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = PanelHi),
                    ) { Text("نضّف الكاش", color = Amber, fontSize = 11.sp) }
                    Button(
                        onClick = {
                            scope.launch {
                                withContext(Dispatchers.IO) { Debian.ensureAptNet() }
                                statusMsg = "اتظبطت إعدادات DNS وIPv4 لـ apt"
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = PanelHi),
                    ) { Text("إصلاح DNS", color = Violet, fontSize = 11.sp) }
                }
            }
            if (procs.isNotEmpty()) {
                Text("عمليات شغالة (${procs.size}): " + procs.take(3).joinToString(" · "), color = Dim, fontSize = 9.sp, modifier = Modifier.padding(top = 4.dp))
            }
            if (statusMsg.isNotBlank()) {
                Text(statusMsg, color = Amber, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }

        if (dstate is DState.Ready) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = installInput,
                    onValueChange = { installInput = it },
                    label = { Text("تثبيت حزمة جديدة (مثلاً nmap)", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = {
                        val pkg = installInput.trim()
                        if (pkg.isNotEmpty()) pendingCmd = "تثبيت $pkg" to "apt-get update && apt-get install -y $pkg"
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Mint),
                ) { Text("تثبيت", color = Ink, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
            }

            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf("nmap", "python3", "git", "curl", "tcpdump", "jq", "openssh-client").forEach { quick ->
                    TextButton(onClick = {
                        pendingCmd = "تثبيت $quick" to "apt-get install -y $quick"
                    }) { Text("+ $quick", color = Violet, fontSize = 10.sp) }
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("ابحث في الحزم المثبتة (${pkgs.size})…", fontSize = 11.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                items(filtered, key = { it.name }) { pkg ->
                    Row(
                        Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(10.dp)).padding(9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(pkg.name, color = Mint, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                            Text("${pkg.version} · ${pkg.installedKb} KB", color = Dim, fontSize = 9.sp)
                            if (pkg.description.isNotBlank()) {
                                Text(pkg.description, color = Body2, fontSize = 10.sp, maxLines = 1)
                            }
                        }
                        TextButton(onClick = {
                            pendingCmd = "حذف ${pkg.name}" to "apt-get remove -y ${pkg.name}"
                        }) { Text("حذف", color = Danger, fontSize = 11.sp) }
                    }
                }
            }
        }
    }

    val p = pendingCmd
    if (p != null) {
        AlertDialog(
            onDismissRequest = { pendingCmd = null },
            containerColor = Panel,
            title = { Text(p.first, color = Mint, fontSize = 14.sp, fontWeight = FontWeight.Bold) },
            text = { Text("هيتبعت الأمر ده لترمينال ديبيان:\n\n${p.second}", color = Body2, fontSize = 11.sp, fontFamily = FontFamily.Monospace) },
            confirmButton = {
                Button(
                    onClick = {
                        val cmd = p.second
                        pendingCmd = null
                        installInput = ""
                        scope.launch(Dispatchers.IO) {
                            Session.shell = SysTools.Shell.DEBIAN
                            Session.start(SysTools.Shell.DEBIAN)
                            Session.runMine(cmd)
                        }
                        onOpenTerminal()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Mint),
                ) { Text("نفّذ في الطرفية", color = Ink, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { pendingCmd = null }) { Text("إلغاء", color = Dim, fontSize = 11.sp) }
            },
        )
    }
}
