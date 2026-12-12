package com.soultechnologies.soultermx.tools

import android.content.Context
import android.nfc.NfcAdapter

/**
 * Item 97: NFC, or an honest line saying this phone has no radio for it.
 *
 * The Redmi Note 7 has no NFC, so on this handset the card must say that rather than showing a
 * button that waits forever. On a phone that does have it, reading works the moment a tag is held
 * to the back; writing is refused unless the tag is writable and the text is confirmed first.
 */
object Nfc {

    data class State(val present: Boolean, val enabled: Boolean, val reason: String)

    fun state(ctx: Context): State = runCatching {
        val a = NfcAdapter.getDefaultAdapter(ctx)
        when {
            a == null -> State(false, false, "الموبايل ده مفيهوش راديو NFC")
            !a.isEnabled -> State(true, false, "NFC موجود في الموبايل بس مقفول من الإعدادات")
            else -> State(true, true, "NFC شغال")
        }
    }.getOrElse { State(false, false, "مش متاح: مقدرتش أسأل عن NFC") }

    /** The text in a tag's first NDEF record, or null when the tag carries none. */
    fun textOf(record: android.nfc.NdefRecord?): String? =
        runCatching { textOfPayload(record?.payload) }.getOrNull()

    /** The text in an NDEF text payload, skipping the status byte and the language code. */
    fun textOfPayload(payload: ByteArray?): String? = runCatching {
        if (payload == null) return null
        if (payload.isEmpty()) return null
        val langLen = payload[0].toInt() and 0x3f
        if (payload.size <= 1 + langLen) return null
        String(payload, 1 + langLen, payload.size - 1 - langLen, Charsets.UTF_8)
    }.getOrNull()

    fun hex(bytes: ByteArray?): String = bytes?.joinToString(":") { String.format("%02X", it) } ?: ""
}
