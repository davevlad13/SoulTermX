package com.soultechnologies.soultermx.mind

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.soultechnologies.soultermx.Env
import org.json.JSONArray
import org.json.JSONObject

/**
 * Isolated project workspaces so conversations, notes, and audit results stay organized by task
 * (e.g. "عام", "شبكة المكتب", "سيرفر الاختبار") instead of mixing into one endless stream.
 */
object Workspaces {

    data class Workspace(
        val id: String,
        val name: String,
        val note: String = "",
        val createdAt: Long = System.currentTimeMillis(),
    )

    private const val PREFS = "soultermx.workspaces"
    private const val DEFAULT_ID = "default"

    private val prefs get() = Env.app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    val items = mutableStateListOf<Workspace>()
    var activeId by mutableStateOf(DEFAULT_ID)
        private set

    val active: Workspace
        get() = items.firstOrNull { it.id == activeId }
            ?: Workspace(DEFAULT_ID, "عام", "مساحة العمل الرئيسية")

    private var loaded = false

    fun load() {
        if (loaded) return
        loaded = true
        runCatching {
            val raw = prefs.getString("list", null)
            items.clear()
            if (raw.isNullOrBlank()) {
                items.add(Workspace(DEFAULT_ID, "عام", "مساحة العمل الرئيسية"))
            } else {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    items.add(
                        Workspace(
                            id = o.optString("id", DEFAULT_ID),
                            name = o.optString("name", "عام"),
                            note = o.optString("note", ""),
                            createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                        )
                    )
                }
            }
            if (items.none { it.id == DEFAULT_ID }) {
                items.add(0, Workspace(DEFAULT_ID, "عام", "مساحة العمل الرئيسية"))
            }
            val savedActive = prefs.getString("active_id", DEFAULT_ID) ?: DEFAULT_ID
            activeId = if (items.any { it.id == savedActive }) savedActive else DEFAULT_ID
        }.onFailure {
            if (items.isEmpty()) items.add(Workspace(DEFAULT_ID, "عام", "مساحة العمل الرئيسية"))
            activeId = DEFAULT_ID
        }
    }

    fun select(id: String) {
        load()
        if (items.none { it.id == id }) return
        activeId = id
        runCatching { prefs.edit().putString("active_id", id).apply() }
        Mind.switchWorkspace(id)
    }

    fun create(name: String, note: String = ""): Workspace {
        load()
        val clean = name.trim().ifBlank { "مشروع ${items.size}" }
        val ws = Workspace(
            id = "ws_" + System.currentTimeMillis(),
            name = clean,
            note = note.trim(),
        )
        items.add(ws)
        saveList()
        select(ws.id)
        return ws
    }

    fun remove(id: String): Boolean {
        load()
        if (id == DEFAULT_ID) return false
        val removed = items.removeAll { it.id == id }
        if (removed) {
            runCatching { prefs.edit().remove("chat_$id").apply() }
            if (activeId == id) select(DEFAULT_ID)
            saveList()
        }
        return removed
    }

    fun saveChat(workspaceId: String, rows: List<Mind.Line>) {
        if (workspaceId == DEFAULT_ID) return
        runCatching {
            val arr = JSONArray()
            rows.takeLast(200).forEach { line ->
                arr.put(
                    JSONObject()
                        .put("role", line.role)
                        .put("text", line.text)
                        .put("tool", line.tool)
                        .put("ts", line.ts)
                        .put("stats", line.stats)
                        .put("via", line.via)
                )
            }
            prefs.edit().putString("chat_$workspaceId", arr.toString()).apply()
        }
    }

    fun loadChat(workspaceId: String): List<Mind.Line> {
        if (workspaceId == DEFAULT_ID) return emptyList()
        return runCatching {
            val raw = prefs.getString("chat_$workspaceId", null) ?: return emptyList()
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Mind.Line(
                    role = o.optString("role", "assistant"),
                    text = o.optString("text", ""),
                    tool = o.optString("tool", ""),
                    ts = o.optLong("ts", System.currentTimeMillis()),
                    stats = o.optString("stats", ""),
                    via = o.optString("via", ""),
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun saveList() {
        runCatching {
            val arr = JSONArray()
            items.forEach { ws ->
                arr.put(
                    JSONObject()
                        .put("id", ws.id)
                        .put("name", ws.name)
                        .put("note", ws.note)
                        .put("createdAt", ws.createdAt)
                )
            }
            prefs.edit().putString("list", arr.toString()).apply()
        }
    }

    fun exportJson(): JSONArray {
        load()
        val arr = JSONArray()
        items.forEach { ws ->
            arr.put(
                JSONObject()
                    .put("id", ws.id)
                    .put("name", ws.name)
                    .put("note", ws.note)
                    .put("createdAt", ws.createdAt)
            )
        }
        return arr
    }

    fun importJson(arr: JSONArray) {
        load()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id", "")
            if (id.isBlank()) continue
            if (items.none { it.id == id }) {
                items.add(
                    Workspace(
                        id = id,
                        name = o.optString("name", "مشروع"),
                        note = o.optString("note", ""),
                        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                    )
                )
            }
        }
        saveList()
    }
}
