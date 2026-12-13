package com.soultechnologies.soultermx.radio

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.security.MessageDigest

/** One thing the radio saw, from either eye. */
data class Obs(
    val mac: String,
    val ssid: String?,
    val rssi: Int,
    val channel: Int?,
    val kind: String,          // WIFI | BLE | CELL
    val isAp: Boolean,
    val flock: Boolean = false,
    val lastSeen: Long = System.currentTimeMillis(),
    val probes: List<String> = emptyList(),
    /** The network this device was talking to, when the frames said so. Null means none seen. */
    val bssid: String? = null,
)

data class HistRow(
    val mac: String,
    val ssid: String?,
    val kind: String,
    val firstSeen: Long,
    val lastSeen: Long,
    val seen: Int,
    val bestRssi: Int,
    val lastRssi: Int,
    val channel: Int?,
)

data class WatchHit(val ssid: String, val mac: String, val ts: Long, val rssi: Int)

/**
 * The radio remembers. Every access point and every device lands here with first seen,
 * last seen and signal history, so the mind can narrate what changed instead of
 * showing a list that is forgotten the moment the screen closes.
 *
 * Access point MACs are stored as seen (they are public infrastructure and the WiGLE
 * export needs them). Client devices are people: only a salted hash of their address is
 * kept, plus the vendor prefix, which is all the mind needs to say "iPhone" or "Samsung".
 */
object RadioMemory {

    private var helper: Helper? = null
    private var salt: String = ""

    fun init(ctx: Context) {
        if (helper != null) return
        helper = Helper(ctx.applicationContext)
        val prefs = ctx.getSharedPreferences("soultermx", Context.MODE_PRIVATE)
        salt = prefs.getString("mac_salt", null) ?: run {
            val s = java.util.UUID.randomUUID().toString()
            prefs.edit().putString("mac_salt", s).apply()
            s
        }
    }

    /** One hour of signal samples is what the graph draws; anything older is pruned as we write. */
    private const val RSSI_KEEP_MS = 60 * 60_000L

    /** At most one sample per network per 15 seconds: enough for a line, not a row per frame. */
    private const val RSSI_SAMPLE_MS = 15_000L

    private val lastSample = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private class Helper(ctx: Context) : SQLiteOpenHelper(ctx, "radio.db", null, 2) {
        override fun onCreate(d: SQLiteDatabase) {
            d.execSQL(
                "CREATE TABLE nets(mac TEXT PRIMARY KEY, ssid TEXT, kind TEXT, first_seen INTEGER, last_seen INTEGER, " +
                    "seen INTEGER, best_rssi INTEGER, last_rssi INTEGER, channel INTEGER, place TEXT)"
            )
            d.execSQL(
                "CREATE TABLE devices(hash TEXT PRIMARY KEY, oui TEXT, label TEXT, kind TEXT, first_seen INTEGER, " +
                    "last_seen INTEGER, seen INTEGER, best_rssi INTEGER, last_rssi INTEGER, probes TEXT)"
            )
            d.execSQL("CREATE TABLE watch(ssid TEXT PRIMARY KEY, added INTEGER)")
            d.execSQL("CREATE TABLE sessions(id INTEGER PRIMARY KEY AUTOINCREMENT, started INTEGER, ended INTEGER, eye TEXT, nets INTEGER, devices INTEGER)")
            d.execSQL("CREATE TABLE rssi(mac TEXT, ts INTEGER, rssi INTEGER)")
            d.execSQL("CREATE INDEX ix_rssi_mac_ts ON rssi(mac, ts)")
            d.execSQL("CREATE INDEX ix_rssi_ts ON rssi(ts)")
        }

        override fun onUpgrade(d: SQLiteDatabase, old: Int, new: Int) {
            // 2 adds the signal history. Existing installs keep everything they already had.
            if (old < 2) {
                d.execSQL("CREATE TABLE IF NOT EXISTS rssi(mac TEXT, ts INTEGER, rssi INTEGER)")
                d.execSQL("CREATE INDEX IF NOT EXISTS ix_rssi_mac_ts ON rssi(mac, ts)")
                d.execSQL("CREATE INDEX IF NOT EXISTS ix_rssi_ts ON rssi(ts)")
            }
        }
    }

    private fun db(): SQLiteDatabase? = runCatching { helper?.writableDatabase }.getOrNull()

