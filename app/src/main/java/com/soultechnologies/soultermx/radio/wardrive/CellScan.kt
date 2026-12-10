package com.soultechnologies.soultermx.radio.wardrive

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.telephony.CellInfo
import android.telephony.TelephonyManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Cell towers seen by the phone radio, folded into the same session feed.
 *
 * Android hands cell info only to an app holding the fine location permission, and only while
 * location is switched on. Both are states he can be in without knowing it, and before this they
 * both read as the same "0 towers". Each one gets its own sentence now, and the read asks the modem
 * for a fresh update instead of reading whatever the platform last cached.
 */
object CellScan {
    var note by mutableStateOf("")
        private set
    var count by mutableIntStateOf(0)
        private set

    private var worker: Thread? = null
    @Volatile private var run = false

    /** Why the last read came back empty, when it was not simply that there are no towers. */
    @Volatile private var why = ""

    /** Empty when the last read was not refused; otherwise the one-line reason. */
    fun reason(): String = why

    @SuppressLint("MissingPermission")
    fun start(ctx: Context): Boolean {
        if (run) return true
        val blocked = blocked(ctx)
        if (blocked != null) {
            why = blocked
            note = blocked
            return false
        }
        val tm = runCatching {
            ctx.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        }.getOrNull()
        if (tm == null) {
            why = "مفيش راديو محمول"
            note = why
            return false
        }
        run = true
        why = ""
        note = "بقرا الأبراج…"
        worker = Thread {
            while (run) {
                for (ci in readOnce(tm)) {
                    val id = ci.cellIdentity?.toString() ?: continue
                    val dbm = runCatching { ci.cellSignalStrength.dbm }.getOrDefault(-120)
                    val key = "cell:" + Integer.toHexString(id.hashCode()).uppercase(java.util.Locale.US)
                    Wardrive.feedExternal(key, id, dbm, "CELL")
                    count++
                }
                runCatching { Thread.sleep(6_000L) }
            }
        }.also { it.start() }
        return true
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
    private fun readOnce(tm: TelephonyManager): List<CellInfo> {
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

                        override fun onError(errorCode: Int, detail: Throwable?) {
                            why = "أندرويد رفض قراءة الأبراج"
                            latch.countDown()
                        }
                    }
                )
                true
            }.getOrDefault(false)
            if (asked) runCatching { latch.await(3, TimeUnit.SECONDS) }
            box.get()?.let { return it }
        }
        return runCatching {
            tm.allCellInfo ?: emptyList()
        }.onFailure {
            why = "أندرويد رفض قراءة الأبراج"
        }.getOrDefault(emptyList())
    }

    fun stop() {
        run = false
        worker = null
        if (why.isBlank()) note = "فحص أبراج المحمول وقف."
    }

    fun running(): Boolean = run
}
