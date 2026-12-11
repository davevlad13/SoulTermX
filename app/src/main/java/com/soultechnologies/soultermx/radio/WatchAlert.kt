package com.soultechnologies.soultermx.radio

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import com.soultechnologies.soultermx.Diag

/**
 * Tells him when a network he asked about actually shows up.
 *
 * The watch list already existed and the table now saves, so this only adds the part that reaches
 * him when the app is not on screen: one notification per watched network per ten minutes, so a
 * network that stays in range does not turn into a stream of them.
 */
object WatchAlert {

    const val CHANNEL = "watch"

    private val lastPost = java.util.concurrent.ConcurrentHashMap<String, Long>()

    fun channel(ctx: Context) {
        runCatching {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL, "شبكات بتتابعها", NotificationManager.IMPORTANCE_DEFAULT)
                )
            }
        }
    }

    /** One notification for each watched network in this batch that has not just been announced. */
    fun seen(ctx: Context, items: List<Obs>) {
        val watched = runCatching { RadioMemory.watches() }.getOrDefault(emptyList())
        if (watched.isEmpty() || items.isEmpty()) return
        val now = System.currentTimeMillis()
        for (o in items) {
            if (!o.isAp) continue
            val ssid = o.ssid?.takeIf { it.isNotBlank() } ?: continue
            if (watched.none { it.equals(ssid, ignoreCase = true) }) continue
            val prev = lastPost[ssid]
            if (prev != null && now - prev < 10 * 60_000L) continue
            lastPost[ssid] = now
            post(ctx, ssid, o)
        }
    }

    private fun post(ctx: Context, ssid: String, o: Obs) {
        runCatching {
            channel(ctx)
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val n = NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_menu_mylocation)
                .setContentTitle("ظهرت شبكة بتتابعها")
                .setContentText(ssid + " · " + o.rssi + " dBm")
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .build()
            nm.notify(4100 + (ssid.hashCode() and 0xffff), n)
            Diag.log("Watch", "ظهرت $ssid (${o.rssi} dBm)")
        }
    }

    fun clear(ssid: String) { lastPost.remove(ssid) }
}