    fun hash(mac: String): String {
        if (salt.isEmpty()) salt = "soultermx"
        return runCatching {
            val md = MessageDigest.getInstance("SHA-256")
            val out = md.digest((salt + mac.lowercase()).toByteArray())
            out.take(8).joinToString("") { "%02x".format(it) }
        }.getOrDefault(mac.lowercase())
    }

    fun oui(mac: String): String = mac.lowercase().split(":").take(3).joinToString(":")

    /** Fold a fresh sighting into the record. Called for every observation of every scan. */
    fun record(items: List<Obs>) {
        val d = db() ?: return
        val now = System.currentTimeMillis()
        runCatching {
            d.beginTransaction()
            for (o in items) {
                if (o.mac.isBlank() || o.mac == "00:00:00:00:00:00" || o.mac == "ff:ff:ff:ff:ff:ff") continue
                if (o.isAp) {
                    val ssid = o.ssid?.takeIf { it.isNotBlank() }
                    // Android 10 is SQLite 3.22 and has no UPSERT (3.24), so the old statement
                    // threw and the whole scan was rolled back: nothing was ever recorded on his
                    // phone. INSERT OR IGNORE then UPDATE is the same fold on every version.
                    d.execSQL(
                        "INSERT OR IGNORE INTO nets(mac, ssid, kind, first_seen, last_seen, seen, best_rssi, last_rssi, channel) " +
                            "VALUES(?,?,?,?,?,0,?,?,?)",
                        arrayOf<Any?>(o.mac, ssid, o.kind, now, now, o.rssi, o.rssi, o.channel)
                    )
                    d.execSQL(
                        "UPDATE nets SET last_seen=?, seen=seen+1, last_rssi=?, best_rssi=MAX(best_rssi,?), " +
                            "ssid=COALESCE(?, ssid), channel=COALESCE(?, channel) WHERE mac=?",
                        arrayOf<Any?>(now, o.rssi, o.rssi, ssid, o.channel, o.mac)
                    )
                    sampleRssi(d, o.mac, now, o.rssi)
                } else {
                    val h = hash(o.mac)
                    val probes = o.probes.joinToString("\u0001")
                    d.execSQL(
                        "INSERT OR IGNORE INTO devices(hash, oui, label, kind, first_seen, last_seen, seen, best_rssi, last_rssi, probes) " +
                            "VALUES(?,?,?,?,?,?,0,?,?,?)",
                        arrayOf<Any?>(h, oui(o.mac), o.ssid, o.kind, now, now, o.rssi, o.rssi, probes)
                    )
                    d.execSQL(
                        "UPDATE devices SET last_seen=?, seen=seen+1, last_rssi=?, best_rssi=MAX(best_rssi,?), " +
                            "label=COALESCE(?, label), " +
                            "probes=CASE WHEN length(COALESCE(probes,'')) > 0 THEN probes ELSE ? END WHERE hash=?",
                        arrayOf<Any?>(now, o.rssi, o.rssi, o.ssid, probes, h)
                    )
                }
            }
            d.execSQL("DELETE FROM rssi WHERE ts < ?", arrayOf<Any?>(now - RSSI_KEEP_MS))
            d.setTransactionSuccessful()
        }
        runCatching { d.endTransaction() }
    }

    /** Fold one reading into the graph's history, throttled so a scan does not write a row per frame. */
    private fun sampleRssi(d: SQLiteDatabase, mac: String, ts: Long, rssi: Int) {
        val prev = lastSample[mac]
        if (prev != null && ts - prev < RSSI_SAMPLE_MS) return
        lastSample[mac] = ts
        d.execSQL("INSERT INTO rssi(mac, ts, rssi) VALUES(?,?,?)", arrayOf<Any?>(mac, ts, rssi))
    }

    /**
     * The names the devices around are asking for, most asked first.
     *
     * A hidden network has no name in its beacon, but the phones looking for it still say the name
     * out loud, and that is what this counts. It is a candidate list, not a claim about which
     * network is which.
     */
    fun probeSummary(limit: Int = 12): List<Pair<String, Int>> {
        val d = db() ?: return emptyList()
        val counts = HashMap<String, Int>()
        runCatching {
            d.rawQuery("SELECT probes FROM devices WHERE length(COALESCE(probes,'')) > 0 LIMIT 500", null).use { c ->
                while (c.moveToNext()) {
                    val raw = c.getString(0) ?: continue
                    for (part in raw.split('\u0001')) {
                        val name = part.trim()
                        if (name.isNotEmpty()) counts[name] = (counts[name] ?: 0) + 1
                    }
                }
            }
        }
        return counts.entries.sortedByDescending { it.value }.take(limit).map { it.key to it.value }
    }

