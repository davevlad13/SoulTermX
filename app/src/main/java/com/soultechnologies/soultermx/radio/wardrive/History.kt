package com.soultechnologies.soultermx.radio.wardrive

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Session history on plain SQLite (no codegen, no extra Gradle plugin): one row per session,
 * one row per sighting, so a run can be reviewed, re-exported or deleted later.
 */
object History {

    data class Session(
        val id: Long,
        val started: Long,
        val ended: Long,
        val adapter: String,
        val nets: Int,
        val pmkid: Int,
    )

    data class Row(
        val mac: String,
        val ssid: String?,
        val rssi: Int,
        val channel: Int?,
        val lat: Double,
        val lon: Double,
        val kind: String,
        val seenAt: Long,
    )

    private class Db(ctx: Context) : SQLiteOpenHelper(ctx, "wardrive.db", null, 1) {
        override fun onCreate(d: SQLiteDatabase) {
            d.execSQL("CREATE TABLE sessions(id INTEGER PRIMARY KEY AUTOINCREMENT, started INTEGER, ended INTEGER, adapter TEXT, nets INTEGER, pmkid INTEGER)")
            d.execSQL("CREATE TABLE hits(id INTEGER PRIMARY KEY AUTOINCREMENT, session INTEGER, mac TEXT, ssid TEXT, rssi INTEGER, channel INTEGER, lat REAL, lon REAL, kind TEXT, seen INTEGER)")
            d.execSQL("CREATE INDEX ix_hits_session ON hits(session)")
            d.execSQL("CREATE UNIQUE INDEX ix_hits_key ON hits(session, mac, kind)")
        }

        override fun onUpgrade(d: SQLiteDatabase, old: Int, new: Int) {}
    }

    private var helper: Db? = null
    @Volatile private var current = 0L

    private fun db(ctx: Context): SQLiteDatabase? {
        if (helper == null) helper = Db(ctx.applicationContext)
        return runCatching { helper?.writableDatabase }.getOrNull()
    }

    fun startSession(ctx: Context, adapter: String): Long {
        val d = db(ctx) ?: return 0L
        val cv = ContentValues()
        cv.put("started", System.currentTimeMillis())
        cv.put("ended", 0L)
        cv.put("adapter", adapter)
        cv.put("nets", 0)
        cv.put("pmkid", 0)
        val id = runCatching { d.insert("sessions", null, cv) }.getOrDefault(0L)
        current = id
        return id
    }

    fun record(ctx: Context, rows: List<Wardrive.Net>) {
        val id = current
        if (id == 0L || rows.isEmpty()) return
        val d = db(ctx) ?: return
        runCatching {
            d.beginTransaction()
            for (n in rows) {
                val cv = ContentValues()
                cv.put("session", id)
                cv.put("mac", n.mac)
                cv.put("ssid", n.ssid)
                cv.put("rssi", n.rssi)
                cv.put("channel", n.channel ?: 0)
                cv.put("lat", n.lat)
                cv.put("lon", n.lon)
                cv.put("kind", n.kind)
                cv.put("seen", n.lastSeen)
                d.insertWithOnConflict("hits", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            }
            d.setTransactionSuccessful()
        }
        runCatching { d.endTransaction() }
    }

    fun endSession(ctx: Context, nets: Int, pmkid: Int) {
        val id = current
        if (id == 0L) return
        runCatching {
            val cv = ContentValues()
            cv.put("ended", System.currentTimeMillis())
            cv.put("nets", nets)
            cv.put("pmkid", pmkid)
            db(ctx)?.update("sessions", cv, "id=?", arrayOf(id.toString()))
        }
        current = 0L
    }

    fun sessions(ctx: Context, limit: Int = 40): List<Session> {
        val d = db(ctx) ?: return emptyList()
        val out = ArrayList<Session>()
        runCatching {
            d.rawQuery("SELECT id, started, ended, adapter, nets, pmkid FROM sessions ORDER BY id DESC LIMIT $limit", null).use { c ->
                while (c.moveToNext()) {
                    out.add(
                        Session(
                            id = c.getLong(0),
                            started = c.getLong(1),
                            ended = c.getLong(2),
                            adapter = c.getString(3) ?: "",
                            nets = c.getInt(4),
                            pmkid = c.getInt(5),
                        )
                    )
                }
            }
        }
        return out
    }

    fun rows(ctx: Context, session: Long, limit: Int = 400): List<Row> {
        val d = db(ctx) ?: return emptyList()
        val out = ArrayList<Row>()
        runCatching {
            d.rawQuery("SELECT mac, ssid, rssi, channel, lat, lon, kind, seen FROM hits WHERE session=$session ORDER BY rssi DESC LIMIT $limit", null).use { c ->
                while (c.moveToNext()) {
                    out.add(
                        Row(
                            mac = c.getString(0) ?: "",
                            ssid = c.getString(1),
                            rssi = c.getInt(2),
                            channel = c.getInt(3),
                            lat = c.getDouble(4),
                            lon = c.getDouble(5),
                            kind = c.getString(6) ?: "WIFI",
                            seenAt = c.getLong(7),
                        )
                    )
                }
            }
        }
        return out
    }

    fun delete(ctx: Context, session: Long) {
        runCatching {
            val d = db(ctx) ?: return
            d.delete("hits", "session=?", arrayOf(session.toString()))
            d.delete("sessions", "id=?", arrayOf(session.toString()))
        }
    }

    fun clear(ctx: Context) {
        runCatching {
            val d = db(ctx) ?: return
            d.delete("hits", null, null)
            d.delete("sessions", null, null)
        }
    }

    fun csv(ctx: Context, session: Long): String {
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        val sb = StringBuilder()
        sb.append("# GunzWave wardriving export (SoulTerm), dt=").append(stamp.format(Date())).append('\n')
        sb.append("MAC,SSID,AuthMode,FirstSeen,Channel,Frequency,RSSI,CurrentLatitude,CurrentLongitude,AltitudeMeters,AccuracyMeters,Type\n")
        for (r in rows(ctx, session, 5000)) {
            val freq = if (r.kind == "WIFI" && r.channel != null) (if (r.channel == 14) 2484 else 2407 + r.channel * 5) else 0
            val ssid = (r.ssid ?: "").replace(",", " ").replace("\"", " ")
            sb.append(r.mac).append(',')
                .append(ssid).append(',')
                .append(if (r.kind == "WIFI") "[ESS]" else "[BLE]").append(',')
                .append(stamp.format(Date(r.seenAt))).append(',')
                .append(r.channel ?: 0).append(',')
                .append(freq).append(',')
                .append(r.rssi).append(',')
                .append(if (r.lat != 0.0) String.format(Locale.US, "%.6f", r.lat) else "").append(',')
                .append(if (r.lon != 0.0) String.format(Locale.US, "%.6f", r.lon) else "").append(',')
                .append("0.0,")
                .append("0.0,")
                .append(if (r.kind == "CELL") "GSM" else "WIFI").append('\n')
        }
        return sb.toString()
    }
}
