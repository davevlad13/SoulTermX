package com.soultechnologies.soultermx.tools

import com.soultechnologies.soultermx.Env
import com.soultechnologies.soultermx.mind.Arabic
import com.soultechnologies.soultermx.radio.Dev
import com.soultechnologies.soultermx.radio.Obs
import com.soultechnologies.soultermx.radio.Radio
import com.soultechnologies.soultermx.radio.RadioMemory
import com.soultechnologies.soultermx.radio.Target
import org.json.JSONArray
import org.json.JSONObject

/** The radio as tools: everything read-only, plus the watch list he owns. */
object RadioTools {

    private fun obsJson(o: Obs): JSONObject = JSONObject().apply {
        put("mac", o.mac)
        put("ssid", o.ssid ?: "")
        put("rssi", o.rssi)
        put("channel", o.channel ?: 0)
        put("kind", o.kind)
        put("ap", o.isAp)
        put("flock", o.flock)
        put("last_seen", o.lastSeen)
    }

    fun scan(seconds: Int): ToolResult {
        // If he is inside one device on the radio screen, scan that device and only that one: a
        // scoped question gets a scoped answer, and the target is named in the result.
        val pinned = Target.dev
        val (eye, items) = if (pinned != null) {
            val read = Radio.readDevice(pinned, Env.app, seconds.coerceIn(5, 60))
            val list = read.items
            if (list.isEmpty() && read.reason.isNotBlank()) return ToolResult(false, read.reason, summary = "empty")
            Target.put(pinned, list)
            (if (pinned is Dev.Usb) Radio.Eye.USB else Radio.Eye.ANDROID) to list
        } else {
            Radio.scanOnce(Env.app, seconds.coerceIn(5, 60), includeBluetooth = true)
        }
        val aps = items.filter { it.isAp && it.kind == "WIFI" }
        val clients = items.filter { !it.isAp }
        val data = JSONObject().apply {
            put("eye", if (eye == Radio.Eye.USB) "usb" else "android")
            put("eye_ar", eye.ar)
            put("target", pinned?.key ?: "")
            put("count", items.size)
            // A scan inside Android's thirty-second window is answered from its cache: say so,
            // with the age, instead of letting a stale list pass for a fresh one.
            put("wifi_fresh", Radio.wifiFresh)
            put("wifi_age_s", if (Radio.wifiAgeMs >= 0) Radio.wifiAgeMs / 1000 else -1)
            put("wifi_throttled", Radio.wifiThrottled)
            put("access_points", JSONArray(aps.sortedByDescending { it.rssi }.take(40).map { obsJson(it) }))
            put("devices", JSONArray(clients.take(40).map { obsJson(it) }))
        }
        val sb = StringBuilder()
        sb.append("المسح خلص على ${eye.short}. ")
        if (eye == Radio.Eye.USB) {
            sb.append("الكارت سامع إطارات خام، فالأرقام دي تشمل أجهزة مش متصلة بأي شبكة.\n")
        } else {
            sb.append("من غير كارت، الراديو الداخلي بيشوف الشبكات الظاهرة بس — مش بيشوف الأجهزة المخفية ولا البروب.\n")
        }
        if (eye == Radio.Eye.ANDROID && (pinned == null || pinned == Dev.Internal) && !Radio.wifiFresh) {
            val age = Radio.wifiAgeMs
            sb.append(
                if (age >= 0) {
                    "الواي فاي: الشبكات دي من آخر مسح عند أندرويد وعمرها ${age / 1000} ثانية، مش مسح جديد — أندرويد بيسمح بمسح كل ٣٠ ثانية.\n"
                } else {
                    "الواي فاي: مفيش مسح جديد من أندرويد في الوقت ده.\n"
                }
            )
        }
        sb.append("لقيت ${aps.size} شبكة و${clients.size} جهاز.\n")
        aps.sortedByDescending { it.rssi }.take(8).forEach { o ->
            sb.append("• ${Arabic.ssid(o.ssid)} — إشارة ${Arabic.dbm(o.rssi)} (${Arabic.signal(o.rssi)})")
            if ((o.channel ?: 0) > 0) sb.append(" · قناة ${o.channel}")
            sb.append("\n")
        }
        if (aps.size > 8) sb.append("…و${aps.size - 8} شبكة كمان.\n")
        return ToolResult(
            ok = true,
            ar = sb.toString().trim(),
            data = data,
            summary = "eye=${if (eye == Radio.Eye.USB) "usb" else "android"} aps=${aps.size} devices=${clients.size}",
        )
    }

