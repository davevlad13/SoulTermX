package com.soultechnologies.soultermx.mind

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.soultechnologies.soultermx.Diag
import com.soultechnologies.soultermx.Env
import com.soultechnologies.soultermx.runner.RemoteToken
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import org.json.JSONObject

/**
 * Moving model bytes onto the phone. Which model, from where, how big and with which hash all
 * live in [ModelConfigs]; this file only downloads, verifies and keeps the file.
 * Everything here is his choice: the app works without a model (the tools and the Arabic
 * templates still answer), and the model adds free speech on top.
 */
object Models {

    private const val API_ROOT = "https://api.github.com"
    private const val USER_AGENT = "SoulTermX/1.0 (Android)"

    val catalog: List<ModelConfig> get() = ModelConfigs.catalog

    fun spec(id: String): ModelConfig? = ModelConfigs.byId(id)

    /** The selected config, always a real one: an unknown id falls back to the default base. */
    fun config(id: String = selected): ModelConfig = ModelConfigs.byId(id) ?: ModelConfigs.DEFAULT

    var selected by mutableStateOf(
        Env.app.getSharedPreferences("soultermx", Context.MODE_PRIVATE)
            .getString("model_id", "")
            ?.takeIf { id -> ModelConfigs.byId(id) != null }
            ?: ModelConfigs.DEFAULT.id
    )
        private set

    fun select(id: String) {
        selected = id
        Env.app.getSharedPreferences("soultermx", Context.MODE_PRIVATE).edit().putString("model_id", id).apply()
    }

    fun fileOf(spec: ModelConfig): File = File(Env.models, spec.fileName)

    /**
     * The model is installed only when the file is exactly the size the config declares.
     * The hash is checked once, when the download finishes, so a 400 MB re-hash is not paid on
     * every launch.
     */
    fun installed(spec: ModelConfig? = spec(selected)): File? {
        if (spec == null) return null
        val f = fileOf(spec)
        if (!f.exists()) return null
        if (spec.bytes > 0 && f.length() != spec.bytes) return null
        return f
    }

    /**
     * Copy a bundled model out of the APK once. The APK is signed by us, so the copy is trusted
     * by its exact size; a short copy is thrown away instead of being loaded.
     */
    fun extractBundled(spec: ModelConfig): File? {
        if (spec.assetName.isBlank()) return null
        val target = fileOf(spec)
        val part = File(target.path + ".part")
        return runCatching {
            target.parentFile?.mkdirs()
            if (part.exists()) part.delete()
            Env.app.assets.open(spec.assetName).use { input ->
                part.outputStream().use { out -> input.copyTo(out, 256 * 1024) }
            }
            val got = part.length()
            if (spec.bytes > 0 && got != spec.bytes) {
                part.delete()
                Diag.error("Model", "نسخة ${spec.assetName} من الـAPK ناقصة: $got بدل ${spec.bytes}")
                return null
            }
            if (target.exists()) target.delete()
            if (!part.renameTo(target)) {
                part.delete()
                return null
            }
            Diag.log("Model", "اتنقل ${spec.fileName} من الـAPK (${target.length() / 1048576} MB)")
            target
        }.getOrElse {
            Diag.error("Model", "فك ${spec.assetName} من الـAPK فشل", it)
            null
        }
    }

