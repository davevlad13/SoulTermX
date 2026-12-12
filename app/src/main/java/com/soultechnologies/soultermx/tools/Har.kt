package com.soultechnologies.soultermx.tools

import org.json.JSONArray
import org.json.JSONObject

/** Item 100, the export half: the recorded requests as a HAR file any browser or Wireshark reads. */
object Har {

    fun build(
        hits: List<ProxyCore.Hit>,
        bodies: List<Triple<String, String, String>> = emptyList(),
        version: String = "SoulTermX",
    ): String {
        val entries = JSONArray()
        for (h in hits) {
            val entry = JSONObject()
                .put("startedDateTime", java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", java.util.Locale.US).format(java.util.Date()))
                .put("time", h.ms)
                .put("request", JSONObject()
                    .put("method", h.method)
                    .put("url", (if (h.tunnel) "https://" else "http://") + h.host + h.path)
                    .put("httpVersion", "HTTP/1.1")
                    .put("headers", JSONArray())
                    .put("queryString", JSONArray())
                    .put("cookies", JSONArray())
                    .put("headersSize", -1)
                    .put("bodySize", -1))
                .put("response", JSONObject()
                    .put("status", h.status)
                    .put("statusText", "")
                    .put("httpVersion", "HTTP/1.1")
                    .put("headers", JSONArray())
                    .put("cookies", JSONArray())
                    .put("content", JSONObject().put("size", h.bytes).put("mimeType", if (h.tunnel) "application/octet-stream" else "text/plain"))
                    .put("redirectURL", "")
                    .put("headersSize", -1)
                    .put("bodySize", h.bytes))
                .put("cache", JSONObject())
                .put("timings", JSONObject().put("send", 0).put("wait", h.ms).put("receive", 0))
                .put("comment", if (h.tunnel) "CONNECT tunnel: bytes seen, content not decrypted" else "")
            // Content only where the bridge really terminated TLS; the key is "METHOD host/path".
            val key = h.method + " " + h.host + h.path
            bodies.firstOrNull { it.first == key }?.let { body ->
                entry.getJSONObject("response").getJSONObject("content").put("text", body.third)
            }
            entries.put(entry)
        }
        return JSONObject()
            .put("log", JSONObject()
                .put("version", "1.2")
                .put("creator", JSONObject().put("name", version).put("version", "1"))
                .put("entries", entries))
            .toString(2)
    }

    fun write(dir: java.io.File, hits: List<ProxyCore.Hit>, bodies: List<Triple<String, String, String>> = emptyList()): String? = runCatching {
        dir.mkdirs()
        val f = java.io.File(dir, "har-" + System.currentTimeMillis() + ".har")
        f.writeText(build(hits, bodies))
        f.path
    }.getOrNull()
}