    fun now(): ToolResult {
        val pinned = Target.dev
        if (pinned == null) Radio.peek(Env.app)
        val items = if (pinned == null) Radio.live else Target.list(pinned)
        if (items.isEmpty()) {
            val source = pinned?.ar ?: Radio.eye(Env.app).short
            return ToolResult(
                ok = false,
                ar = "مفيش حاجة في الليدنجة دلوقتي. العين الحالية: $source. اعمل مسح الأول (radio_scan).",
                summary = "empty"
            )
        }
        val aps = items.filter { it.isAp && it.kind == "WIFI" }.sortedByDescending { it.rssi }
        val devices = items.filter { !it.isAp }
        val sb = StringBuilder()
        sb.append("اللي شايفه دلوقتي (${pinned?.ar ?: Radio.eyeNow.short}):\n")
        aps.take(10).forEach { sb.append("• ${Arabic.ssid(it.ssid)} · ${Arabic.dbm(it.rssi)} · ${Arabic.ago(it.lastSeen)}\n") }
        if (devices.isNotEmpty()) sb.append("+ ${devices.size} جهاز حواليها.\n")
        return ToolResult(true, sb.toString().trim(), JSONObject().put("count", items.size), "now=${items.size}")
    }

    fun devices(limit: Int): ToolResult {
        val liveDevices = Radio.live.filter { !it.isAp }
        val remembered = RadioMemory.devices(limit)
        val sb = StringBuilder()
        if (liveDevices.isEmpty() && remembered.isEmpty()) {
            return ToolResult(
                false,
                "مفيش أجهزة مسجلة. لو عايز تشوف الموبايلات اللي حواليك من غير ما تتصل بأي شبكة، وصّل كارت الواي فاي واعمل مسح.",
                summary = "no devices"
            )
        }
        sb.append("الأجهزة:\n")
        liveDevices.take(limit).forEach { d ->
            sb.append("• ${d.ssid ?: "جهاز بدون اسم"} · ${d.kind} · ${Arabic.dbm(d.rssi)}\n")
        }
        if (liveDevices.isEmpty()) {
            remembered.take(limit).forEach { r ->
                sb.append("• ${r.ssid ?: "جهاز"} · ${Arabic.kindAr(r.kind)} · آخر مرة ${Arabic.ago(r.lastSeen)} · اتشاف ${r.seen} مرة\n")
            }
        }
        return ToolResult(true, sb.toString().trim(), JSONObject().put("count", liveDevices.size + remembered.size), "devices")
    }

    fun netHistory(limit: Int): ToolResult {
        val rows = RadioMemory.nets(limit)
        if (rows.isEmpty()) return ToolResult(false, "مفيش شبكات متسجلة لسه. اعمل مسح الأول.", summary = "empty")
        val sb = StringBuilder("آخر ${rows.size} شبكة شفتها:\n")
        rows.forEach { r ->
            sb.append("• ${Arabic.ssid(r.ssid)} · ${Arabic.dbm(r.lastRssi)} · اتشافت ${r.seen} مرة · أول مرة ${Arabic.ago(r.firstSeen)} · آخر مرة ${Arabic.ago(r.lastSeen)}\n")
        }
        return ToolResult(true, sb.toString().trim(), JSONObject().put("count", rows.size), "nets=${rows.size}")
    }

    fun deviceHistory(limit: Int): ToolResult {
        val rows = RadioMemory.devices(limit)
        if (rows.isEmpty()) return ToolResult(false, "مفيش أجهزة متسجلة لسه.", summary = "empty")
        val sb = StringBuilder("آخر ${rows.size} جهاز:\n")
        rows.forEach { r ->
            sb.append("• ${r.ssid ?: r.mac} · ${Arabic.kindAr(r.kind)} · ${r.seen} مرة · آخر مرة ${Arabic.ago(r.lastSeen)}\n")
        }
        return ToolResult(true, sb.toString().trim(), JSONObject().put("count", rows.size), "devices=${rows.size}")
    }

