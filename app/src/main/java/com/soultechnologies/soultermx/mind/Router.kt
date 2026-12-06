package com.soultechnologies.soultermx.mind

import org.json.JSONObject

/**
 * Two ways to understand him, in this order.
 *
 * First a small deterministic matcher: the commands he gives every day ("امسح",
 * "اللي شايفه", "نفذ ...") are recognised instantly with no model, so the app answers
 * in the time it takes to draw a line. Then, for everything else, the model reads the
 * sentence and picks a tool, with the grammar forcing a well-formed call.
 */
object Router {

    data class Call(val tool: String, val args: JSONObject)

    private fun call(tool: String, vararg pairs: Pair<String, Any>): Call {
        val o = JSONObject()
        pairs.forEach { (k, v) -> o.put(k, v) }
        return Call(tool, o)
    }

    fun fast(text: String): Call? {
        val t = Arabic.normalize(text)
        if (t.isBlank()) return null

        // An explicit shell line wins over everything: "$ ls -la"
        val raw = text.trim()
        if (raw.startsWith("$")) return call("shell_run", "command" to raw.drop(1).trim())

        fun after(vararg keys: String): String {
            for (k in keys) {
                val i = t.indexOf(k)
                if (i >= 0) {
                    val tail = text.trim().substring(minOf(text.trim().length, i + k.length)).trim()
                    return tail.removePrefix(":").trim()
                }
            }
            return ""
        }

        when {
            t.contains("ديبيان") || t.contains("debian") -> {
                val cmd = after("ديبيان", "debian").ifBlank { "ls -la" }
                return call("debian_run", "command" to cmd)
            }
            t.startsWith("نفذ") || t.startsWith("نفّذ") -> {
                val cmd = text.trim().removePrefix("نفذ").removePrefix("نفّذ").trim()
                return call("shell_run", "command" to cmd.ifBlank { "id" })
            }
            t.startsWith("راقب") -> {
                val ssid = after("راقب").ifBlank { return null }
                return call("radio_watch", "ssid" to ssid)
            }
            t.startsWith("اشرح") -> {
                val target = after("اشرح").ifBlank { return null }
                return call("radio_explain", "target" to target)
            }
            t.contains("امسح") || t.contains("سكان") || t.contains("scan") || t.contains("مسح") ->
                return call("radio_scan", "seconds" to 15)
            t.contains("ايه الجديد") || t.contains("الفرق") || t.contains("ظهر جديد") ->
                return call("radio_diff", "minutes" to 60)
            (t.contains("تاريخ") && t.contains("جهاز")) || t.contains("اجهزه اتشافت") ->
                return call("radio_device_history", "limit" to 20)
            t.contains("تاريخ") || t.contains("قبل كده") ->
                return call("radio_network_history", "limit" to 20)
            t.contains("الاجهزه") || t.contains("اجهزه") || t.contains("الموبايلات") || t.contains("مين حواليا") ->
                return call("radio_devices", "limit" to 20)
            t.contains("اللي شايفه") || t.contains("شايف ايه") || t.contains("حواليا دلوقتي") || t.contains("دلوقتي حواليا") ->
                return call("radio_now")
            t.contains("البطاريه") || t.contains("الرام") || t.contains("المساحه") || t.contains("معلومات الجهاز") ->
                return call("device_info")
            t.contains("التطبيقات") || t.contains("برامج") ->
                return call("apps_list", "query" to "")
            t.contains("المهارات") || t.contains("اتعلمت ايه") ->
                return call("skills_list")
            t.contains("السجل") || t.contains("عملت ايه") ->
                return call("log_recent", "limit" to 15)
            t.contains("صدّر") || t.contains("تصدير") || t.contains("wigle") ->
                return call("radio_export")
            else -> return null
        }
    }

    /** Turn the model's text into a call, or null when it decided no tool fits. */
    fun fromModel(raw: String): Call? {
        val json = Prompt.extractJson(raw) ?: return null
        return runCatching {
            val o = JSONObject(json)
            val tool = o.optString("tool", "none")
            if (tool.isBlank() || tool == "none") return null
            val args = o.optJSONObject("args") ?: JSONObject()
            Call(tool, args)
        }.getOrNull()
    }
}
