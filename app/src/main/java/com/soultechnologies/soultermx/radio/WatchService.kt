package com.soultechnologies.soultermx.radio

import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.soultechnologies.soultermx.Diag

/**
 * Keeps a watching scan alive while he is not looking at the screen.
 *
 * A scan is a thread, and a thread in a backgrounded process is what Android 10 and MIUI are
 * happiest to kill. The service is the only honest way to promise "it will tell me when that
 * network shows up": it holds the process up and shows one quiet line in the shade while it does.
 */
class WatchService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        runCatching { startForeground(ID, build()) }
        Diag.log("Watch", "خدمة المراقبة اشتغلت")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        runCatching { stopForeground(true) }
        Diag.log("Watch", "خدمة المراقبة وقفت")
        super.onDestroy()
    }

    private fun build(): Notification {
        WatchAlert.channel(this)
        return NotificationCompat.Builder(this, WatchAlert.CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("بيراقب الشبكات اللي انت متابعها")
            .setContentText("سيب التطبيق شغال، وهقولك أول ما شبكة منهم تظهر.")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    companion object {
        private const val ID = 7
        private const val ACTION_STOP = "com.soultechnologies.soultermx.STOP_WATCH"

        fun start(ctx: Context) {
            runCatching {
                val i = Intent(ctx, WatchService::class.java)
                if (android.os.Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
            }
        }

        fun stop(ctx: Context) {
            runCatching {
                ctx.stopService(Intent(ctx, WatchService::class.java))
                (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(ID)
            }
        }
    }
}