    /** Signal samples for one network, oldest first. Empty means nothing has been recorded yet. */
    fun rssiHistory(mac: String, sinceMs: Long = RSSI_KEEP_MS): List<Pair<Long, Int>> {
        val d = db() ?: return emptyList()
        val out = ArrayList<Pair<Long, Int>>()
        runCatching {
            d.rawQuery(
                "SELECT ts, rssi FROM rssi WHERE mac = ? AND ts >= ? ORDER BY ts ASC LIMIT 600",
                arrayOf(mac, (System.currentTimeMillis() - sinceMs).toString())
            ).use { c -> while (c.moveToNext()) out.add(c.getLong(0) to c.getInt(1)) }
        }
        return out
    }

    fun nets(limit: Int = 300): List<HistRow> = rows("nets", "mac", limit)

    fun devices(limit: Int = 300): List<HistRow> = rows("devices", "hash", limit)

    private fun rows(table: String, keyCol: String, limit: Int): List<HistRow> {
        val d = db() ?: return emptyList()
        val out = ArrayList<HistRow>()
        runCatching {
            val sel = if (table == "nets")
                "SELECT mac, ssid, kind, first_seen, last_seen, seen, best_rssi, last_rssi, channel FROM nets ORDER BY last_seen DESC LIMIT $limit"
            else
                "SELECT hash, label, kind, first_seen, last_seen, seen, best_rssi, last_rssi, NULL FROM devices ORDER BY last_seen DESC LIMIT $limit"
            d.rawQuery(sel, null).use { c ->
                while (c.moveToNext()) {
                    out.add(
                        HistRow(
                            c.getString(0) ?: "", c.getString(1), c.getString(2) ?: "WIFI",
                            c.getLong(3), c.getLong(4), c.getInt(5), c.getInt(6), c.getInt(7),
                            if (c.isNull(8)) null else c.getInt(8)
                        )
                    )
                }
            }
        }
        return out
    }

    fun findNet(query: String): HistRow? {
        val d = db() ?: return null
        val q = "%${query.lowercase()}%"
        var row: HistRow? = null
        runCatching {
            d.rawQuery(
                "SELECT mac, ssid, kind, first_seen, last_seen, seen, best_rssi, last_rssi, channel FROM nets " +
                    "WHERE lower(ssid) LIKE ? OR lower(mac) LIKE ? ORDER BY last_seen DESC LIMIT 1",
                arrayOf(q, q)
            ).use { c ->
                if (c.moveToFirst()) {
                    row = HistRow(c.getString(0) ?: "", c.getString(1), c.getString(2) ?: "WIFI", c.getLong(3), c.getLong(4), c.getInt(5), c.getInt(6), c.getInt(7), if (c.isNull(8)) null else c.getInt(8))
                }
            }
        }
        return row
    }

    fun countNets(): Int = count("nets")
    fun countDevices(): Int = count("devices")
    private fun count(t: String): Int = runCatching {
        db()?.rawQuery("SELECT COUNT(*) FROM $t", null)?.use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
    }.getOrDefault(0) ?: 0

    /** New since a moment: things seen for the first time in the window, and things that vanished. */
    fun newSince(from: Long): Pair<List<HistRow>, List<HistRow>> {
        val d = db() ?: return emptyList<HistRow>() to emptyList()
        val fresh = ArrayList<HistRow>()
        val gone = ArrayList<HistRow>()
        runCatching {
            d.rawQuery(
                "SELECT mac, ssid, kind, first_seen, last_seen, seen, best_rssi, last_rssi, channel FROM nets " +
                    "WHERE first_seen >= ? ORDER BY first_seen DESC LIMIT 100", arrayOf(from.toString())
            ).use { c ->
                while (c.moveToNext()) fresh.add(
                    HistRow(c.getString(0) ?: "", c.getString(1), c.getString(2) ?: "WIFI", c.getLong(3), c.getLong(4), c.getInt(5), c.getInt(6), c.getInt(7), if (c.isNull(8)) null else c.getInt(8))
                )
            }
            val quiet = System.currentTimeMillis() - 10 * 60_000L
            d.rawQuery(
                "SELECT mac, ssid, kind, first_seen, last_seen, seen, best_rssi, last_rssi, channel FROM nets " +
                    "WHERE last_seen < ? AND last_seen > ? ORDER BY last_seen DESC LIMIT 100", arrayOf(quiet.toString(), from.toString())
            ).use { c ->
                while (c.moveToNext()) gone.add(
                    HistRow(c.getString(0) ?: "", c.getString(1), c.getString(2) ?: "WIFI", c.getLong(3), c.getLong(4), c.getInt(5), c.getInt(6), c.getInt(7), if (c.isNull(8)) null else c.getInt(8))
                )
            }
        }
        return fresh to gone
    }

