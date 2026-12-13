package com.soultechnologies.soultermx.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.soultechnologies.soultermx.R

/**
 * Item 30: a home-screen widget with the two numbers he asks about, and a way in.
 *
 * It reads the same counters the radio screen reads and refreshes every half hour, which is what
 * Android allows a widget without a foreground service. Tapping it opens the app; it does not start
 * a scan behind his back.
 */
class SoulWidget : AppWidgetProvider() {

    override fun onUpdate(ctx: Context, manager: AppWidgetManager, ids: IntArray) {
        val nets = runCatching { com.soultechnologies.soultermx.radio.RadioMemory.countNets() }.getOrDefault(0)
        val devices = runCatching { com.soultechnologies.soultermx.radio.RadioMemory.countDevices() }.getOrDefault(0)
        val views = RemoteViews(ctx.packageName, R.layout.widget_soultermx)
        views.setTextViewText(R.id.widget_line, "الشبكات: $nets · الأجهزة: $devices")
        val open = Intent(ctx, Class.forName("com.soultechnologies.soultermx.MainActivity"))
        val pi = PendingIntent.getActivity(ctx, 0, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        views.setOnClickPendingIntent(R.id.widget_open, pi)
        views.setOnClickPendingIntent(R.id.widget_title, pi)
        ids.forEach { manager.updateAppWidget(it, views) }
    }
}
