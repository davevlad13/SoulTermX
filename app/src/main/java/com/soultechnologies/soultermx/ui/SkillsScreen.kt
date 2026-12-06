package com.soultechnologies.soultermx.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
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
import com.soultechnologies.soultermx.sleep.Sleep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope

/** What it learned while the phone was charging, and the cards it left. */
@Composable
fun SkillsScreen() {
    val scope = rememberCoroutineScope()
    var skills by remember { mutableStateOf(MindDb.skills()) }
    var cards by remember { mutableStateOf(MindDb.cards(10)) }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize().padding(12.dp)) {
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
                        val out = kotlinx.coroutines.withContext(Dispatchers.IO) { Sleep.consolidate() }
                        skills = MindDb.skills()
                        cards = MindDb.cards(10)
                        msg = "خلص: اتعلمت ${out.learned} · حسّنت ${out.improved} · شلت ${out.dropped}"
                        busy = false
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = PanelHi)
            ) { Text(if (busy) "بيشتغل…" else "شغّل التلخيص دلوقتي", fontSize = 12.sp) }
        }
        if (msg.isNotBlank()) Text(msg, color = Mint, fontSize = 11.sp)

        Spacer(Modifier.height(8.dp))
        if (skills.isEmpty()) {
            Text(
                "لسه مفيش مهارات. المهارة بتتكتب لوحدها لما يتكرر نفس الشغل مرتين، " +
                    "أو لما تطلب مني أحفظها بأداة skill_save.",
                color = Dim, fontSize = 12.sp, lineHeight = 19.sp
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
