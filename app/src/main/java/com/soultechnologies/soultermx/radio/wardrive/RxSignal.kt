package com.soultechnologies.soultermx.radio.wardrive

/**
 * What a received frame's signal actually is, and when the card is not telling us.
 *
 * The rt2800 receive descriptor (RXWI, 16 bytes on this part) carries one AGC value per receive
 * chain in word 2, bytes 8, 9 and 10. The kernel converts each one in rt2800_agc_to_rssi:
 *
 *     rssi = base - offset - lna_gain - raw          base = -12 on 2.4GHz for a 5390
 *
 * and then keeps the strongest of the three. A raw value of 0 means "no reading" and is not a
 * signal strength, so it is never turned into one here.
 *
 * Two rules live here, both learned from his own screen:
 *
 *  - No ceiling. The old code clamped every value into -120..-20, so a chip reporting anything
 *    stronger than -20 dBm printed exactly -20 for every single device and the whole list looked
 *    constant. A clamp on a measurement is a lie with a plausible shape.
 *  - Out of band is unknown, not a number. A passive 2.4GHz card cannot report a positive dBm. If
 *    the arithmetic lands there, the descriptor is not carrying a usable reading and the row says
 *    so instead of inventing a value, because he uses this number to judge near from far.
 */
object RxSignal {

    /** No usable reading. Never printed as a number. */
    const val UNKNOWN = Int.MIN_VALUE

    private const val BASE_2GHZ = -12
    private const val STRONGEST_PLAUSIBLE = 0
    private const val WEAKEST_PLAUSIBLE = -100

    /** One receive chain, straight from the kernel's own arithmetic. */
    fun chain(raw: Int, offset: Int, lnaGain: Int): Int =
        if (raw == 0) UNKNOWN else BASE_2GHZ - offset - lnaGain - raw

    /** The strongest chain that lands in a band a 2.4GHz receiver can physically report. */
    fun best(vararg chains: Int): Int {
        var out = UNKNOWN
        for (c in chains) {
            if (c == UNKNOWN) continue
            if (c >= STRONGEST_PLAUSIBLE || c < WEAKEST_PLAUSIBLE) continue
            if (out == UNKNOWN || c > out) out = c
        }
        return out
    }

    fun known(dbm: Int): Boolean = dbm != UNKNOWN

    /** What goes on the row: the number, or a dash when there is no reading. */
    fun show(dbm: Int): String = if (known(dbm)) "$dbm dBm" else "—"
}

/**
 * The only channels this app will print or pass on.
 *
 * A channel is one number: 1..14 on 2.4GHz, 36..165 on 5GHz. Anything else is a misread field, and
 * a row that shows a misread field is worse than a row that shows none.
 */
object Channels {
    fun legal(ch: Int): Int? = when (ch) {
        in 1..14 -> ch
        in 36..165 -> ch
        else -> null
    }

    /** The channel a frequency sits on, for rows that only carry a frequency. */
    fun ofFreq(mhz: Int): Int? = when {
        mhz == 2484 -> 14
        mhz in 2412..2472 -> (mhz - 2407) / 5
        mhz in 5000..5900 -> (mhz - 5000) / 5
        else -> null
    }
}
