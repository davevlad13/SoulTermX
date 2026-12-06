package com.soultechnologies.soultermx.radio.wardrive

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** One GPS fix shared by the CSV export, the map and the history rows. */
object Geo {
    var lat by mutableDoubleStateOf(0.0)
        private set
    var lon by mutableDoubleStateOf(0.0)
        private set
    var alt by mutableDoubleStateOf(0.0)
        private set
    var acc by mutableDoubleStateOf(0.0)
        private set
    var hasFix by mutableStateOf(false)
        private set
    var note by mutableStateOf("")
        private set

    private var lm: LocationManager? = null
    private var listener: LocationListener? = null

    fun permitted(ctx: Context): Boolean = runCatching {
        ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    fun start(ctx: Context) {
        if (listener != null) return
        if (!permitted(ctx)) {
            note = "محتاج صلاحية الموقع عشان الإحداثيات تتسجل مع كل شبكة في السجل وفي ملف CSV."
            return
        }
        val m = runCatching { ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager }.getOrNull()
        if (m == null) {
            note = "خدمة الموقع مش متاحة على الجهاز ده."
            return
        }
        lm = m
        val l = object : LocationListener {
            override fun onLocationChanged(location: Location) = take(location)
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }
        listener = l
        var started = false
        for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            runCatching {
                m.getLastKnownLocation(p)?.let { take(it) }
                m.requestLocationUpdates(p, 1000L, 0.5f, l)
                started = true
            }
        }
        note = if (started) "بنستنى إشارة GPS… أول ما تيجي هتتسجل مع كل شبكة." else
            "مش قادر أشغّل GPS. اتأكد إن الموقع مفتوح من إعدادات الموبايل."
    }

    private fun take(l: Location) {
        lat = l.latitude
        lon = l.longitude
        alt = l.altitude
        acc = l.accuracy.toDouble()
        hasFix = true
        note = "إشارة GPS شغالة."
    }

    fun stop() {
        runCatching { listener?.let { lm?.removeUpdates(it) } }
        listener = null
        note = "GPS وقف."
    }

    fun label(): String =
        if (hasFix) String.format(java.util.Locale.US, "%.5f, %.5f ±%.0f م", lat, lon, acc) else "مفيش إشارة لسه"
}
