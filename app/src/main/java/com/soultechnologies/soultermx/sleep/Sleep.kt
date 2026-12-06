package com.soultechnologies.soultermx.sleep

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.soultechnologies.soultermx.Diag
import com.soultechnologies.soultermx.memory.Act
import com.soultechnologies.soultermx.memory.Card
import com.soultechnologies.soultermx.memory.MindDb
import com.soultechnologies.soultermx.mind.Arabic
import com.soultechnologies.soultermx.mind.Engine
import com.soultechnologies.soultermx.tools.Tools
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * It sleeps.
 *
 * While the phone charges overnight, this replays the day: it finds the calls that
 * worked and repeated, writes them down as small reusable skills (with when they worked
 * and when they failed), drops the duplicates, and leaves one short card in Arabic
 * saying what it learned. The next morning the skills are already there, so a repeated
 * job takes fewer steps.
 *
 * The pass is deterministic on purpose: it uses no model, so it always finishes, even
 * on a phone that has been awake for two days.
 */
object Sleep {

    var lastRun by mutableStateOf(0L)
        private set
    var running by mutableStateOf(false)
        private set
    var lastSummary by mutableStateOf("")
        private set

    private const val JOB_ID = 7711
    private val dayFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    fun install(ctx: Context) {
        val js = ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
        val comp = ComponentName(ctx, SleepJob::class.java)
        if (!com.soultechnologies.soultermx.control.Control.active.sleepEnabled) {
            runCatching { js.cancel(JOB_ID) }
            return
        }
        val info = JobInfo.Builder(JOB_ID, comp)
            .setRequiresCharging(true)
            .setPeriodic(6 * 60 * 60 * 1000L, 60 * 60 * 1000L)
            .setPersisted(true)
            .build()
        runCatching { js.schedule(info) }
            .onFailure { Diag.error("Sleep", "جدولة تلخيص الليل فشلت", it) }
    }

    data class Outcome(val learned: Int, val improved: Int, val dropped: Int, val topSkill: String?, val actions: Int, val card: String)

    /** One consolidation pass over the last day of work. */
    fun consolidate(now: Long = System.currentTimeMillis()): Outcome {
        running = true
        val from = now - 24 * 60 * 60 * 1000L
        MindDb.pruneActions(com.soultechnologies.soultermx.control.Control.active.logRetentionDays)
        val actions: List<Act> = MindDb.actionsBetween(from, now)
        val groups = actions.filter { it.ok }.groupBy { it.tool to it.args }
        var learned = 0
        var improved = 0
        val newNames = ArrayList<String>()
        for ((key, list) in groups) {
            if (list.size < 2) continue
            val (tool, args) = key
            val spec = Tools.spec(tool) ?: continue
            val name = skillName(spec.titleAr, args)
            val existed = MindDb.skillExists(tool, args)
            if (!existed) {
                MindDb.learn(name, tool, args, "night")
                learned++
                newNames.add(name)
            } else {
                improved++
            }
        }
        val before = MindDb.skills().size
        MindDb.pruneSkills(60)
        val after = MindDb.skills().size
        val dropped = (before - after).coerceAtLeast(0)

        val top = newNames.firstOrNull() ?: MindDb.skills().firstOrNull()?.name
        val card = Arabic.morningCard(learned, improved, dropped, top, actions.size)
        MindDb.addCard(dayFmt.format(Date(now)), card)
        lastRun = now
        lastSummary = "اتعلمت $learned · حسّنت $improved · شلت $dropped · أوامر ${actions.size}"
        running = false
        Diag.log("Sleep", lastSummary)
        return Outcome(learned, improved, dropped, top, actions.size, card)
    }

    private fun skillName(titleAr: String, args: String): String {
        val short = args
            .replace(Regex("[{}\"]"), "")
            .replace(":", " ")
            .trim()
            .take(40)
        return if (short.isBlank() || short == "{}") titleAr else "$titleAr · $short"
    }

    fun lastCard(): Card? = MindDb.latestCard()

    fun shouldRunNow(now: Long = System.currentTimeMillis()): Boolean {
        val card = MindDb.latestCard() ?: return true
        return now - card.ts > 8 * 60 * 60 * 1000L
    }
}

class SleepJob : JobService() {
    override fun onStartJob(params: JobParameters?): Boolean {
        Thread {
            runCatching { Sleep.consolidate() }
            runCatching { jobFinished(params, false) }
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean = false
}
