package com.soultechnologies.soultermx.control

import com.soultechnologies.soultermx.mind.VoiceNotes
import com.soultechnologies.soultermx.mind.Workspaces
import com.soultechnologies.soultermx.tools.DnsVpnService
import org.json.JSONArray
import org.json.JSONObject

/**
 * Unified JSON backup & restore covering Control profiles, AI Workspaces, Voice Notes,
 * and blocked DNS domains. Works cleanly via Android SAF (no legacy /sdcard perms required).
 */
object BackupManager {

    private const val SCHEMA = 1

    fun exportFullJson(): String {
        val blocked = JSONArray().apply { DnsVpnService.blockedList().forEach { put(it) } }
        return JSONObject().apply {
            put("schema", SCHEMA)
            put("exportedAt", System.currentTimeMillis())
            put("activeProfileId", Control.activeId)
            put("testProfile", JSONObject(Control.encode(Control.testProfile)))
            put("releaseProfile", JSONObject(Control.encode(Control.releaseProfile)))
            put("workspaces", Workspaces.exportJson())
            put("voiceNotes", VoiceNotes.exportJson())
            put("dnsBlocked", blocked)
        }.toString(2)
    }

    data class RestoreReport(val ok: Boolean, val summary: String)

    fun importFullJson(raw: String): RestoreReport = runCatching {
        val root = JSONObject(raw)
        var restored = 0

        // Support importing either a full backup bundle OR a single Profile JSON
        if (!root.has("schema") && root.has("systemPrompt")) {
            val singleOk = Control.importInto(raw)
            return if (singleOk) RestoreReport(true, "تم استرجاع البروفايل بنجاح")
            else RestoreReport(false, "تعذر قراءة ملف البروفايل")
        }

        root.optJSONObject("testProfile")?.let {
            if (Control.importInto(it.toString())) restored++
        }
        root.optJSONObject("releaseProfile")?.let {
            if (Control.importInto(it.toString())) restored++
        }
        root.optString("activeProfileId", "").takeIf { it.isNotBlank() }?.let {
            Control.select(it)
        }
        root.optJSONArray("workspaces")?.let { arr ->
            Workspaces.importJson(arr)
            restored++
        }
        root.optJSONArray("voiceNotes")?.let { arr ->
            if (VoiceNotes.importJson(arr)) restored++
        }
        root.optJSONArray("dnsBlocked")?.let { arr ->
            for (i in 0 until arr.length()) {
                val d = arr.optString(i, "").trim()
                if (d.isNotBlank()) DnsVpnService.blockDomain(d)
            }
            restored++
        }
        RestoreReport(restored > 0, if (restored > 0) "تم استرجاع النسخة الشاملة ($restored أقسام)" else "الملف فاضي")
    }.getOrElse {
        RestoreReport(false, "ملف غير صالح: ${it.message ?: it.javaClass.simpleName}")
    }
}