    fun watch(ssid: String) {
        runCatching {
            db()?.execSQL("INSERT OR IGNORE INTO watch(ssid, added) VALUES(?,?)", arrayOf<Any?>(ssid, System.currentTimeMillis()))
        }
    }

    fun unwatch(ssid: String) { runCatching { db()?.execSQL("DELETE FROM watch WHERE ssid = ?", arrayOf<Any?>(ssid)) } }

    fun watches(): List<String> {
        val d = db() ?: return emptyList()
        val out = ArrayList<String>()
        runCatching {
            d.rawQuery("SELECT ssid FROM watch ORDER BY added DESC", null).use { c ->
                while (c.moveToNext()) out.add(c.getString(0) ?: "")
            }
        }
        return out
    }

    fun watchHits(limit: Int = 50): List<WatchHit> {
        val d = db() ?: return emptyList()
        val out = ArrayList<WatchHit>()
        val names = watches()
        if (names.isEmpty()) return out
        runCatching {
            val placeholders = names.joinToString(",") { "?" }
            d.rawQuery(
                "SELECT ssid, mac, last_seen, last_rssi FROM nets WHERE lower(ssid) IN ($placeholders) ORDER BY last_seen DESC LIMIT $limit",
                names.map { it.lowercase() }.toTypedArray()
            ).use { c ->
                while (c.moveToNext()) out.add(WatchHit(c.getString(0) ?: "", c.getString(1) ?: "", c.getLong(2), c.getInt(3)))
            }
        }
        return out
    }

    fun startSession(eye: String): Long {
        val d = db() ?: return 0
        return runCatching {
            d.insert("sessions", null, ContentValues().apply {
                put("started", System.currentTimeMillis()); put("ended", 0L); put("eye", eye)
                put("nets", 0); put("devices", 0)
            })
        }.getOrDefault(0L)
    }

    fun endSession(id: Long, nets: Int, devices: Int) {
        runCatching {
            db()?.execSQL(
                "UPDATE sessions SET ended = ?, nets = ?, devices = ? WHERE id = ?",
                arrayOf<Any?>(System.currentTimeMillis(), nets, devices, id)
            )
        }
    }

    /** WiGLE-compatible CSV of the access points seen. His data, his export, nothing uploaded. */
    /**
     * The frequency WiGLE expects for a channel number. 2.4 GHz is 2407 + 5*channel, channel 14 is
     * 2484, and everything above is 5 GHz: 5000 + 5*channel. The old line put channel 36 at 2587,
     * so every 5 GHz row in the export was wrong.
     */
    fun freqOf(ch: Int): Int = when {
        ch <= 0 -> 0
        ch == 14 -> 2484
        ch <= 13 -> 2407 + ch * 5
        else -> 5000 + ch * 5
    }

    fun wigleCsv(): String {
        val sb = StringBuilder()
        sb.append("WigleWifi-1.4,appRelease=SoulTermX,model=Android,release=10,device=soultermx,display=,board=,brand=\n")
        sb.append("MAC,SSID,AuthMode,FirstSeen,Channel,Frequency,RSSI,CurrentLatitude,CurrentLongitude,AltitudeMeters,AccuracyMeters,Type\n")
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
        for (r in nets(2000)) {
            val ch = r.channel ?: 0
            val freq = freqOf(ch)
            sb.append(r.mac).append(',')
                .append((r.ssid ?: "").replace(",", " ")).append(',')
                .append("[ESS]").append(',')
                .append(fmt.format(java.util.Date(r.firstSeen))).append(',')
                .append(ch).append(',')
                .append(freq).append(',')
                .append(r.lastRssi).append(',')
                .append(",,").append(",,")
                .append("WIFI\n")
        }
        return sb.toString()
    }

    fun clearHistory() {
        runCatching {
            val d = db() ?: return
            d.execSQL("DELETE FROM nets"); d.execSQL("DELETE FROM devices"); d.execSQL("DELETE FROM sessions")
        }
    }
}
