package com.soultechnologies.soultermx.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The everyday asks, one tap each.
 *
 * These are the phrases the deterministic matcher answers with no model at all, so a chip still
 * works on a phone whose weights are not downloaded yet, and it answers as fast as the tap. Each
 * one goes through Mind.ask, which means the tap gate is untouched: a chip is a shortcut to the
 * request, never a way around his ok.
 *
 * A horizontally scrolling strip and not a grid: six chips do not fit across a Redmi Note 7 in one
 * row, and a wrapped second row would eat the first line of the conversation.
 */
@Composable
internal fun QuickActions(onPick: (String) -> Unit, enabled: Boolean) {
    val chips = listOf("امسح", "اللي شايفه", "الأجهزة", "إيه الجديد", "السجل", "البطارية")
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(top = 6.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        chips.forEach { label ->
            Box(
                Modifier
                    .background(if (enabled) PanelHi else Panel, RoundedCornerShape(50))
                    .clickable(enabled = enabled) { onPick(label) }
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Text(label, color = if (enabled) Mint else Dim, fontSize = 12.sp)
            }
        }
    }
}