    /**
     * The file this phone can load right now. A bundled mind is copied out of the APK on the
     * first call and reused from filesDir after that.
     */
    fun ensure(spec: ModelConfig? = spec(selected)): File? {
        if (spec == null) return null
        installed(spec)?.let { return it }
        if (spec.assetName.isBlank()) return null
        return extractBundled(spec)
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
    fun download(spec: ModelConfig, onDone: (File?) -> Unit = {}) {
        if (downloading) return
        if (spec.url.isBlank() && spec.ghAsset.isBlank()) return   // nothing to fetch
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
                if (spec.bytes > 0 && have >= spec.bytes) have = 0L

                val opened = openSource(spec, have)
                conn = opened
                val code = conn.responseCode
                if (code !in 200..299) {
                    downloadNote = "الخادم رفض التنزيل (كود $code). جرّب تاني بعد شوية."
                    return@Thread
                }
                if (code == 200) have = 0L     // server ignored the range: start clean
                val total = if (spec.bytes > 0) spec.bytes
                else conn.contentLengthLong.let { if (it > 0) it + have else 0L }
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
                                if (total > 0) progress = (have.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                                downloadNote = if (total > 0)
                                    "بنزّل: ${have / 1048576} / ${total / 1048576} ميجا"
                                else "بنزّل: ${have / 1048576} ميجا"
                            }
                        }
                    }
                }
                val complete = if (spec.bytes > 0) part.length() == spec.bytes else part.length() > 0
                if (!complete) {
                    downloadNote = "التنزيل وقف قبل ما يخلص. اضغط تاني وهيكمل من مكانه."
                    return@Thread
                }
                if (spec.sha256.isNotBlank()) {
                    downloadNote = "بتأكد من الملف…"
                    val got = hashOf(part)
                    if (!got.equals(spec.sha256, ignoreCase = true)) {
                        part.delete()
                        progress = 0f
                        downloadedBytes = 0L
                        downloadNote = "الملف نزل مش مطابق للبصمة. امسحه ونزّله تاني."
                        Diag.error(
                            "Model",
                            "بصمة ${spec.fileName} مش مطابقة: المتوقع ${spec.sha256} واللي نزل $got",
                        )
                        return@Thread
                    }
                }
                if (target.exists()) target.delete()
                if (part.renameTo(target)) {
                    progress = 1f
                    downloadNote = "الموديل جاهز"
                    Diag.log("Model", "تم تنزيل ${spec.fileName} (${target.length() / 1048576} MB)")
                    onDone(target)
                    return@Thread
                }
                downloadNote = "التنزيل خلص بس الملف ماعرفتش أنقله. امسحه ونزّله تاني."
            } catch (t: Throwable) {
                Diag.error("Model", "فشل تنزيل الموديل", t)
                downloadNote = "التنزيل وقف: " + (t.message ?: t.javaClass.simpleName) + " — اضغط تاني وهيكمل من مكانه."
            } finally {
                runCatching { conn?.disconnect() }
                downloading = false
            }
        }.start()
    }

    /** The connection the bytes come from, already pointed at the file, with Range set for resume. */
    private fun openSource(spec: ModelConfig, have: Long): HttpURLConnection =
        if (spec.ghAsset.isNotBlank()) openPrivateRelease(spec, have) else openPublic(spec.url, have)

    /** A public url: plain GET, redirects followed, Range sent when the server can honour it. */
    private fun openPublic(raw: String, have: Long): HttpURLConnection {
        var url = URL(raw)
        var redirects = 0
        while (true) {
            val opened = url.openConnection() as HttpURLConnection
            opened.connectTimeout = 20_000
            opened.readTimeout = 30_000
            opened.instanceFollowRedirects = true
            opened.setRequestProperty("User-Agent", USER_AGENT)
            if (have > 0) opened.setRequestProperty("Range", "bytes=$have-")
            val code = opened.responseCode
            if (code in 300..399) {
                val loc = opened.getHeaderField("Location")
                opened.disconnect()
                if (loc == null || ++redirects > 5) throw IOException("too many redirects")
                url = URL(url, loc)
                continue
            }
            return opened
        }
    }

    /**
     * Our own private release, in two hops. The API answers 302 to a signed storage url, and the
     * token goes to api.github.com and nowhere else: the signed url carries its own authority, so
     * sending a credential to it because it arrived in a Location header would be a leak.
     *
     * The signed url lives minutes, so every attempt asks for a fresh one and then sends the Range
     * header to that, which is what keeps a dropped download resumable.
     */
    private fun openPrivateRelease(spec: ModelConfig, have: Long): HttpURLConnection {
        val id = assetId(spec) ?: throw IOException("asset ${spec.ghAsset} is not on ${spec.ghTag}")
        val request = apiRequest(
            "$API_ROOT/repos/${spec.ghOwner}/${spec.ghRepo}/releases/assets/$id",
            "application/octet-stream",
        )
        val code = request.responseCode
        val loc = request.getHeaderField("Location")
        request.disconnect()
        if (code !in 300..399) throw IOException("github answered $code, not a redirect to the file")
        if (loc == null) throw IOException("github sent no redirect")
        val signed = URL(loc)
        val host = signed.host ?: ""
        if (!host.endsWith(".githubusercontent.com")) throw IOException("refused host $host")
        return (signed.openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept-Encoding", "identity")
            if (have > 0) setRequestProperty("Range", "bytes=$have-")
        }
    }

    /** The asset id for the tag and file name in the config, resolved fresh so a re-upload is fine. */
    private fun assetId(spec: ModelConfig): Long? {
        val request = apiRequest(
            "$API_ROOT/repos/${spec.ghOwner}/${spec.ghRepo}/releases/tags/${spec.ghTag}",
            "application/vnd.github+json",
        )
        try {
            if (request.responseCode !in 200..299) return null
            val body = request.inputStream.bufferedReader().use { it.readText() }
            val assets = JSONObject(body).optJSONArray("assets") ?: return null
            for (i in 0 until assets.length()) {
                val asset = assets.getJSONObject(i)
                if (asset.optString("name") == spec.ghAsset) {
                    val id = asset.optLong("id", 0L)
                    return if (id > 0L) id else null
                }
            }
            return null
        } finally {
            runCatching { request.disconnect() }
        }
    }

    /** An api.github.com request. The only place the token is attached to anything. */
    private fun apiRequest(url: String, accept: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 30_000
            instanceFollowRedirects = false
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", accept)
            val token = RemoteToken.model()
            if (token.isNotEmpty()) setRequestProperty("Authorization", "Bearer $token")
        }

    fun delete(spec: ModelConfig) {
        runCatching { fileOf(spec).delete() }
        runCatching { File(fileOf(spec).path + ".part").delete() }
    }

    /** sha256 of a file, streamed: a 400 MB model is hashed without loading it into memory. */
    private fun hashOf(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { input ->
            val buf = ByteArray(256 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        val out = StringBuilder(64)
        for (b in md.digest()) out.append(String.format("%02x", b))
        return out.toString()
    }
}
