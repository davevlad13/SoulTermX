package com.soultechnologies.soultermx.tools

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Item 108: named places with a radius, and whether he is inside one.
 *
 * The honest limit is on the card: this is a check, not a background fence. Android 10 will not
 * let the app watch location in the background without a permission he has not granted, so the
 * screen checks while it is open and says so instead of promising a fence that never fires.
 */
object Places {

    data class Place(val id: Int, val name: String, val lat: Double, val lon: Double, val radiusM: Int)

    fun distanceM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * r * asin(sqrt(a))
    }

    fun inside(p: Place, lat: Double, lon: Double): Boolean = distanceM(p.lat, p.lon, lat, lon) <= p.radiusM

    fun encode(list: List<Place>): String = list.joinToString("\n") { "${it.id}|${it.name}|${it.lat}|${it.lon}|${it.radiusM}" }

    fun decode(s: String): List<Place> = s.split("\n").mapNotNull { line ->
        val p = line.split("|")
        if (p.size < 5) null else {
            val lat = p[2].toDoubleOrNull() ?: return@mapNotNull null
            val lon = p[3].toDoubleOrNull() ?: return@mapNotNull null
            Place(p[0].toIntOrNull() ?: return@mapNotNull null, p[1], lat, lon, p[4].toIntOrNull() ?: 200)
        }
    }

    /** A short line for the notification, in the words he would use. */
    fun line(p: Place, lat: Double, lon: Double): String {
        val d = distanceM(p.lat, p.lon, lat, lon).toInt()
        return if (d <= p.radiusM) "انت جوه ${p.name} (على بعد $d متر)" else "انت بره ${p.name} (على بعد $d متر)"
    }
}
