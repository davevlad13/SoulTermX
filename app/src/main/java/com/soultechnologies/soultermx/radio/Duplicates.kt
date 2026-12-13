package com.soultechnologies.soultermx.radio

/**
 * Two radios wearing one name.
 *
 * A mesh node and a repeater do this honestly, and an evil twin does it to be trusted. The app is
 * in no position to decide which: it reports that the name is shared, and whether the two radios
 * come from different manufacturers, and leaves the conclusion to him.
 */
object Duplicates {

    data class Suspect(val ssid: String, val macs: List<String>, val ouiCount: Int)

    private fun oui(mac: String): String = mac.uppercase().split(":").take(3).joinToString(":")

    /** Names carried by more than one BSSID, with how many different manufacturers are behind them. */
    fun sameName(items: List<Obs>): List<Suspect> =
        items.asSequence()
            .filter { it.isAp }
            .mapNotNull { o -> o.ssid?.takeIf { it.isNotBlank() }?.let { it to o.mac.uppercase() } }
            .groupBy({ it.first }, { it.second })
            .map { (ssid, macs) ->
                val distinct = macs.distinct()
                Suspect(ssid, distinct, distinct.map { oui(it) }.distinct().size)
            }
            .filter { it.macs.size > 1 }
            .sortedByDescending { it.macs.size }
            .toList()
}
