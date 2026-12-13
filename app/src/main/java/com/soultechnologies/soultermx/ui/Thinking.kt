package com.soultechnologies.soultermx.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Working, and visibly working: three dots that step while the turn is open, next to the line that
 * says what it is doing. A fifteen second tool call with a still screen reads as a frozen app.
 *
 * The step is a coroutine tick and not an animation on purpose: a driven animation keeps the
 * compositor awake for the whole turn, and this is one warm core with 2 GB.
 */
@Composable
internal fun Thinking(status: String) {
    var step by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(420)
            step = (step + 1) % 3
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(status.ifBlank { "شغال" }, color = Mint, fontSize = 12.sp)
        Spacer(Modifier.width(6.dp))
        for (i in 0 until 3) {
            Text(
                "•",
                color = if (i == step) Mint else Dim,
                fontSize = 14.sp,
                modifier = Modifier.padding(horizontal = 1.dp),
            )
        }
    }
}
