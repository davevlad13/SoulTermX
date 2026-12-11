package com.soultechnologies.soultermx.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * One line of feedback, for anything that did not happen the way he expected.
 *
 * It is a single slot rather than a queue on purpose: on a 2 GB phone the last thing that went
 * wrong is the one worth reading, and a queue of them stacks up behind a snackbar he has already
 * stopped looking at. The snackbar at the root of the app shows whatever is in the slot.
 */
object Toasts {

    data class Note(val id: Long, val text: String, val bad: Boolean)

    var current by mutableStateOf<Note?>(null)
        private set

    private var next = 1L

    fun say(text: String) {
        if (text.isBlank()) return
        current = Note(next++, text, false)
    }

    fun error(text: String) {
        if (text.isBlank()) return
        current = Note(next++, text, true)
    }

    fun clear(id: Long) {
        if (current?.id == id) current = null
    }
}
