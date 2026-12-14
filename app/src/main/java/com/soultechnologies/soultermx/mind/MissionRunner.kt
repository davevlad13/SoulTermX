package com.soultechnologies.soultermx.mind

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Live Mission Planner HUD:
 * Turns a multi-step Arabic or English goal into visible steps using [Planner], lets the user
 * watch progress live (✓ / ⏳ / ○), pause, edit, skip a step, or stop the mission at any time.
 * Each step still runs through [Mind.runSingleStep] so the TapGate and safety rules stay intact.
 */
object MissionRunner {

    enum class StepState { PENDING, RUNNING, DONE, SKIPPED, FAILED }

    data class MissionStep(
        val index: Int,
        val text: String,
        val state: StepState = StepState.PENDING,
        val summary: String = "",
    )

    var active by mutableStateOf(false)
        private set
    var paused by mutableStateOf(false)
        private set
    var goalTitle by mutableStateOf("")
        private set
    val steps = mutableStateListOf<MissionStep>()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var resumeGate: CompletableDeferred<Unit>? = null

    fun start(goal: String) {
        val clean = goal.trim().removePrefix("/plan").trim()
        if (clean.isEmpty() || active) return
        val planned = Planner.plan(clean)
        if (planned.isEmpty()) return

        goalTitle = clean
        steps.clear()
        planned.forEach { steps.add(MissionStep(it.index, it.text)) }
        active = true
        paused = false

        job = scope.launch {
            try {
                for (i in 0 until steps.size) {
                    if (!active) break
                    if (paused) {
                        val gate = CompletableDeferred<Unit>()
                        resumeGate = gate
                        gate.await()
                    }
                    if (!active) break
                    val current = steps[i]
                    if (current.state == StepState.SKIPPED) continue

                    steps[i] = current.copy(state = StepState.RUNNING)
                    val out = runCatching { Mind.executeMissionStep(steps[i].text) }
                    if (!active) break
                    val text = out.getOrElse { "فشل: ${it.message ?: it.javaClass.simpleName}" }
                    val ok = out.isSuccess && !text.startsWith("فشل:") && !text.startsWith("لغيت")
                    steps[i] = steps[i].copy(
                        state = if (ok) StepState.DONE else StepState.FAILED,
                        summary = text.lines().firstOrNull()?.take(90) ?: "",
                    )
                }
            } finally {
                active = false
                paused = false
                resumeGate = null
            }
        }
    }

    fun togglePause() {
        if (!active) return
        paused = !paused
        if (!paused) {
            resumeGate?.complete(Unit)
            resumeGate = null
        }
    }

    fun skipStep(index: Int) {
        if (index in steps.indices && steps[index].state == StepState.PENDING) {
            steps[index] = steps[index].copy(state = StepState.SKIPPED)
        }
    }

    fun editStep(index: Int, newText: String) {
        val clean = newText.trim()
        if (index in steps.indices && clean.isNotEmpty() && steps[index].state == StepState.PENDING) {
            steps[index] = steps[index].copy(text = clean)
        }
    }

    fun stop() {
        active = false
        paused = false
        resumeGate?.complete(Unit)
        resumeGate = null
        job?.cancel()
        job = null
    }

    fun dismiss() {
        if (active) stop()
        steps.clear()
        goalTitle = ""
    }
}
