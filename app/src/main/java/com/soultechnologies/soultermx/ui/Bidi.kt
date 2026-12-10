package com.soultechnologies.soultermx.ui

/**
 * Bidi isolation for the few places a Latin string lands inside an Arabic, right-to-left layout.
 *
 * The layout decides the paragraph direction from the first strong character of the whole string.
 * When the string is an English answer in an RTL bubble, the paragraph is RTL and every number and
 * punctuation mark inside it is placed by the Arabic rules: his screen showed
 * "The result of running the tool radio_scan is networks and 425 devices connected to any 62 .network"
 * for what was one plain English sentence. Wrapping the run in a First-Strong Isolate (U+2068) and a
 * Pop Directional Isolate (U+2069) tells the layout to work out the direction from the run itself,
 * which is what an English sentence needs.
 *
 * Arabic strings are returned untouched: they already match the paragraph.
 */
object Bidi {

    private const val FSI = '\u2068'
    private const val PDI = '\u2069'

    fun isolate(text: String): String {
        if (text.isEmpty()) return text
        val first = text.firstOrNull { it.isLetter() } ?: return text
        // Hebrew and Arabic and everything after them in the Unicode table: already RTL.
        if (first.code >= 0x0590) return text
        if (text.first() == FSI) return text
        return "$FSI$text$PDI"
    }
}
