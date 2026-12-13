package com.soultechnologies.soultermx.ui

import android.content.Context
import android.content.Intent
import com.soultechnologies.soultermx.mind.Mind

/** Share one line through whatever the phone offers. Nothing leaves until he picks an app. */
internal fun shareText(ctx: Context, text: String) {
    runCatching {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        ctx.startActivity(
            Intent.createChooser(send, "شارك").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

/**
 * The sentence that produced this answer: the nearest user line above it in the same list.
 *
 * The visible transcript is the truth here, not a field on the answer: a line restored from the
 * database has no link back to its question, and walking up what he can see is what "ask that
 * again" means to him anyway.
 */
internal fun promptBefore(line: Mind.Line): String? {
    val at = Mind.lines.indexOf(line)
    if (at < 0) return null
    for (i in at downTo 0) {
        val l = Mind.lines[i]
        if (l.role == "user") return l.text
    }
    return null
}