    fun diff(minutes: Int): ToolResult {
        val from = System.currentTimeMillis() - minutes.coerceIn(1, 60 * 24 * 30) * 60_000L
        val (fresh, gone) = RadioMemory.newSince(from)
        if (fresh.isEmpty() && gone.isEmpty()) {
            return ToolResult(true, "مفيش فرق في آخر ${minutes} دقيقة: نفس الشبكات اللي كانت.", summary = "no diff")
        }
        val sb = StringBuilder("الفرق في آخر $minutes دقيقة:\n")
        if (fresh.isNotEmpty()) {
            sb.append("ظهر جديد (${fresh.size}):\n")
            fresh.take(10).forEach { sb.append("• ${Arabic.ssid(it.ssid)} · ${Arabic.dbm(it.lastRssi)} · ${Arabic.clock(it.firstSeen)}\n") }
        }
        if (gone.isNotEmpty()) {
            sb.append("غاب (${gone.size}):\n")
            gone.take(10).forEach { sb.append("• ${Arabic.ssid(it.ssid)} · آخر مرة ${Arabic.clock(it.lastSeen)}\n") }
        }
        return ToolResult(true, sb.toString().trim(), JSONObject().put("new", fresh.size).put("gone", gone.size), "new=${fresh.size} gone=${gone.size}")
    }

    fun watch(ssid: String): ToolResult {
        if (ssid.isBlank()) return ToolResult(false, "محتاج اسم الشبكة اللي أراقبها.", summary = "no ssid")
        RadioMemory.watch(ssid)
        val hits = RadioMemory.watchHits().filter { it.ssid.equals(ssid, ignoreCase = true) }
        val sb = StringBuilder("تمام، بقت مراقبة: «$ssid».")
        if (hits.isNotEmpty()) sb.append("\nوهي ظاهرة دلوقتي من ${Arabic.ago(hits.first().ts)} بإشارة ${Arabic.dbm(hits.first().rssi)}.")
        return ToolResult(true, sb.toString(), JSONObject().put("ssid", ssid), "watch=$ssid")
    }

    fun explain(target: String): ToolResult {
        if (target.isBlank()) return ToolResult(false, "قولي اسم الشبكة أو الماك اللي أشرحه.", summary = "no target")
        val row = RadioMemory.findNet(target)
        if (row == null) {
            val live = Radio.live.firstOrNull {
                it.mac.equals(target, true) || (it.ssid?.contains(target, true) == true)
            }
            if (live == null) {
                return ToolResult(false, "مش لاقي «$target» في السجل ولا في المسح الحالي.", summary = "not found")
            }
            return ToolResult(
                true,
                "${Arabic.ssid(live.ssid)} · ${live.mac} · إشارة ${Arabic.dbm(live.rssi)} (${Arabic.signal(live.rssi)})" +
                    ((live.channel?.let { " · قناة $it" }) ?: ""),
                JSONObject().put("mac", live.mac), "explain-live"
            )
        }
        val twins = RadioMemory.nets(2000).filter { it.ssid != null && it.ssid.equals(row.ssid, true) && it.mac != row.mac }
        val sb = StringBuilder()
        sb.append("${Arabic.ssid(row.ssid)} (${row.mac})\n")
        sb.append("• إشارة آخر مرة: ${Arabic.dbm(row.lastRssi)} (${Arabic.signal(row.lastRssi)})، وأقوى إشارة اتسجلت ${Arabic.dbm(row.bestRssi)}\n")
        sb.append("• اتشافت ${row.seen} مرة · أول مرة ${Arabic.ago(row.firstSeen)} · آخر مرة ${Arabic.ago(row.lastSeen)}\n")
        if ((row.channel ?: 0) > 0) sb.append("• القناة: ${row.channel}\n")
        val vendor = Arabic.vendorOf(row.mac)
        if (vendor.isNotEmpty()) sb.append("• الشركة المصنعة: $vendor\n")
        if (twins.isNotEmpty()) {
            sb.append("• في ${twins.size} نقطة تانية بنفس الاسم — ده طبيعي في الشبكات المتكررة، ومش دليل على تقليد.\n")
        } else {
            sb.append("• مفيش نقطة تانية بنفس الاسم في سجلك.\n")
        }
        return ToolResult(true, sb.toString().trim(), JSONObject().put("mac", row.mac), "explain=${row.mac}")
    }

    fun export(): ToolResult {
        val path = Radio.saveCsv()
            ?: return ToolResult(false, "مقدرتش أكتب الملف على /sdcard. اتأكد إن صلاحية التخزين مفتوحة.", summary = "export failed")
        val n = RadioMemory.countNets()
        return ToolResult(
            true,
            "صدّرت $n شبكة في ملف متوافق مع WiGLE:\n$path\nالملف على تليفونك بس، مرفوعش لحتة.",
            JSONObject().put("path", path).put("nets", n),
            "export nets=$n"
        )
    }
}
