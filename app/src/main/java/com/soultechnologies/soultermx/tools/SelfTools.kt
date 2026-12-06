package com.soultechnologies.soultermx.tools

import com.soultechnologies.soultermx.memory.MindDb
import com.soultechnologies.soultermx.mind.Arabic
import org.json.JSONObject

/** Tools about the mind itself: what it learned, and what it did. */
object SelfTools {

    fun skills(): ToolResult {
        val rows = MindDb.skills()
        if (rows.isEmpty()) {
            return ToolResult(false, "لسه مفيش مهارات. المهارات بتتكتب لوحدها في تلخيص الليل لما يتكرر نفس الشغل.", summary = "no skills")
        }
        val sb = StringBuilder("المهارات اللي اتعلمتها (${rows.size}):\n")
        rows.take(25).forEach { s ->
            sb.append("• ${s.name} — بتستخدم ${s.tool} · نجحت ${s.ok} · فشلت ${s.fail} · آخر مرة ${Arabic.ago(s.lastUsed)}\n")
        }
        return ToolResult(true, sb.toString(), JSONObject().put("count", rows.size), "skills=${rows.size}")
    }

    fun saveSkill(name: String, tool: String, args: String): ToolResult {
        if (name.isBlank() || tool.isBlank()) return ToolResult(false, "محتاج اسم للمهارة واسم الأداة.", summary = "missing fields")
        if (Tools.spec(tool) == null) return ToolResult(false, "مفيش أداة اسمها «$tool».", summary = "unknown tool")
        val cleanArgs = runCatching { JSONObject(args).toString() }.getOrElse { "{}" }
        MindDb.learn(name, tool, cleanArgs, "user")
        return ToolResult(true, "حفظت المهارة «$name»: هتنادي $tool بـ$cleanArgs.", JSONObject().put("name", name), "skill saved $name")
    }

    fun log(limit: Int): ToolResult {
        val rows = MindDb.actions(limit.coerceIn(1, 100))
        if (rows.isEmpty()) return ToolResult(false, "السجل فاضي — لسه مفيش أداة اتنفذت.", summary = "empty log")
        val sb = StringBuilder("آخر ${rows.size} فعل:\n")
        rows.forEach { a ->
            sb.append("• ${Arabic.clock(a.ts)} · ${a.tool}${if (a.ok) "" else " (فشل)"} · ${a.args.take(80)}\n")
            if (a.result.isNotBlank()) sb.append("   ↳ ${a.result.take(120)}\n")
        }
        return ToolResult(true, sb.toString(), JSONObject().put("count", rows.size), "log=${rows.size}")
    }
}
