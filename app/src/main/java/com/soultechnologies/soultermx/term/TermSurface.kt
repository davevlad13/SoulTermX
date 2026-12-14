package com.soultechnologies.soultermx.term

import android.annotation.SuppressLint
import android.content.Context
import android.util.Base64
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The terminal widget, kept alive across tabs.
 *
 * The screen used to build the WebView inside the tab's own composition, so leaving the tab threw
 * it away: xterm.js keeps its scrollback in the page's memory, so that scrollback died with the
 * view, and with the tab gone the session had nowhere to deliver output. He came back to an empty
 * terminal and lost what he was doing.
 *
 * One WebView per process now, with its own pump thread. Output keeps landing in it whether the tab
 * is open or not, and re-entering the tab re-attaches the same widget, scrollback and all. Only a
 * process death rebuilds it, and then [TermSurface.replay] repaints what was on screen from the
 * session's own buffer.
 */
object TermSurface {

    /** How much unsent output is held while no widget exists yet. */
    private const val MAX_PENDING = 400_000

    private val pending = StringBuilder()
    private var pump: Thread? = null
    private var web: WebView? = null

    @Volatile private var loaded = false
    @Volatile private var replay: String = ""
    var fontSizePx by mutableStateOf(12)
        private set

    /** Ctrl is armed from the key row and consumed by the next keystroke. Outlives the tab. */
    object Keys {
        var ctrl by mutableStateOf(false)
    }

    /** Everything the session emits, whether or not the tab is on screen. */
    fun push(text: String) {
        if (text.isEmpty()) return
        synchronized(pending) {
            pending.append(text)
            if (pending.length > MAX_PENDING) pending.delete(0, pending.length - MAX_PENDING)
        }
    }

    /** The one widget. Created on the first visit to the tab and kept until the process ends. */
    fun attach(ctx: Context): WebView = synchronized(this) {
        val w = web ?: build(ctx).also {
            web = it
            startPump()
        }
        // Compose detaches the view when the screen leaves, but if anything still holds it (a
        // re-created activity, a test harness), take it back before handing it out again.
        (w.parent as? android.view.ViewGroup)?.removeView(w)
        w
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun build(ctx: Context): WebView = WebView(ctx).apply {
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        )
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
        // What was on screen before this widget existed: the live session's own buffer when the
        // process survived, the file on disk when it did not.
        replay = Session.scrollback().ifBlank { Session.savedScrollback() }
        webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                loaded = true
                if (fontSizePx != 12) {
                    view?.evaluateJavascript("Term.setFontSize($fontSizePx)", null)
                }
            }
        }
        addJavascriptInterface(Bridge(), "AndroidTerm")
        loadUrl("file:///android_asset/term/index.html")
    }

    /**
     * One thread for the life of the widget: repaint once when the page is ready, then keep pushing
     * whatever the session emits. Nothing is dropped while he is on another tab.
     */
    private fun startPump() {
        if (pump != null) return
        pump = Thread {
            var repainted = false
            while (true) {
                val w = web ?: break
                if (loaded) {
                    if (!repainted) {
                        val back = replay
                        replay = ""
                        if (back.isNotEmpty()) write(w, back)
                        repainted = true
                    }
                    val chunk = synchronized(pending) {
                        if (pending.isEmpty()) "" else {
                            val s = pending.toString()
                            pending.setLength(0)
                            s
                        }
                    }
                    if (chunk.isNotEmpty()) write(w, chunk)
                }
                Thread.sleep(40)
            }
        }.also {
            it.isDaemon = true
            it.start()
        }
    }

    private fun write(w: WebView, text: String) {
        val b64 = Base64.encodeToString(text.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        w.post { runCatching { w.evaluateJavascript("Term.write('$b64')", null) } }
    }

    /** Wipe the page, for the امسح button and for a switch to the other shell. */
    fun clearPage() {
        val w = web ?: return
        w.post { runCatching { w.evaluateJavascript("Term.clear()", null) } }
    }

    fun clearAndWrite(text: String) {
        synchronized(pending) { pending.setLength(0) }
        val w = web ?: return
        val b64 = Base64.encodeToString(text.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        w.post {
            runCatching {
                w.evaluateJavascript("Term.clear(); Term.write('$b64');", null)
            }
        }
    }

    fun setFontSize(px: Int) {
        val clamped = px.coerceIn(9, 22)
        fontSizePx = clamped
        val w = web ?: return
        w.post { runCatching { w.evaluateJavascript("Term.setFontSize($clamped)", null) } }
    }

    fun fit() {
        val w = web ?: return
        w.post { runCatching { w.evaluateJavascript("Term.fit()", null) } }
    }

    /**
     * Throw the widget away so the next [attach] builds a new one. Not used on the phone: only a
     * test needs a clean widget between cases, since this object outlives any one activity.
     */
    fun reset() {
        synchronized(this) {
            val w = web ?: return
            (w.parent as? ViewGroup)?.removeView(w)
            runCatching { w.destroy() }
            web = null
            loaded = false
            replay = ""
            synchronized(pending) { pending.setLength(0) }
            pump = null
        }
    }

    /** What the widget says back: keystrokes in, window size out. */
    private class Bridge {

        @JavascriptInterface
        fun input(b64: String) {
            val bytes = runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrNull() ?: return
            if (Keys.ctrl && bytes.size == 1) {
                val ch = bytes[0].toInt() and 0xff
                val upper = Character.toUpperCase(ch.toChar()).code
                if (upper in 'A'.code..'Z'.code || ch == '['.code || ch == ' '.code) {
                    Keys.ctrl = false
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
}
