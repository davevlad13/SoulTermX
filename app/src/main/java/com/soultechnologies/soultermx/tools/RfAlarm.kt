package com.soultechnologies.soultermx.tools

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat

/**
 * Item 71: an alarm on signal strength, for one network he names.
 *
 * It fires when the signal crosses the threshold he set, once per crossing, so a network sitting at
 * the edge does not buzz all evening. It runs on the scan path the app already has, which means it
 * works while the radio screen or the watch service is running and not otherwise, and the card says
 * that instead of implying a background daemon.
 */
object RfAlarm {

    const val CHANNEL = "rf_alarm"

    data class Rule(val ssid: String, val thresholdDbm: Int, val stronger: Boolean)

    fun encode(r: Rule): String = "${r.ssid}|${r.thresholdDbm}|${if (r.stronger) 1 else 0}"

    fun decode(s: String): Rule? {
        val p = s.split("|")
        if (p.size < 3 || p[0].isBlank()) return null
        val t = p[1].toIntOrNull() ?: return null
        return Rule(p[0], t, p[2] == "1")
    }

    /** True when this reading should raise the alarm, given the previous one. */
    fun crosses(rule: Rule, previous: Int?, now: Int): Boolean {
        if (rule.stronger) {
            val hit = now >= rule.thresholdDbm
            return hit && (previous == null || previous < rule.thresholdDbm)
        }
        val hit = now <= rule.thresholdDbm
        return hit && (previous == null || previous > rule.thresholdDbm)
    }

    fun channel(ctx: Context) {
        runCatching {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL, "إنذار إشارة", NotificationManager.IMPORTANCE_HIGH))
            }
        }
    }

    fun fire(ctx: Context, rule: Rule, rssi: Int) {
        runCatching {
            channel(ctx)
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val n = NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle(if (rule.stronger) "الإشارة قويت" else "الإشارة ضعفت")
                .setContentText("${rule.ssid} · $rssi dBm (الحد ${rule.thresholdDbm})")
                .setAutoCancel(true)
                .build()
            nm.notify(4300 + (rule.ssid.hashCode() and 0xff), n)
        }
    }
}
