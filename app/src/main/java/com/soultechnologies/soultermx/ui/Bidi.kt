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

    /**
     * The same isolation, applied to every Latin phrase inside an Arabic sentence.
     *
     * A sentence like "أداة كشف أجهزة بالـ ARP، ويجيب MAC" is one paragraph: the layout decides its
     * direction from the first strong character, so the Latin fragments and the punctuation around
     * them get reordered and the sentence reads wrong. Wrapping each fragment keeps the Arabic
     * sentence intact and stops the fragments from moving through it.
     *
     * A phrase, not a word: "apt update && apt install -y git" is one run, because the operators
     * between the words are part of it and would otherwise be placed by the Arabic rules.
     */
    fun mix(text: String): String {
        if (text.isEmpty()) return text
        // Nothing RTL in it: the paragraph is already the right direction.
        if (text.none { it.code >= 0x0590 }) return text
        // Already mixed: wrapping again would nest the isolates.
        if (text.indexOf(FSI) >= 0) return text
        val sb = StringBuilder(text.length + 16)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c.isAsciiLetter()) {
                var j = i
                while (j < text.length && text[j].isLatinPhraseChar()) {
                    // A space belongs to the phrase only when Latin follows it.
                    if (text[j] == ' ' && (j + 1 >= text.length || !text[j + 1].isLatinPhraseChar())) break
                    j++
                }
                var end = j
                while (end > i && (text[end - 1] == ' ' || text[end - 1] in SENTENCE_END)) end--
                if (end > i) {
                    sb.append(FSI).append(text, i, end).append(PDI)
                    if (end < j) sb.append(text, end, j)
                } else {
                    sb.append(text, i, j)
                }
                i = j
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
    }

    /** Full stops and the like close the sentence, they are not part of the Latin phrase. */
    private val SENTENCE_END = charArrayOf('.', ',', ':', ';', '!', '?')

    private fun Char.isAsciiLetter() = this in 'A'..'Z' || this in 'a'..'z'

    private fun Char.isLatinPhraseChar(): Boolean = when (this) {
        in 'A'..'Z', in 'a'..'z', in '0'..'9' -> true
        ' ', '-', '_', '.', '/', ':', '@', '%', '+', '=', '~', '&', '|', '>', '<', '*', '^', '$', '#' -> true
        else -> false
    }

    fun isolate(text: String): String {
        if (text.isEmpty()) return text
        val first = text.firstOrNull { it.isLetter() } ?: return text
        // Hebrew and Arabic and everything after them in the Unicode table: already RTL.
        if (first.code >= 0x0590) return text
        if (text.first() == FSI) return text
        return "$FSI$text$PDI"
    }
}
