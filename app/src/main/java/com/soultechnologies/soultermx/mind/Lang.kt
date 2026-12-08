package com.soultechnologies.soultermx.mind

/**
 * The language of the app's interface, and nothing else.
 *
 * Ahmed asked on 2026-12-08 for the interface in Arabic while the mind stays English and untouched:
 * "انا عايز واجهة التطبيق تبقى عربي، بس من غير تأثير على الموديل المتدرب انجليزي". So this is Arabic,
 * fixed, and it is deliberately not connected to the prompt: the mind's language is [MindLang],
 * which is English and has no switch anywhere in the app.
 *
 * If an English interface is ever wanted, the switch goes here and writes a preference. It must
 * never reach Prompt, ToolManifest.catalogueLine or the profile's prompt text.
 */
enum class Lang(val code: String, val label: String) {
    EN("en", "English"),
    AR("ar", "عربي");

    companion object {
        /** The interface language. Arabic, fixed. */
        val current: Lang get() = AR
    }
}

/**
 * The language the mind thinks and answers in: English, fixed, not switchable from the app.
 *
 * The prompt, the tool catalogue, the examples and the rules are English bytes that two fine-tunes
 * train on, so nothing he taps may move them. Everything on the prompt side reads this, never [Lang].
 */
object MindLang {
    val current: Lang get() = Lang.EN
}

/** Pick the line for the language in force. Keeps both texts next to each other in the source. */
object Txt {
    fun t(en: String, ar: String): String = if (Lang.current == Lang.AR) ar else en
}
