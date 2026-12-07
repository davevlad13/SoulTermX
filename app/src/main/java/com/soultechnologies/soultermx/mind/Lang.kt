package com.soultechnologies.soultermx.mind

import android.content.Context
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import com.soultechnologies.soultermx.Env

/**
 * The language the mind thinks and answers in. English is the default since 2026-12-08, when
 * Ahmed said he does not want Arabic any more: what he cares about is the model understanding
 * him and calling the right tool. Arabic stays one switch away, and the Arabic matcher in front
 * of the model never goes away, so an Arabic sentence still works in English mode.
 *
 * One setting, and it moves the prompt and the answers together: the prompt is generated from
 * ToolManifest in this language, and the model is told to answer in it.
 */
enum class Lang(val code: String, val label: String) {
    EN("en", "English"),
    AR("ar", "عربي");

    companion object {
        private val prefs get() = Env.app.getSharedPreferences("soultermx", Context.MODE_PRIVATE)

        private var state: MutableState<Lang>? = null

        /** The setting. Lazy and tolerant: a plain JVM test has no phone to ask. */
        var current: Lang
            get() = held().value
            private set(v) {
                held().value = v
                runCatching { prefs.edit().putString("lang", v.code).apply() }
            }

        /** Flip the setting. Writes it down so the next start comes up in the same language. */
        fun pick(v: Lang) {
            current = v
        }

        private fun held(): MutableState<Lang> = state ?: (
            mutableStateOf(runCatching { if (prefs.getString("lang", "en") == "ar") AR else EN }.getOrDefault(EN))
                .also { state = it }
            )
    }
}

/** Pick the line for the language in force. Keeps both texts next to each other in the source. */
object Txt {
    fun t(en: String, ar: String): String = if (Lang.current == Lang.AR) ar else en
}
