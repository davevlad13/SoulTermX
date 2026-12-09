package com.soultechnologies.soultermx.ui

import android.annotation.SuppressLint
import android.util.Base64
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.soultechnologies.soultermx.term.Session
import com.soultechnologies.soultermx.tools.SysTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The terminal he asked for: one screen, one session, shared with the mind.
 *
 * The window itself is a real terminal widget (xterm.js, MIT, vendored in assets), fed from the
 * pty, so escape sequences, colours, cursor movement, Ctrl keys and full-screen programs work the
 * same way they do in any other terminal. What it is not: a text field pretending to be one.
 *
 * The strip above it is the part the widget cannot say: which shell, whether it is a real pty or the
 * piped fallback, who ran the last command and how it ended.
 */
@Composable
fun TermScreen() {
    var ctrl by remember { mutableStateOf(false) }
    var web by remember { mutableStateOf<WebView?>(null) }
    val pending = remember { StringBuilder() }
    val scope = rememberCoroutineScope()

    // The sink goes in first: the shell's first bytes are its prompt, and they arrive as soon as it
    // starts, so nothing may start it before there is somewhere for that output to land.
    DisposableEffect(Unit) {
        Session.sink = { text -> synchronized(pending) { pending.append(text) } }
        onDispose { Session.sink = null }
    }

    LaunchedEffect(Unit) {
        Session.defaultOnce()
        // The shell starts when the tab opens, so the prompt is on screen before he types.
        // Off the main thread: starting it touches the filesystem and the JNI pty.
        withContext(Dispatchers.IO) { Session.start() }
        while (true) {
            delay(40)
            val chunk = synchronized(pending) {
                val s = pending.toString()
                pending.setLength(0)
                s
            }
            if (chunk.isNotEmpty()) {
                val b64 = Base64.encodeToString(chunk.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
                web?.post { web?.evaluateJavascript("Term.write('$b64')", null) }
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("الطرفية", color = Mint, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Spacer(Modifier.width(6.dp))
            Text(
                if (Session.mode == "pty") "pty" else if (Session.mode == "pipe") "أنبوبة" else "—",
                color = if (Session.mode == "pty") Mint else Amber, fontSize = 9.sp,
                modifier = Modifier.background(PanelHi, RoundedCornerShape(4.dp)).padding(horizontal = 4.dp, vertical = 1.dp)
            )
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { Session.clear(); web?.post { web?.evaluateJavascript("Term.clear()", null) } }) {
                Text("امسح", color = Dim, fontSize = 11.sp)
            }
        }

        // Which side, and what ran last on it.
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
                                web?.post { web?.evaluateJavascript("Term.clear()", null) }
                                // The other side gets its own session, and it starts now too.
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
                .background(Color(0xFF0B1020), RoundedCornerShape(8.dp))
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { c ->
                    runCatching { terminal(c, { ctrl }, { ctrl = false }) }.getOrElse { e ->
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

        // Ctrl, Esc, Tab and the arrows, because a phone keyboard has none of them and nano needs
        // Ctrl-O to save and Ctrl-X to leave.
        Row(
            Modifier.fillMaxWidth().padding(top = 6.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Key("Ctrl", active = ctrl) { ctrl = !ctrl }
            Key("Esc") { Session.onInput(byteArrayOf(0x1b)) }
            Key("Tab") { Session.onInput(byteArrayOf(0x09)) }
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
}

@SuppressLint("SetJavaScriptEnabled")
private fun terminal(
    c: android.content.Context,
    ctrlNow: () -> Boolean,
    onCtrlUsed: () -> Unit,
): WebView = WebView(c).apply {
    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    setBackgroundColor(0xFF0B1020.toInt())
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    settings.allowFileAccess = true
    // The widget's own scripts load from the same asset directory; nothing here reaches the network.
    @Suppress("DEPRECATION")
    settings.allowFileAccessFromFileURLs = true
    settings.textZoom = 100
    settings.builtInZoomControls = false
    settings.displayZoomControls = false
    isVerticalScrollBarEnabled = false
    overScrollMode = android.view.View.OVER_SCROLL_NEVER
    settings.loadWithOverviewMode = false
    settings.useWideViewPort = false
    webViewClient = WebViewClient()
    addJavascriptInterface(Bridge(ctrlNow, onCtrlUsed), "AndroidTerm")
    loadUrl("file:///android_asset/term/index.html")
}

/** What the widget says back: keystrokes in, window size out. */
private class Bridge(private val ctrlNow: () -> Boolean, private val used: () -> Unit) {

    @JavascriptInterface
    fun input(b64: String) {
        val bytes = runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrNull() ?: return
        if (ctrlNow() && bytes.size == 1) {
            val ch = bytes[0].toInt() and 0xff
            val upper = Character.toUpperCase(ch.toChar()).code
            if (upper in 'A'.code..'Z'.code || ch == '['.code || ch == ' '.code) {
                used()
                Session.onInput(byteArrayOf((upper and 0x1f).toByte()))
                return
            }
        }
        Session.onInput(bytes)
    }

    @JavascriptInterface
    fun resize(rows: Int, cols: Int) {
        Session.resize(rows, cols)
    }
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
