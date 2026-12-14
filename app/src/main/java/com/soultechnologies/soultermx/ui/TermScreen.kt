package com.soultechnologies.soultermx.ui

import android.webkit.WebView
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.soultechnologies.soultermx.mind.ShellExplainer
import com.soultechnologies.soultermx.radio.Target
import com.soultechnologies.soultermx.term.Session
import com.soultechnologies.soultermx.term.TermSurface
import com.soultechnologies.soultermx.tools.SysTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun TermScreen() {
    var web by remember { mutableStateOf<WebView?>(null) }
    var explainOpen by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val ctrl = TermSurface.Keys.ctrl

    LaunchedEffect(Unit) {
        Session.defaultOnce()
        withContext(Dispatchers.IO) { Session.start() }
        TermSurface.fit()
    }

    Column(Modifier.fillMaxSize().padding(8.dp).imePadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("الطرفية", color = Mint, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Spacer(Modifier.width(6.dp))
            Text(
                if (Session.mode == "pty") "pty" else if (Session.mode == "pipe") "أنبوبة" else "—",
                color = if (Session.mode == "pty") Mint else Amber, fontSize = 9.sp,
                modifier = Modifier.background(PanelHi, RoundedCornerShape(4.dp)).padding(horizontal = 4.dp, vertical = 1.dp)
            )
            val pinned = Target.line()
            if (pinned.isNotBlank()) {
                Spacer(Modifier.width(6.dp))
                Text(pinned, color = Violet, fontSize = 9.sp, maxLines = 1)
            }
            Spacer(Modifier.weight(1f))
            TextButton(
                onClick = { TermSurface.setFontSize(TermSurface.fontSizePx - 1) },
                modifier = Modifier.testTag("term_font_dec"),
            ) { Text("A-", color = Dim, fontSize = 11.sp) }
            TextButton(
                onClick = { TermSurface.setFontSize(TermSurface.fontSizePx + 1) },
                modifier = Modifier.testTag("term_font_inc"),
            ) { Text("A+", color = Dim, fontSize = 11.sp) }
            TextButton(
                onClick = { explainOpen = true },
                modifier = Modifier.testTag("term_explain_btn"),
            ) { Text("اشرحلي", color = Amber, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
            TextButton(onClick = { Session.clear(); TermSurface.clearPage() }) {
                Text("امسح", color = Dim, fontSize = 11.sp)
            }
        }

        // Multi-tab session strip
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Session.tabs.forEach { t ->
                val active = Session.activeTabId == t.id
                Row(
                    Modifier
                        .background(if (active) PanelHi else Panel, RoundedCornerShape(8.dp))
                        .clickable {
                            Session.switchTab(t.id)
                            scope.launch(Dispatchers.IO) { Session.start(t.shell) }
                        }
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(t.title, color = if (active) Mint else Dim, fontSize = 10.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
                    if (t.id != "main") {
                        Spacer(Modifier.width(5.dp))
                        Text(
                            "✕",
                            color = Danger,
                            fontSize = 10.sp,
                            modifier = Modifier.clickable { Session.closeTab(t.id) }
                        )
                    }
                }
            }
            Text(
                "+ تبويب",
                color = Violet,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .background(Panel, RoundedCornerShape(8.dp))
                    .clickable {
                        val t = Session.newTab(Session.shell)
                        scope.launch(Dispatchers.IO) { Session.start(t.shell) }
                    }
                    .padding(horizontal = 9.dp, vertical = 4.dp)
                    .testTag("term_new_tab_btn"),
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            SysTools.Shell.values().forEach { s ->
                val on = Session.shell == s
                Text(
                    s.ar,
                    color = if (on) Ink else Dim,
                    fontSize = 11.sp,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier
                        .background(if (on) shellColor(s) else Panel, RoundedCornerShape(6.dp))
                        .clickable {
                            if (Session.shell != s) {
                                Session.shell = s
                                TermSurface.clearPage()
                                scope.launch(Dispatchers.IO) { Session.start(s) }
                            }
                        }
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                )
            }
            Spacer(Modifier.weight(1f))
            val last = Session.history.lastOrNull()
            if (last != null) {
                Text(
                    "${last.author.ar} · ${last.command.take(18)}",
                    color = Dim, fontSize = 9.sp, fontFamily = FontFamily.Monospace
                )
                Spacer(Modifier.width(4.dp))
                Session.lastExit?.let {
                    Text(
                        Session.exitLabel(it),
                        color = Color(Session.chipColor(it)), fontSize = 9.sp,
                        modifier = Modifier.background(PanelHi, RoundedCornerShape(4.dp)).padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }
        }

        if (Session.notice.isNotBlank()) {
            Text(
                Session.notice,
                color = Amber, fontSize = 10.sp, lineHeight = 14.sp,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                    .background(PanelHi, RoundedCornerShape(8.dp)).padding(7.dp)
            )
        }

        Box(
            Modifier.weight(1f).fillMaxWidth().padding(top = 6.dp)
                .background(Ink, RoundedCornerShape(8.dp))
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { c ->
                    runCatching { TermSurface.attach(c) }.getOrElse { e ->
                        android.widget.TextView(c).apply {
                            text = "مفيش WebView على الجهاز ده: ${e.message}"
                            setTextColor(0xFFFFC46B.toInt())
                            textSize = 11f
                        }
                    }.also { v -> if (v is WebView) web = v }
                },
                update = { }
            )
        }

        Row(
            Modifier.fillMaxWidth().padding(top = 6.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Key("Ctrl", active = ctrl) { TermSurface.Keys.ctrl = !ctrl }
            Key("Esc") { Session.onInput(byteArrayOf(0x1b)) }
            Key("Tab") { Session.onInput(byteArrayOf(0x09)) }
            Key("|") { Session.onInput("|".toByteArray()) }
            Key("/") { Session.onInput("/".toByteArray()) }
            Key("~") { Session.onInput("~".toByteArray()) }
            Key("-") { Session.onInput("-".toByteArray()) }
            Key("^C") { Session.onInput(byteArrayOf(0x03)) }
            Key("^D") { Session.onInput(byteArrayOf(0x04)) }
            Key("^O") { Session.onInput(byteArrayOf(0x0f)) }
            Key("^X") { Session.onInput(byteArrayOf(0x18)) }
            Key("^Z") { Session.onInput(byteArrayOf(0x1a)) }
            Key("←") { Session.onInput(byteArrayOf(0x1b, 0x5b, 0x44)) }
            Key("↑") { Session.onInput(byteArrayOf(0x1b, 0x5b, 0x41)) }
            Key("↓") { Session.onInput(byteArrayOf(0x1b, 0x5b, 0x42)) }
            Key("→") { Session.onInput(byteArrayOf(0x1b, 0x5b, 0x43)) }
        }

        if (Session.running) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                    .background(Danger, RoundedCornerShape(10.dp))
                    .clickable { Session.stop() }
                    .padding(horizontal = 12.dp, vertical = 9.dp)
            ) {
                Text("اقفل الأمر اللي شغال", color = Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Text("Ctrl-C وبعده SIGTERM", color = Ink, fontSize = 9.sp)
            }
        }
    }

    if (explainOpen) {
        TerminalExplainDialog(onDismiss = { explainOpen = false })
    }
}

@Composable
private fun TerminalExplainDialog(onDismiss: () -> Unit) {
    var cmdDraft by remember { mutableStateOf(Session.history.lastOrNull()?.command ?: "") }
    val outputSummary = remember {
        ShellExplainer.summarizeOutput(Session.stripAnsi(Session.scrollback()))
    }
    val exp = remember(cmdDraft) { ShellExplainer.explain(cmdDraft) }
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Panel,
        title = { Text("مُعلّم الشل والملخص الفوري", color = Mint, fontWeight = FontWeight.Bold, fontSize = 15.sp) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("ملخص آخر مخرج على الشاشة:", color = Violet, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(
                    outputSummary,
                    color = Body2,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    modifier = Modifier.fillMaxWidth().background(PanelHi, RoundedCornerShape(8.dp)).padding(8.dp),
                )

                Text("افحص أو اشرح أي أمر:", color = Violet, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = cmdDraft,
                    onValueChange = { cmdDraft = it },
                    placeholder = { Text("مثلاً: nmap -sV -p 80,443 192.168.1.1", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (cmdDraft.isNotBlank()) {
                    Column(
                        Modifier.fillMaxWidth().background(PanelHi, RoundedCornerShape(8.dp)).padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(exp.riskLabel, color = if (exp.riskLevel >= 2) Danger else if (exp.riskLevel == 1) Amber else Mint, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Text(exp.summary, color = Body, fontSize = 11.sp)
                        exp.flags.forEach { (f, d) ->
                            Text("• $f: $d", color = Dim, fontSize = 10.sp, lineHeight = 14.sp)
                        }
                        Text(exp.impactPreview, color = Body2, fontSize = 10.sp, lineHeight = 14.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        exp.dryRunCommand?.let { dry ->
                            Button(
                                onClick = {
                                    scope.launch(Dispatchers.IO) { Session.runMine(dry) }
                                    onDismiss()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Amber),
                            ) { Text("معاينة آمنة", color = Ink, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                        }
                        Button(
                            onClick = {
                                scope.launch(Dispatchers.IO) { Session.runMine(cmdDraft) }
                                onDismiss()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Mint),
                        ) { Text("نفّذ الأمر", color = Ink, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("إغلاق", color = Mint, fontSize = 12.sp) }
        },
    )
}

@Composable
private fun Key(label: String, active: Boolean = false, onTap: () -> Unit) {
    Text(
        label,
        color = if (active) Ink else Mint,
        fontSize = 11.sp,
        modifier = Modifier
            .background(if (active) Mint else PanelHi, RoundedCornerShape(6.dp))
            .clickable { onTap() }
            .padding(horizontal = 8.dp, vertical = 6.dp)
    )
}

private fun shellColor(s: SysTools.Shell): Color =
    if (s == SysTools.Shell.DEBIAN) Violet else Mint

