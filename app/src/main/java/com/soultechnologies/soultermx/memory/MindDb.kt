package com.soultechnologies.soultermx.memory

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class Msg(val id: Long, val ts: Long, val role: String, val text: String)
data class Act(val id: Long, val ts: Long, val tool: String, val args: String, val ok: Boolean, val result: String)
data class Skill(
    val id: Long,
    val name: String,
    val tool: String,
    val args: String,
    val ok: Int,
    val fail: Int,
    val lastUsed: Long,
    val created: Long,
    val source: String,
)
data class Card(val id: Long, val date: String, val text: String, val ts: Long)

/**
 * Everything the mind remembers about itself: what was said, what it did, the skills
 * it wrote during the night, and the morning card it left. Plain SQLite, on the phone only.
 */
object MindDb {

    private var helper: Helper? = null

    fun init(ctx: Context) {
        if (helper == null) helper = Helper(ctx.applicationContext)
    }

    private class Helper(ctx: Context) : SQLiteOpenHelper(ctx, "mind.db", null, 1) {
        override fun onCreate(d: SQLiteDatabase) {
            d.execSQL("CREATE TABLE messages(id INTEGER PRIMARY KEY AUTOINCREMENT, ts INTEGER, role TEXT, text TEXT)")
            d.execSQL("CREATE TABLE actions(id INTEGER PRIMARY KEY AUTOINCREMENT, ts INTEGER, tool TEXT, args TEXT, ok INTEGER, result TEXT)")
            d.execSQL("CREATE INDEX ix_actions_ts ON actions(ts)")
            d.execSQL(
                "CREATE TABLE skills(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT, tool TEXT, args TEXT, " +
                    "ok INTEGER, fail INTEGER, last_used INTEGER, created INTEGER, source TEXT)"
            )
            d.execSQL("CREATE UNIQUE INDEX ix_skills_key ON skills(tool, args)")
            d.execSQL("CREATE TABLE cards(id INTEGER PRIMARY KEY AUTOINCREMENT, date TEXT, text TEXT, ts INTEGER)")
        }

        override fun onUpgrade(d: SQLiteDatabase, old: Int, new: Int) {}
    }

    private fun db(): SQLiteDatabase? = runCatching { helper?.writableDatabase }.getOrNull()

    // ---- conversation ----
    fun addMessage(role: String, text: String): Long {
        val d = db() ?: return 0
        val cv = ContentValues().apply {
            put("ts", System.currentTimeMillis()); put("role", role); put("text", text)
        }
        return runCatching { d.insert("messages", null, cv) }.getOrDefault(0L)
    }

    fun messages(limit: Int = 300): List<Msg> {
        val d = db() ?: return emptyList()
        val out = ArrayList<Msg>()
        runCatching {
            d.rawQuery("SELECT id, ts, role, text FROM messages ORDER BY id DESC LIMIT ?", arrayOf(limit.toString())).use { c ->
                while (c.moveToNext()) out.add(Msg(c.getLong(0), c.getLong(1), c.getString(2) ?: "user", c.getString(3) ?: ""))
            }
        }
        return out.reversed()
    }

    fun clearMessages() { runCatching { db()?.delete("messages", null, null) } }

    /**
     * Keep the conversation table to its newest [keep] rows.
     *
     * The talker reads a handful of turns and the rest is weight on a phone with little space, so
     * the table is trimmed where it is read rather than growing for ever. The newest rows are the
     * ones kept, because those are the ones the next question follows from.
     */
    fun pruneMessages(keep: Int = 200) {
        if (keep <= 0) return
        runCatching {
            db()?.execSQL(
                "DELETE FROM messages WHERE id NOT IN (SELECT id FROM messages ORDER BY id DESC LIMIT ?)",
                arrayOf<Any?>(keep)
            )
        }
    }

    // ---- actions: the log he can read ----
    fun addAction(tool: String, args: String, ok: Boolean, result: String): Long {
        val d = db() ?: return 0
        val cv = ContentValues().apply {
            put("ts", System.currentTimeMillis()); put("tool", tool); put("args", args)
            put("ok", if (ok) 1 else 0); put("result", result)
        }
        return runCatching { d.insert("actions", null, cv) }.getOrDefault(0L)
    }

    fun actions(limit: Int = 200): List<Act> {
        val d = db() ?: return emptyList()
        val out = ArrayList<Act>()
        runCatching {
            d.rawQuery("SELECT id, ts, tool, args, ok, result FROM actions ORDER BY id DESC LIMIT ?", arrayOf(limit.toString())).use { c ->
                while (c.moveToNext()) {
                    out.add(Act(c.getLong(0), c.getLong(1), c.getString(2) ?: "", c.getString(3) ?: "", c.getInt(4) == 1, c.getString(5) ?: ""))
                }
            }
        }
        return out
    }

