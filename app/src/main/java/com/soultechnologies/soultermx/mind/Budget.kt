package com.soultechnologies.soultermx.mind

/**
 * Items 5 and 18: which model a request should use, and how much it may generate on this battery.
 *
 * Both are decisions, not prompt text. Nothing here touches the pinned prompt, the grammar or the
 * tool catalogue; it only decides which already-configured model is loaded and how many tokens a
 * generation may run to.
 */
object Budget {

    enum class Kind { ROUTE, SHORT, LONG }

    /** A routing decision or a yes/no question is short; anything open-ended gets the long budget. */
    fun kind(request: String): Kind {
        val t = request.trim()
        if (t.isEmpty()) return Kind.SHORT
        val longMarkers = listOf("اشرح", "لماذا", "ليه", "قارن", "اكتب", "خطة", "explain", "compare", "why", "write")
        // A long marker wins over brevity: "اشرح..." is a long answer even when the sentence is short.
        if (longMarkers.any { t.contains(it, ignoreCase = true) } || t.length > 160) return Kind.LONG
        // Everything else is short. A routing decision is decided by the router itself, not by the
        // length of a sentence, so guessing ROUTE here would only mislabel ordinary commands.
        return Kind.SHORT
    }

    /** Token cap for a kind, before the battery is considered. */
    fun baseCap(kind: Kind): Int = when (kind) {
        Kind.ROUTE -> 48
        Kind.SHORT -> 128
        Kind.LONG -> 320
    }

    /**
     * The cap actually used: on a low battery and not charging, everything is cut to a quarter, so a
     * long answer becomes a short one instead of a dead phone. The card says the number in force.
     */
    fun cap(kind: Kind, batteryPercent: Int, charging: Boolean): Int {
        val base = baseCap(kind)
        if (charging || batteryPercent >= 20) return base
        return maxOf(24, base / 4)
    }

    /**
     * The talker's token cap for this request, on this battery. Reads the battery through the app
     * context, and falls back to the configured cap when anything about that read fails, so a
     * missing battery service can never shorten an answer.
     */
    fun talkerCap(request: String, configured: Int): Int = runCatching {
        val ctx = com.soultechnologies.soultermx.Env.app
        val bm = ctx.getSystemService(android.content.Context.BATTERY_SERVICE) as? android.os.BatteryManager
            ?: return configured
        val pct = bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val charging = bm.isCharging
        val kind = kind(request)
        val cap = cap(kind, pct, charging)
        minOf(configured, cap)
    }.getOrDefault(configured)

    fun describe(kind: Kind, batteryPercent: Int, charging: Boolean): String {
        val cap = cap(kind, batteryPercent, charging)
        val why = if (!charging && batteryPercent < 20) "بطارية $batteryPercent% ومش على الشاحن — قللت الحد" else "بطارية $batteryPercent%"
        return "$why · الحد $cap توكن"
    }
}
