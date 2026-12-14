package com.soultechnologies.soultermx.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soultechnologies.soultermx.mind.MissionRunner
import com.soultechnologies.soultermx.mind.MissionRunner.StepState

@Composable
internal fun MissionHud() {
    if (MissionRunner.steps.isEmpty()) return
    var editingIndex by remember { mutableStateOf<Int?>(null) }
    var editDraft by remember { mutableStateOf("") }

    Card(
        colors = CardDefaults.cardColors(containerColor = PanelHi),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .testTag("mission_hud_card"),
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (MissionRunner.active) "🗺 مخطط المهمة شغال" else "🗺 ملخص المهمة",
                    color = Mint,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.weight(1f))
                if (MissionRunner.active) {
                    TextButton(
                        onClick = { MissionRunner.togglePause() },
                        modifier = Modifier.testTag("mission_pause_btn"),
                    ) {
                        Text(if (MissionRunner.paused) "استأنف" else "وقّف مؤقت", color = Amber, fontSize = 11.sp)
                    }
                    TextButton(
                        onClick = { MissionRunner.stop() },
                        modifier = Modifier.testTag("mission_stop_btn"),
                    ) { Text("إيقاف", color = Danger, fontSize = 11.sp) }
                } else {
                    TextButton(
                        onClick = { MissionRunner.dismiss() },
                        modifier = Modifier.testTag("mission_dismiss_btn"),
                    ) { Text("إغلاق", color = Dim, fontSize = 11.sp) }
                }
            }
            if (MissionRunner.goalTitle.isNotBlank()) {
                Text(MissionRunner.goalTitle, color = Body2, fontSize = 11.sp, maxLines = 2)
            }

            MissionRunner.steps.forEachIndexed { idx, step ->
                val (glyph, col) = when (step.state) {
                    StepState.DONE -> "✓" to Mint
                    StepState.RUNNING -> "⏳" to Amber
                    StepState.SKIPPED -> "⊘" to Dim
                    StepState.FAILED -> "✖" to Danger
                    StepState.PENDING -> "○" to Body3
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(Panel, RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("$glyph ${step.index}.", color = col, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                        Text(step.text, color = Body, fontSize = 11.sp)
                        if (step.summary.isNotBlank()) {
                            Text(step.summary, color = Dim, fontSize = 10.sp, maxLines = 1)
                        }
                    }
                    if (step.state == StepState.PENDING) {
                        TextButton(onClick = {
                            editingIndex = idx
                            editDraft = step.text
                        }) { Text("عدّل", color = Violet, fontSize = 10.sp) }
                        TextButton(onClick = { MissionRunner.skipStep(idx) }) {
                            Text("تخطي", color = Dim, fontSize = 10.sp)
                        }
                    }
                }
            }
        }
    }

    val idx = editingIndex
    if (idx != null) {
        AlertDialog(
            onDismissRequest = { editingIndex = null },
            containerColor = Panel,
            title = { Text("تعديل الخطوة ${idx + 1}", color = Mint, fontSize = 14.sp, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = editDraft,
                    onValueChange = { editDraft = it },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 3,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        MissionRunner.editStep(idx, editDraft)
                        editingIndex = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Mint),
                ) { Text("حفظ", color = Ink, fontSize = 12.sp) }
            },
            dismissButton = {
                TextButton(onClick = { editingIndex = null }) { Text("إلغاء", color = Dim, fontSize = 12.sp) }
            },
        )
    }
}
