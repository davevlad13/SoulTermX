package com.soultechnologies.soultermx.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soultechnologies.soultermx.memory.Card
import com.soultechnologies.soultermx.memory.MindDb
import com.soultechnologies.soultermx.memory.Skill
import com.soultechnologies.soultermx.mind.Arabic
import com.soultechnologies.soultermx.mind.Mind
import com.soultechnologies.soultermx.sleep.Sleep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import org.json.JSONObject

/** What it learned while the phone was charging, and the cards it left. */
@Composable
fun SkillsScreen() {
    val scope = rememberCoroutineScope()
    var skills by remember { mutableStateOf(MindDb.skills()) }
    var cards by remember { mutableStateOf(MindDb.cards(10)) }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    var refreshing by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .padding(12.dp)
            .pullToRefresh(refreshing = refreshing) {
                refreshing = true
                skills = MindDb.skills()
                cards = MindDb.cards(10)
                refreshing = false
            }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("المهارات", color = Mint, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Spacer(Modifier.width(10.dp))
            Text("${skills.size} مهارة", color = Dim, fontSize = 11.sp)
            Spacer(Modifier.weight(1f))
            Button(
                onClick = {
                    if (busy) return@Button
                    busy = true
                    scope.launch {
                        // A night pass that throws used to leave the button saying "بيشتغل…" for
                        // ever, with nothing on screen to say why. It says why now.
                        val res = runCatching {
                            kotlinx.coroutines.withContext(Dispatchers.IO) { Sleep.consolidate() }
                        }
                        busy = false
                        res.onSuccess { out ->
                            skills = MindDb.skills()
                            cards = MindDb.cards(10)
                            msg = "خلص: اتعلمت ${out.learned} · حسّنت ${out.improved} · شلت ${out.dropped}"
                        }.onFailure { t ->
                            msg = ""
                            Toasts.error("التلخيص وقع: " + (t.message ?: t.javaClass.simpleName))
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = PanelHi)
            ) { Text(if (busy) "بيشتغل…" else "شغّل التلخيص دلوقتي", fontSize = 12.sp) }
        }
        if (msg.isNotBlank()) Text(msg, color = Mint, fontSize = 11.sp)

        Spacer(Modifier.height(8.dp))
        if (skills.isEmpty()) {
            EmptyState(
                title = "لسه مفيش مهارات",
                body = "المهارة بتتكتب لوحدها لما يتكرر نفس الشغل مرتين، أو لما تطلب مني أحفظها " +
                    "بأداة skill_save. كل مهارة بتظهر هنا بزرار ينفذها تاني.",
            )
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(skills) { s: Skill ->
                Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(10.dp)) {
                    Text(s.name, color = Color(0xFFE8EDF9), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text(
                        "${s.tool} ${s.args.take(60)} · نجحت ${s.ok} · فشلت ${s.fail} · ${Arabic.ago(s.lastUsed)}",
                        color = Dim, fontSize = 10.sp
                    )
                    SkillChip(s)
                }
            }
            item {
                Spacer(Modifier.height(10.dp))
                Text("كروت الصبح", color = Violet, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            items(cards) { c: Card ->
                Column(Modifier.fillMaxWidth().background(PanelHi, RoundedCornerShape(12.dp)).padding(10.dp)) {
                    Text(c.date, color = Amber, fontSize = 10.sp)
                    Text(c.text, color = Color(0xFFE8EDF9), fontSize = 12.sp, lineHeight = 19.sp)
                }
            }
        }
    }
}

/**
 * The one tap that runs a learned skill again.
 *
 * It asks first, exactly like the command library: his rule is that everything runs after his ok,
 * so a chip is a shortcut to the request and never a way around the gate. The result stays under
 * the skill instead of going to a snackbar, because a tool's output is longer than a snackbar is
 * on screen.
 */
@Composable
private fun SkillChip(s: Skill) {
    val scope = rememberCoroutineScope()
    var ask by remember(s.id) { mutableStateOf(false) }
    var running by remember(s.id) { mutableStateOf(false) }
    var result by remember(s.id) { mutableStateOf("") }

    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .background(if (running) Panel else PanelHi, RoundedCornerShape(50))
                .clickable(enabled = !running) { ask = true }
                .padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Text(if (running) "بيشتغل…" else "نفّذ", color = if (running) Dim else Mint, fontSize = 11.sp)
        }
        if (result.isNotBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(
                result.take(180),
                color = if (result.startsWith("فشل")) Danger else Dim,
                fontSize = 10.sp, lineHeight = 14.sp,
                modifier = Modifier.weight(1f),
            )
        }
    }

    if (ask) {
        AlertDialog(
            onDismissRequest = { ask = false },
            title = { Text("ننفّذ المهارة دي؟", color = Mint, fontSize = 14.sp) },
            text = {
                Column {
                    Text(s.name, color = Dim, fontSize = 12.sp)
                    Text(
                        "${s.tool} ${s.args}",
                        color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
                        fontSize = 10.sp, lineHeight = 14.sp,
                    )
                    Text("نجحت ${s.ok} · فشلت ${s.fail}", color = Dim, fontSize = 10.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    ask = false
                    running = true
                    result = ""
                    scope.launch {
                        val out = kotlinx.coroutines.withContext(Dispatchers.IO) {
                            runCatching { Mind.runDirect(s.tool, JSONObject(s.args)) }
                                .map { if (it.ok) it.ar else "فشل: " + it.ar }
                                .getOrElse { "فشل: " + (it.message ?: it.javaClass.simpleName) }
                        }
                        result = out
                        running = false
                    }
                }) { Text("نفّذ", color = Mint) }
            },
            dismissButton = {
                TextButton(onClick = { ask = false }) { Text("إلغاء", color = Dim) }
            },
        )
    }
}
