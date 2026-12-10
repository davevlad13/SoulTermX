package com.soultechnologies.soultermx.mind

import com.soultechnologies.soultermx.radio.wardrive.RxSignal

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Egyptian Arabic, the way it is spoken: short sentences, no فصحى ceremony.
 * Predictable answers are written from templates so they are instant, consistent and
 * never invented by a 0.5B model. The model only speaks when he asks something open.
 */
object Arabic {

    private val timeFmt = SimpleDateFormat("HH:mm", Locale.US)
    private val dateFmt = SimpleDateFormat("d MMM", Locale.US)

    /** Fold the differences that matter for matching: hamza forms, ya/alef maqsura, ta marbuta. */
    fun normalize(s: String): String {
        var out = s.trim().lowercase()
        out = out.replace(Regex("[\u064B-\u0652\u0670\u0640]"), "")
        out = out.replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا')
        out = out.replace('ى', 'ي').replace('ة', 'ه').replace('ؤ', 'و').replace('ئ', 'ي')
        out = out.replace(Regex("\\s+"), " ")
        return out
    }

    fun clock(ts: Long): String = timeFmt.format(Date(ts))

    fun day(ts: Long): String = dateFmt.format(Date(ts))

    fun ago(ts: Long): String {
        val d = (System.currentTimeMillis() - ts) / 1000
        return when {
            d < 60 -> "لسه"
            d < 3600 -> "من ${d / 60} دقيقة"
            d < 86400 -> "من ${d / 3600} ساعة"
            d < 86400 * 30 -> "من ${d / 86400} يوم"
            else -> "من ${d / (86400 * 30)} شهر"
        }
    }

    fun signal(rssi: Int): String = when {
        !RxSignal.known(rssi) -> "مش مقروءة"
        rssi >= -55 -> "قوي"
        rssi >= -70 -> "متوسط"
        rssi >= -85 -> "ضعيف"
        else -> "ضعيف خالص"
    }

    /** A signal reading, or an honest gap where the card gave none. */
    fun dbm(rssi: Int): String = if (RxSignal.known(rssi)) "$rssi dBm" else "إشارة غير مقروءة"

    fun ssid(name: String?): String = if (name.isNullOrBlank()) "شبكة مخفية" else "«$name»"

    fun mac(m: String): String = if (m.length >= 8) m.uppercase() else m

    fun kindAr(kind: String): String = when (kind) {
        "BLE" -> "بلوتوث"
        "CELL" -> "شبكة محمول"
        else -> "واي فاي"
    }

    fun vendorOf(mac: String): String {
        val oui = mac.lowercase().take(8)
        return when (oui) {
            "b4:1e:52", "70:c9:4e", "3c:91:80", "d8:f3:bc" -> "كاميرا مراقبة (Flock)"
            else -> ""
        }
    }

    fun joinLines(lines: List<String>, max: Int = 12): String {
        if (lines.isEmpty()) return ""
        val head = lines.take(max)
        val rest = lines.size - head.size
        return head.joinToString("\n") + if (rest > 0) "\n…و$rest كمان" else ""
    }

    /** The greeting card the mind leaves after a night of consolidation. */
    fun morningCard(learned: Int, improved: Int, dropped: Int, topSkill: String?, actions: Int): String {
        val sb = StringBuilder()
        sb.append("صباح الخير. ")
        if (actions == 0) {
            sb.append("امبارح مكنش فيه شغل كتير، فمفيش حاجة جديدة اتعلمتها.")
        } else {
            sb.append("امبارح نفّذت $actions أمر. ")
            when {
                learned > 0 -> sb.append("اتعلمت $learned مهارة جديدة")
                improved > 0 -> sb.append("حسّنت $improved مهارة")
                else -> sb.append("مالقيتش نمط جديد أتعلمه")
            }
            if (dropped > 0) sb.append("، وشلت $dropped تكرار")
            sb.append(". ")
            if (topSkill != null) sb.append("أهم حاجة اتعلمتها: $topSkill. ")
            sb.append("جرّب تقولي نفس الطلب النهاردة وشوف هيبقى أسرع.")
        }
        return sb.toString()
    }
}
