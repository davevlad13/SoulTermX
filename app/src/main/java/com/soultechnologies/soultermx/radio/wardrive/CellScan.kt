package com.soultechnologies.soultermx.radio.wardrive

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Cell towers seen by the phone radio, folded into the same session feed. */
object CellScan {
    var note by mutableStateOf("")
        private set
    var count by mutableIntStateOf(0)
        private set

    private var worker: Thread? = null
    @Volatile private var run = false

    @SuppressLint("MissingPermission")
    fun start(ctx: Context): Boolean {
        if (run) return true
        val tm = runCatching {
            ctx.getSystemService(Context.TELEPHONY_SERVICE) as android.telephony.TelephonyManager
        }.getOrNull()
        if (tm == null) {
            note = "الجهاز مش فيه راديو محمول."
            return false
        }
        run = true
        note = "فحص أبراج المحمول شغال (كل ٢٠ ثانية)."
        worker = Thread {
            while (run) {
                runCatching {
                    for (ci in tm.allCellInfo ?: emptyList<android.telephony.CellInfo>()) {
                        val id = ci.cellIdentity?.toString() ?: continue
                        val dbm = runCatching { ci.cellSignalStrength.dbm }.getOrDefault(-120)
                        val key = "cell:" + Integer.toHexString(id.hashCode()).uppercase(java.util.Locale.US)
                        Wardrive.feedExternal(key, id, dbm, "CELL")
                        count++
                    }
                }.onFailure {
                    // Without the location permission this throws every pass and reads as "no
                    // towers", which is a different thing from a phone that sees none.
                    note = "أندرويد رفض قراءة الأبراج — محتاج صلاحية الموقع."
                }
                runCatching { Thread.sleep(20_000L) }
            }
        }.also { it.start() }
        return true
    }

    fun stop() {
        run = false
        worker = null
        note = "فحص أبراج المحمول وقف."
    }

    fun running(): Boolean = run
}
