package com.soultechnologies.soultermx.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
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
import com.soultechnologies.soultermx.Diag
import com.soultechnologies.soultermx.memory.MindDb
import com.soultechnologies.soultermx.mind.Arabic

/**
 * Every tool the mind called, with the arguments, the result and the time.
 * This is the page that lets him decide what limits a shipped build should have,
 * from facts rather than from guesses.
 */
@Composable
fun LogScreen() {
    var rows by remember { mutableStateOf(MindDb.actions(150)) }
    var showDiag by remember { mutableStateOf(false) }
    var diag by remember { mutableStateOf("") }
    var refreshing by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .padding(12.dp)
            .pullToRefresh(refreshing = refreshing) {
                refreshing = true
                rows = MindDb.actions(150)
                refreshing = false
            }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("سجل الأفعال", color = Mint, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Spacer(Modifier.weight(1f))
            Button(
                onClick = { rows = MindDb.actions(150) },
                colors = ButtonDefaults.buttonColors(containerColor = PanelHi)
            ) { Text("حدّث", fontSize = 12.sp) }
            Spacer(Modifier.width(6.dp))
            Button(
                onClick = { diag = Diag.read(120); showDiag = !showDiag },
                colors = ButtonDefaults.buttonColors(containerColor = PanelHi)
            ) { Text(if (showDiag) "اقفل التشخيص" else "تشخيص", fontSize = 12.sp) }
        }
        if (showDiag) {
            Text(diag.takeLast(4000), color = Dim, fontSize = 9.sp, lineHeight = 13.sp, modifier = Modifier.padding(vertical = 6.dp))
        }
        Spacer(Modifier.height(6.dp))
        if (rows.isEmpty()) {
            EmptyState(
                title = "السجل فاضي",
                body = "أي أداة هتتنفذ هتتسجل هنا بالوقت والنتيجة. اسألني «امسح» أو «الأجهزة» من " +
                    "المحادثة، وارجع للصفحة دي تشوف اللي حصل.",
            )
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            items(rows) { a ->
                Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(10.dp)).padding(9.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(Arabic.clock(a.ts), color = Dim, fontSize = 10.sp)
                        Spacer(Modifier.weight(1f))
                        Text(a.tool, color = if (a.ok) Mint else Danger, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    }
                    Text(a.args.take(160), color = Color(0xFFDCE4F7), fontSize = 11.sp)
                    if (a.result.isNotBlank()) Text(a.result.take(220), color = Dim, fontSize = 10.sp)
                }
            }
        }
    }
}
