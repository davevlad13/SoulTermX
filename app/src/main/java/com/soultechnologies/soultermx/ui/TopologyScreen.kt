package com.soultechnologies.soultermx.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soultechnologies.soultermx.radio.Dev
import com.soultechnologies.soultermx.radio.Obs
import com.soultechnologies.soultermx.radio.Target
import com.soultechnologies.soultermx.radio.wardrive.Channels
import com.soultechnologies.soultermx.tools.Topology
import kotlin.math.hypot

/**
 * Interactive Network Topology Canvas:
 * Renders observed APs and devices from [Target] & [Topology.layout] with pinch-to-zoom, pan,
 * and tap hit-testing to inspect any node and jump straight to terminal/target inspection.
 */
@Composable
fun TopologyScreen(onBack: () -> Unit, onOpenTerminal: () -> Unit = {}) {
    BackHandler { onBack() }
    val measurer: TextMeasurer = rememberTextMeasurer()

    val observations = remember {
        val list = ArrayList<Obs>()
        Target.dev?.let { list.addAll(Target.list(it)) }
        if (list.isEmpty()) {
            list.addAll(Target.list(Dev.Internal))
            list.addAll(Target.list(Dev.Bluetooth))
        }
        list.distinctBy { it.mac }.sortedByDescending { it.rssi }.take(24)
    }

    val labels = remember(observations) {
        listOf("الهاتف (SoulTermX)") + observations.map { o ->
            o.ssid?.takeIf { it.isNotBlank() } ?: o.mac
        }
    }

    var scale by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var canvasSize by remember { mutableStateOf(IntSize(800, 800)) }
    var selectedIdx by remember { mutableStateOf<Int?>(null) }

    val nodes = remember(labels, canvasSize) {
        Topology.layout(labels, canvasSize.width.toFloat().coerceAtLeast(300f), canvasSize.height.toFloat().coerceAtLeast(300f))
    }

    val mintColor = Mint
    val violetColor = Violet
    val amberColor = Amber
    val bodyColor = Body
    val dimColor = Dim

    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack, modifier = Modifier.testTag("topology_back_btn")) {
                Text("← رجوع", color = Mint, fontSize = 13.sp)
            }
            Text("خريطة الشبكة التفاعلية", color = Mint, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
            TextButton(
                onClick = { scale = 1f; pan = Offset.Zero; selectedIdx = null },
                modifier = Modifier.testTag("topology_reset_btn"),
            ) { Text("ضبط الزوم", color = Dim, fontSize = 11.sp) }
        }

        Text(
            Topology.summary(
                gateway = observations.firstOrNull { it.isAp }?.ssid,
                devices = observations.size,
                seenAgoMinutes = 0,
            ),
            color = Dim,
            fontSize = 10.sp,
        )

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Panel, RoundedCornerShape(14.dp))
                .onSizeChanged { canvasSize = it }
                .pointerInput(nodes) {
                    detectTransformGestures { _, panChange, zoom, _ ->
                        scale = (scale * zoom).coerceIn(0.6f, 3.2f)
                        pan += panChange
                    }
                }
                .pointerInput(nodes, scale, pan) {
                    detectTapGestures { tap ->
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val hit = nodes.indexOfFirst { n ->
                            val sx = (n.x - cx) * scale + cx + pan.x
                            val sy = (n.y - cy) * scale + cy + pan.y
                            hypot(tap.x - sx, tap.y - sy) <= 44f
                        }
                        selectedIdx = if (hit >= 0) hit else null
                    }
                }
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                fun screenPos(n: Topology.Node) = Offset(
                    (n.x - cx) * scale + cx + pan.x,
                    (n.y - cy) * scale + cy + pan.y,
                )
                val center = Offset(cx + pan.x, cy + pan.y)

                nodes.forEachIndexed { idx, node ->
                    val pos = screenPos(node)
                    drawLine(
                        color = if (node.self) mintColor.copy(alpha = 0.7f) else violetColor.copy(alpha = 0.45f),
                        start = center,
                        end = pos,
                        strokeWidth = if (selectedIdx == idx) 4f else 2f,
                    )
                }

                // Hub ring
                drawCircle(color = amberColor, radius = 16f * scale.coerceAtMost(1.5f), center = center)
                drawCircle(color = amberColor.copy(alpha = 0.25f), radius = 28f * scale.coerceAtMost(1.5f), center = center, style = Stroke(2f))

                nodes.forEachIndexed { idx, node ->
                    val pos = screenPos(node)
                    val isSel = selectedIdx == idx
                    val col = if (node.self) mintColor else violetColor
                    val r = (if (node.self) 18f else 13f) * scale.coerceIn(0.8f, 1.4f)
                    drawCircle(color = col, radius = r, center = pos)
                    if (isSel) {
                        drawCircle(color = amberColor, radius = r + 7f, center = pos, style = Stroke(3f))
                    }
                    val layout = measurer.measure(
                        text = node.label.take(16),
                        style = TextStyle(color = if (isSel) amberColor else bodyColor, fontSize = 10.sp),
                    )
                    drawText(
                        layout,
                        topLeft = Offset(
                            (pos.x - layout.size.width / 2f).coerceIn(4f, (size.width - layout.size.width - 4f).coerceAtLeast(4f)),
                            (pos.y + r + 4f).coerceIn(4f, (size.height - layout.size.height - 4f).coerceAtLeast(4f)),
                        ),
                    )
                }
            }
        }

        val sel = selectedIdx
        if (sel != null) {
            val obs = if (sel > 0) observations.getOrNull(sel - 1) else null
            Row(
                Modifier.fillMaxWidth().background(PanelHi, RoundedCornerShape(10.dp)).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(labels.getOrElse(sel) { "" }, color = Mint, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    if (obs != null) {
                        val ch = Channels.legal(obs.channel ?: 0)?.let { " · ch $it" } ?: ""
                        Text("${obs.mac} · ${obs.rssi} dBm$ch", color = Body2, fontSize = 10.sp)
                    } else {
                        Text("نقطة الرصد المحلية (أندرويد)", color = Dim, fontSize = 10.sp)
                    }
                }
                if (obs != null) {
                    Spacer(Modifier.padding(horizontal = 4.dp))
                    Button(
                        onClick = {
                            Target.enter(obs)
                            onBack()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Mint),
                    ) { Text("تفاصيل", color = OnAccent, fontSize = 11.sp) }
                    Spacer(Modifier.padding(horizontal = 2.dp))
                    TextButton(onClick = onOpenTerminal) { Text("طرفية", color = Violet, fontSize = 11.sp) }
                }
            }
        }
    }
}
