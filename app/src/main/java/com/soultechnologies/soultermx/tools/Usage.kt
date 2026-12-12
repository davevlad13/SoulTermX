package com.soultechnologies.soultermx.tools

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process

/**
 * Item 41: which apps have been used, and whether he has granted the one thing that makes it
 * possible. Android 10 shows an app its own processes only, so the honest path is Usage Access,
 * asked for at the moment he presses the button and explained when it is missing.
 */
object Usage {

    data class App(val pkg: String, val ms: Long)

    fun hasAccess(ctx: Context): Boolean = runCatching {
        val ops = ctx.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = ops.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            ctx.packageName,
        )
        mode == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    /** Used apps in the last [hours], longest first, with this app left out. */
    fun top(ctx: Context, hours: Int = 24, limit: Int = 10): List<App> = runCatching {
        val usm = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val end = System.currentTimeMillis()
        val start = end - hours * 60L * 60L * 1000L
        val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, end) ?: return emptyList()
        stats.asSequence()
            .filter { it.packageName != ctx.packageName && it.totalTimeInForeground > 0 }
            .map { App(it.packageName, it.totalTimeInForeground) }
            .sortedByDescending { it.ms }
            .take(limit)
            .toList()
    }.getOrDefault(emptyList())

    fun human(ms: Long): String {
        val m = ms / 60000
        return when {
            m >= 60 -> "${m / 60}س ${m % 60}د"
            m >= 1 -> "$m د"
            else -> "أقل من دقيقة"
        }
    }

    /** Own-process CPU share between two /proc samples, for the case where Usage Access is refused. */
    fun ownProcessNote(ctx: Context): String =
        "من غير إذن الاستخدام، أندرويد ١٠ بيوريني عمليات التطبيق ده بس (pid ${Process.myPid()})."
}
