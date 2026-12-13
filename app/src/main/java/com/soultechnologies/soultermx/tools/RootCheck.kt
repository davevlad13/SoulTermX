package com.soultechnologies.soultermx.tools

import java.io.File

/**
 * Items 86 and 101: whether this phone is rooted right now, checked when the card opens.
 *
 * Neither card is removed from the app. If there is root, the card does the thing; if there is not,
 * it says what is needed, why, and what would have to change. Nothing here shows a switch that
 * looks armed and does nothing.
 */
object RootCheck {

    /** su in the usual places and actually runnable, not merely present. */
    fun hasRoot(): Boolean = runCatching {
        val candidates = listOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/su/bin/su", "/system/sd/xbin/su")
        val present = candidates.any { File(it).exists() }
        if (!present) return false
        val r = SysTools.run(listOf("su", "-c", "id"), timeoutMs = 4000)
        r.first == 0 && r.second.contains("uid=0")
    }.getOrDefault(false)

    fun why(): String =
        "الأمر ده محتاج روت: التطبيق لازم يشتغل بصلاحيات النظام عشان يوصل للراديو بوضع المراقبة أو يشغّل خدمة زي frida-server. " +
            "من غير روت مفيش طريقة شرعية تعمل كده، وأي زرار بيدّعي إنه بيعملها هيكذب عليك."
}
