package com.soultechnologies.soultermx.mind

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.soultechnologies.soultermx.Diag
import com.soultechnologies.soultermx.Env
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL

/**
 * One model on disk, downloaded once over Wi-Fi and then used offline forever.
 * Everything here is his choice: the app works without a model (the tools and the
 * Arabic templates still answer), and the model adds free speech on top.
 */
data class ModelSpec(
    val id: String,
    val title: String,
    val file: String,
    val url: String,
    val approxBytes: Long,
    val note: String,
    val ctx: Int,
    /** Qwen3 thinks before it answers unless the prompt opens a closed think block. */
    val noThink: Boolean = false,
)

object Models {

    // Only models with the refusal training removed: the mind must not refuse what he asks
    // for, and a standard instruct model would. Sizes are the real file sizes on disk.
    val catalog = listOf(
        ModelSpec(
            id = "qwen3_06b_abl",
            title = "Qwen3 0.6B Q4 - uncensored (abliterated)",
            file = "qwen3-0.6b-abliterated.Q4_K_M.gguf",
            url = "https://huggingface.co/mradermacher/Qwen3-0.6B-abliterated-GGUF/resolve/main/Qwen3-0.6B-abliterated.Q4_K_M.gguf",
            approxBytes = 396_704_896L,
            note = "Default. 397 MB on disk, about 0.45 GB of RAM loaded. One model for both routing and talking, thinking off.",
            ctx = 2048,
            noThink = true,
        ),
        ModelSpec(
            id = "qwen05_abl",
            title = "Qwen2.5 0.5B Q4 - uncensored (abliterated)",
            file = "qwen2.5-0.5b-instruct-abliterated.Q4_K_M.gguf",
            url = "https://huggingface.co/mradermacher/Qwen2.5-0.5B-Instruct-abliterated-GGUF/resolve/main/Qwen2.5-0.5B-Instruct-abliterated.Q4_K_M.gguf",
            approxBytes = 397_808_512L,
            note = "The fast mouth. Too small to route on its own: keep it as the second model if you want the talker smaller.",
            ctx = 2048,
        ),
        ModelSpec(
            id = "qwen15_abl",
            title = "Qwen2.5 1.5B Q4 - uncensored (abliterated)",
            file = "qwen2.5-1.5b-instruct-abliterated.Q4_K_M.gguf",
            url = "https://huggingface.co/mradermacher/Qwen2.5-1.5B-Instruct-abliterated-GGUF/resolve/main/Qwen2.5-1.5B-Instruct-abliterated.Q4_K_M.gguf",
            approxBytes = 986_049_088L,
            note = "986 MB on disk, about 1.1 GB of RAM loaded. Better Arabic, slower, and tight on a 4 GB phone.",
            ctx = 1536,
        ),
    )

    fun spec(id: String): ModelSpec? = catalog.firstOrNull { it.id == id }

    var selected by mutableStateOf(
        Env.app.getSharedPreferences("soultermx", Context.MODE_PRIVATE).getString("model_id", "")?.takeIf { id ->
            catalog.any { it.id == id }
        } ?: catalog.first().id
    )
        private set

    fun select(id: String) {
        selected = id
        Env.app.getSharedPreferences("soultermx", Context.MODE_PRIVATE).edit().putString("model_id", id).apply()
    }

    fun fileOf(spec: ModelSpec): File = File(Env.models, spec.file)

    fun installed(spec: ModelSpec? = spec(selected)): File? {
        if (spec == null) return null
        val f = fileOf(spec)
        return if (f.exists() && f.length() > spec.approxBytes / 2) f else null
    }

    var downloading by mutableStateOf(false)
        private set
    var progress by mutableStateOf(0f)
        private set
    var downloadedBytes by mutableStateOf(0L)
        private set
    var downloadNote by mutableStateOf("")
        private set

    /** Resumable download: the phone keeps the bytes it already has if the connection drops. */
    fun download(spec: ModelSpec, onDone: (File?) -> Unit = {}) {
        if (downloading) return
        downloading = true
        progress = 0f
        downloadedBytes = 0L
        downloadNote = "بيبدأ التنزيل…"
        Thread {
            var conn: HttpURLConnection? = null
            try {
                val target = fileOf(spec)
                val part = File(target.path + ".part")
                var have = if (part.exists()) part.length() else 0L
                if (have >= spec.approxBytes) have = 0L

                var url = URL(spec.url)
                var redirects = 0
                var opened: HttpURLConnection
                while (true) {
                    opened = (url.openConnection() as HttpURLConnection).apply {
                        connectTimeout = 20_000
                        readTimeout = 30_000
                        instanceFollowRedirects = true
                        setRequestProperty("User-Agent", "SoulTermX/1.0 (Android)")
                        if (have > 0) setRequestProperty("Range", "bytes=$have-")
                    }
                    val code = opened.responseCode
                    if (code in 300..399) {
                        val loc = opened.getHeaderField("Location") ?: break
                        url = URL(url, loc)
                        opened.disconnect()
                        if (++redirects > 5) break
                        continue
                    }
                    break
                }
                conn = opened
                val code = conn.responseCode
                if (code !in 200..299) {
                    downloadNote = "الخادم رفض التنزيل (كود $code). جرّب تاني بعد شوية."
                    return@Thread
                }
                if (code == 200) have = 0L     // server ignored the range: start clean
                val total = conn.contentLengthLong.let { if (it > 0) it + have else spec.approxBytes }
                RandomAccessFile(part, "rw").use { raf ->
                    raf.seek(have)
                    conn.inputStream.use { input ->
                        val buf = ByteArray(128 * 1024)
                        var lastUi = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            raf.write(buf, 0, n)
                            have += n
                            downloadedBytes = have
                            val now = System.currentTimeMillis()
                            if (now - lastUi > 250) {
                                lastUi = now
                                progress = (have.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                                downloadNote = "بنزّل: ${have / 1048576} / ${total / 1048576} ميجا"
                            }
                        }
                    }
                }
                if (part.length() > spec.approxBytes / 2) {
                    if (target.exists()) target.delete()
                    if (part.renameTo(target)) {
                        progress = 1f
                        downloadNote = "الموديل جاهز"
                        Diag.log("Model", "تم تنزيل ${spec.file} (${target.length() / 1048576} MB)")
                        onDone(target)
                        return@Thread
                    }
                }
                downloadNote = "التنزيل وقف قبل ما يخلص. اضغط تاني وهيكمل من مكانه."
            } catch (t: Throwable) {
                Diag.error("Model", "فشل تنزيل الموديل", t)
                downloadNote = "التنزيل وقف: " + (t.message ?: t.javaClass.simpleName) + " — اضغط تاني وهيكمل من مكانه."
            } finally {
                runCatching { conn?.disconnect() }
                downloading = false
            }
        }.start()
    }

    fun delete(spec: ModelSpec) {
        runCatching { fileOf(spec).delete() }
        runCatching { File(fileOf(spec).path + ".part").delete() }
    }
}
