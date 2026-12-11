package com.soultechnologies.soultermx.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp

/**
 * Pull down at the top of a list to ask it again.
 *
 * Material3 1.2, which is what this build has, ships no pull-to-refresh box, and adding a newer
 * one would mean touching the build file. This is the same gesture built from the nested-scroll
 * contract that is already in foundation: the list keeps its own fling, and the drag that is left
 * over when it is already at the top is the pull.
 *
 * The drag is drawn, not composed: the circle is painted in the draw phase from a state the
 * gesture writes, so a drag does not recompose the page under his finger.
 */
fun Modifier.pullToRefresh(refreshing: Boolean, onRefresh: () -> Unit): Modifier = composed {
    var pull by remember { mutableStateOf(0f) }
    val threshold = with(LocalDensity.current) { 84.dp.toPx() }
    val connection = remember(refreshing, threshold) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // He is dragging back up while the pull is still showing: take it off the pull
                // first, so the list does not scroll while the finger is undoing the gesture.
                if (available.y < 0f && pull > 0f) {
                    val used = pull.coerceAtLeast(available.y)
                    pull = (pull + used).coerceAtLeast(0f)
                    return Offset(0f, used)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y > 0f && !refreshing) {
                    // Half weight: the pull should feel heavy, not track the finger exactly.
                    pull = (pull + available.y * 0.5f).coerceAtMost(threshold * 1.5f)
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                val fire = pull >= threshold && !refreshing
                pull = 0f
                if (fire) onRefresh()
                return Velocity.Zero
            }
        }
    }
    this
        .nestedScroll(connection)
        .drawBehind {
            if (refreshing || pull > 0f) {
                val cap = 6.dp.toPx()
                val r = if (refreshing) cap else (pull / threshold * cap).coerceIn(0f, cap)
                if (r > 0.5f) {
                    drawCircle(color = Mint, radius = r, center = Offset(size.width / 2f, 6.dp.toPx() + r))
                }
            }
        }
}
