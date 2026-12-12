package com.soultechnologies.soultermx.bubble

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat

/**
 * Item 27: a small floating bubble that opens the app.
 *
 * It needs the overlay permission, which only he can grant, and it says so at the moment it is used.
 * The bubble is a single tap target that opens the chat; it does not listen to the microphone on its
 * own, and the card says that too, because a bubble that quietly recorded would be a different and
 * much worse thing.
 */
class BubbleService : Service() {

    companion object {
        const val CHANNEL = "bubble"
        @Volatile var running = false
            private set

        fun canDraw(ctx: Context): Boolean =
            Build.VERSION.SDK_INT < 23 || android.provider.Settings.canDrawOverlays(ctx)

        fun start(ctx: Context) {
            val i = Intent(ctx, BubbleService::class.java)
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, BubbleService::class.java))
        }

        fun permissionIntent(ctx: Context): Intent =
            Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:" + ctx.packageName))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private var view: View? = null
    private var wm: WindowManager? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(4343, notification())
        if (running) return START_STICKY
        if (!canDraw(this)) { stopSelf(); return START_NOT_STICKY }
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40; y = 400
        }
        val bubble = TextView(this).apply {
            text = "◉"
            textSize = 26f
            setTextColor(0xFF7FFFD4.toInt())
            setPadding(16, 8, 16, 8)
            setBackgroundColor(0xCC11161A.toInt())
            setOnClickListener {
                val open = Intent(this@BubbleService, Class.forName("com.soultechnologies.soultermx.MainActivity"))
                open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { startActivity(open) }
            }
            setOnTouchListener(object : View.OnTouchListener {
                private var dx = 0f
                private var dy = 0f
                private var moved = false
                override fun onTouch(v: View, e: MotionEvent): Boolean {
                    when (e.action) {
                        MotionEvent.ACTION_DOWN -> { dx = e.rawX - params.x; dy = e.rawY - params.y; moved = false }
                        MotionEvent.ACTION_MOVE -> {
                            params.x = (e.rawX - dx).toInt(); params.y = (e.rawY - dy).toInt()
                            moved = true
                            runCatching { wm?.updateViewLayout(v, params) }
                        }
                        MotionEvent.ACTION_UP -> if (!moved) v.performClick()
                    }
                    return true
                }
            })
        }
        view = bubble
        runCatching { wm?.addView(bubble, params) }.onFailure { stopSelf(); return START_NOT_STICKY }
        running = true
        return START_STICKY
    }

    private fun notification() = runCatching {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CHANNEL, "الفقاعة", NotificationManager.IMPORTANCE_MIN))
        NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentTitle("الفقاعة شغالة")
            .setOngoing(true)
            .build()
    }.getOrNull() ?: throw IllegalStateException("no notification")

    override fun onDestroy() {
        running = false
        runCatching { view?.let { wm?.removeView(it) } }
        view = null
        super.onDestroy()
    }
}
