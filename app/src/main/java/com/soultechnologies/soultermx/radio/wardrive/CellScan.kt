package com.soultechnologies.soultermx.radio.wardrive

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.telephony.CellInfo
import android.telephony.TelephonyManager
import com.soultechnologies.soultermx.radio.Obs
import com.soultechnologies.soultermx.radio.Radio
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** One Android modem read. Its result and status are local to this request. */
object CellScan {
    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    fun read(ctx: Context): Radio.DeviceRead {
        blocked(ctx)?.let { return Radio.DeviceRead(emptyList(), it) }
        val tm = ctx.getSystemService(TelephonyManager::class.java)
            ?: return Radio.DeviceRead(emptyList(), "مفيش راديو محمول")
        val (cells, reason) = readOnce(tm)
        val wall = System.currentTimeMillis()
        val elapsed = android.os.SystemClock.elapsedRealtime()
        val rows = cells.mapNotNull { ci ->
            val (id, strength) = when (ci) {
                is android.telephony.CellInfoLte -> ci.cellIdentity to ci.cellSignalStrength
                is android.telephony.CellInfoWcdma -> ci.cellIdentity to ci.cellSignalStrength
                is android.telephony.CellInfoGsm -> ci.cellIdentity to ci.cellSignalStrength
                is android.telephony.CellInfoCdma -> ci.cellIdentity to ci.cellSignalStrength
                else -> if (Build.VERSION.SDK_INT >= 29) ci.cellIdentity to ci.cellSignalStrength else return@mapNotNull null
            }
            val stamp = ci.timeStamp / 1_000_000L
            val seen = if (stamp in 1L..elapsed) wall - (elapsed - stamp) else 0L
            Obs(id.toString(), null, strength.dbm, null, "CELL", false, lastSeen = seen)
        }.distinctBy { it.mac }
        return Radio.DeviceRead(rows, reason.ifBlank { if (rows.isEmpty()) "مفيش أبراج في النتايج" else "" })
    }

    /** The two states that make every read empty, each with its own line. */
    private fun blocked(ctx: Context): String? {
        if (ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return "صلاحية الموقع مرفوضة"
        }
        val on = if (Build.VERSION.SDK_INT >= 28) {
            runCatching {
                (ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager).isLocationEnabled
            }.getOrDefault(true)
        } else true
        if (!on) return "الموقع مقفول — شغّله"
        return null
    }

    /**
     * One read. On Android 10 and up the platform supports asking the modem for a fresh update,
     * and the plain getter can answer with nothing at all until someone has asked: that is the
     * silent zero this screen kept showing.
     */
    @SuppressLint("MissingPermission")
    private fun readOnce(tm: TelephonyManager): Pair<List<CellInfo>, String> {
        if (Build.VERSION.SDK_INT >= 29) {
            val box = AtomicReference<List<CellInfo>>()
            val latch = CountDownLatch(1)
            val asked = runCatching {
                tm.requestCellInfoUpdate(
                    Executor { it.run() },
                    object : TelephonyManager.CellInfoCallback() {
                        override fun onCellInfo(cells: MutableList<CellInfo>) {
                            box.set(cells)
                            latch.countDown()
                        }
                        override fun onError(errorCode: Int, detail: Throwable?) { latch.countDown() }
                    }
                )
            }.isSuccess
            if (asked) latch.await(3, TimeUnit.SECONDS)
            box.get()?.let { return it to "" }
        }
        val cached = runCatching { tm.allCellInfo }.getOrNull()
        return if (!cached.isNullOrEmpty()) cached to "دي آخر نتايج عند أندرويد"
        else emptyList<CellInfo>() to "أندرويد مرجّعش بيانات أبراج"
    }
}