    fun actionsBetween(from: Long, to: Long): List<Act> {
        val d = db() ?: return emptyList()
        val out = ArrayList<Act>()
        runCatching {
            d.rawQuery(
                "SELECT id, ts, tool, args, ok, result FROM actions WHERE ts >= ? AND ts <= ? ORDER BY id ASC",
                arrayOf(from.toString(), to.toString())
            ).use { c ->
                while (c.moveToNext()) {
                    out.add(Act(c.getLong(0), c.getLong(1), c.getString(2) ?: "", c.getString(3) ?: "", c.getInt(4) == 1, c.getString(5) ?: ""))
                }
            }
        }
        return out
    }

    /** Keep the action log to the window he set on the app tab. */
    fun pruneActions(days: Int) {
        if (days <= 0) return
        val cutoff = System.currentTimeMillis() - days * 24L * 60 * 60 * 1000
        runCatching { db()?.execSQL("DELETE FROM actions WHERE ts < ?", arrayOf<Any?>(cutoff)) }
    }

    // ---- skills written by the nightly pass ----
    fun skills(): List<Skill> {
        val d = db() ?: return emptyList()
        val out = ArrayList<Skill>()
        runCatching {
            d.rawQuery(
                "SELECT id, name, tool, args, ok, fail, last_used, created, source FROM skills ORDER BY ok DESC, last_used DESC",
                null
            ).use { c ->
                while (c.moveToNext()) {
                    out.add(
                        Skill(
                            c.getLong(0), c.getString(1) ?: "", c.getString(2) ?: "", c.getString(3) ?: "",
                            c.getInt(4), c.getInt(5), c.getLong(6), c.getLong(7), c.getString(8) ?: ""
                        )
                    )
                }
            }
        }
        return out
    }

    fun learn(name: String, tool: String, args: String, source: String) {
        val d = db() ?: return
        runCatching {
            val now = System.currentTimeMillis()
            // Android 10 ships SQLite 3.22 and UPSERT needs 3.24, so the old
            // INSERT ... ON CONFLICT threw here and runCatching swallowed it: no skill was ever
            // recorded on his phone. INSERT OR IGNORE then UPDATE does the same job on 3.22.
            d.execSQL(
                "INSERT OR IGNORE INTO skills(name, tool, args, ok, fail, last_used, created, source) VALUES(?,?,?,0,0,?,?,?)",
                arrayOf<Any?>(name, tool, args, now, now, source)
            )
            d.execSQL(
                "UPDATE skills SET ok = ok + 1, last_used = ?, name = ? WHERE tool = ? AND args = ?",
                arrayOf<Any?>(now, name, tool, args)
            )
        }
    }

    fun bumpSkill(tool: String, args: String, ok: Boolean) {
        val d = db() ?: return
        runCatching {
            d.execSQL(
                "UPDATE skills SET " + (if (ok) "ok = ok + 1" else "fail = fail + 1") + ", last_used = ? WHERE tool = ? AND args = ?",
                arrayOf<Any?>(System.currentTimeMillis(), tool, args)
            )
        }
    }

    fun deleteSkill(id: Long) { runCatching { db()?.delete("skills", "id = ?", arrayOf(id.toString())) } }

    fun skillExists(tool: String, args: String): Boolean {
        val d = db() ?: return false
        var found = false
        runCatching {
            d.rawQuery("SELECT 1 FROM skills WHERE tool = ? AND args = ? LIMIT 1", arrayOf(tool, args)).use { c -> found = c.moveToFirst() }
        }
        return found
    }

    fun pruneSkills(keep: Int = 60) {
        val d = db() ?: return
        runCatching {
            d.execSQL(
                "DELETE FROM skills WHERE id NOT IN (SELECT id FROM skills ORDER BY ok DESC, last_used DESC LIMIT ?)",
                arrayOf<Any?>(keep)
            )
        }
    }

    // ---- the morning card ----
    fun addCard(date: String, text: String) {
        val d = db() ?: return
        runCatching {
            d.execSQL("DELETE FROM cards WHERE date = ?", arrayOf<Any?>(date))
            d.insert("cards", null, ContentValues().apply {
                put("date", date); put("text", text); put("ts", System.currentTimeMillis())
            })
        }
    }

    fun latestCard(): Card? {
        val d = db() ?: return null
        var card: Card? = null
        runCatching {
            d.rawQuery("SELECT id, date, text, ts FROM cards ORDER BY ts DESC LIMIT 1", null).use { c ->
                if (c.moveToFirst()) card = Card(c.getLong(0), c.getString(1) ?: "", c.getString(2) ?: "", c.getLong(3))
            }
        }
        return card
    }

    fun cards(limit: Int = 30): List<Card> {
        val d = db() ?: return emptyList()
        val out = ArrayList<Card>()
        runCatching {
            d.rawQuery("SELECT id, date, text, ts FROM cards ORDER BY ts DESC LIMIT ?", arrayOf(limit.toString())).use { c ->
                while (c.moveToNext()) out.add(Card(c.getLong(0), c.getString(1) ?: "", c.getString(2) ?: "", c.getLong(3)))
            }
        }
        return out
    }
}
