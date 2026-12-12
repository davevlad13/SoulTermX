package com.soultechnologies.soultermx.tools

/**
 * Items 64, 95 and 96: Bluetooth LE, decoded and read.
 *
 * The decoding is pure and pinned by tests: flags, a complete local name, service UUIDs, and the
 * iBeacon manufacturer block with its uuid, major, minor and reference power. The distance figure is
 * an estimate from RSSI and the advertised reference power, and the card calls it an estimate.
 */
object Ble {

    data class Advert(
        val name: String?,
        val services: List<String>,
        val ibeacon: IBeacon?,
        val txPower: Int?,
        val connectable: Boolean,
    )

    data class IBeacon(val uuid: String, val major: Int, val minor: Int, val refPower: Int)

    /** The service UUIDs in an advertising payload, as hex strings. */
    fun services(data: ByteArray): List<String> {
        val out = ArrayList<String>()
        var i = 0
        while (i + 1 < data.size) {
            val len = data[i].toInt() and 0xff
            if (len == 0) break
            val type = data[i + 1].toInt() and 0xff
            val start = i + 2
            val end = minOf(i + 1 + len, data.size)
            if (type == 0x02 || type == 0x03) {
                var j = start
                while (j + 1 < end) {
                    val v = (data[j].toInt() and 0xff) or ((data[j + 1].toInt() and 0xff) shl 8)
                    out.add(String.format("%04X", v))
                    j += 2
                }
            } else if (type == 0x04 || type == 0x05) {
                var j = start
                while (j + 3 < end) {
                    val v = (data[j].toInt() and 0xff) or ((data[j + 1].toInt() and 0xff) shl 8) or
                        ((data[j + 2].toInt() and 0xff) shl 16) or ((data[j + 3].toInt() and 0xff) shl 24)
                    out.add(String.format("%08X", v))
                    j += 4
                }
            }
            i += len + 1
        }
        return out
    }

    fun name(data: ByteArray): String? {
        var i = 0
        while (i < data.size) {
            val len = data[i].toInt() and 0xff
            if (len == 0 || i + len >= data.size + 1) break
            val type = data[i + 1].toInt() and 0xff
            if (type == 0x08 || type == 0x09) {
                val start = i + 2
                val end = minOf(i + 1 + len, data.size)
                if (start < end) return String(data, start, end - start, Charsets.UTF_8).trim()
            }
            i += len + 1
        }
        return null
    }

    /** The Apple iBeacon block: 0x4C00, type 0x02, length 0x15, then uuid, major, minor, power. */
    fun ibeacon(data: ByteArray): IBeacon? {
        var i = 0
        while (i < data.size) {
            val len = data[i].toInt() and 0xff
            if (len == 0 || i + len >= data.size + 1) break
            val type = data[i + 1].toInt() and 0xff
            if (type == 0x16 && len >= 0x1A) {
                val b = i + 2
                val isApple = (data[b].toInt() and 0xff) == 0x4C && (data[b + 1].toInt() and 0xff) == 0x00
                val isBeacon = (data[b + 2].toInt() and 0xff) == 0x02 && (data[b + 3].toInt() and 0xff) == 0x15
                if (isApple && isBeacon) {
                    val u = ByteArray(16)
                    System.arraycopy(data, b + 4, u, 0, 16)
                    val hex = u.joinToString("") { String.format("%02x", it) }
                    val uuid = hex.substring(0, 8) + "-" + hex.substring(8, 12) + "-" + hex.substring(12, 16) + "-" +
                        hex.substring(16, 20) + "-" + hex.substring(20, 32)
                    val major = ((data[b + 20].toInt() and 0xff) shl 8) or (data[b + 21].toInt() and 0xff)
                    val minor = ((data[b + 22].toInt() and 0xff) shl 8) or (data[b + 23].toInt() and 0xff)
                    val power = data[b + 24].toInt()
                    return IBeacon(uuid, major, minor, power)
                }
            }
            i += len + 1
        }
        return null
    }

    fun decode(data: ByteArray, connectable: Boolean = false): Advert = Advert(
        name = name(data),
        services = services(data),
        ibeacon = ibeacon(data),
        txPower = ibeacon(data)?.refPower,
        connectable = connectable,
    )

    /** Rough metres from RSSI and the reference power at one metre. An estimate, not a measurement. */
    fun metres(rssi: Int, refPower: Int = -59): Double {
        val ratio = (refPower - rssi) / 20.0
        return Math.pow(10.0, ratio)
    }

    fun distanceLine(rssi: Int, refPower: Int = -59): String {
        val m = metres(rssi, refPower)
        return when {
            m < 1 -> "قريب جدًا (أقل من متر)"
            m < 10 -> String.format("حوالي %.1f متر", m)
            else -> String.format("حوالي %.0f متر", m)
        } + " — تقدير"
    }
}
