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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soultechnologies.soultermx.mind.Mind
import com.soultechnologies.soultermx.tools.CommandDef
import com.soultechnologies.soultermx.tools.CommandManifest
import com.soultechnologies.soultermx.tools.Safety
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * The command library: every command worth running on this phone, written once in CommandManifest,
 * searchable, grouped by tool or by task. A read-only command runs from the tap; anything that
 * changes something or sends traffic asks first, and nothing fires without that confirm.
 */
@Composable
fun CommandsScreen() {
    var query by remember { mutableStateOf("") }
    var byTask by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf<CommandDef?>(null) }
    var result by remember { mutableStateOf("") }

    val groups = remember(query, byTask) {
        if (byTask) CommandManifest.groupedByTask(query) else CommandManifest.groupedByTool(query)
    }
    val shown = groups.sumOf { it.second.size }

    fun run(c: CommandDef) {
        scope.launch {
            result = "بنفذ ${c.nameAr}…"
            val out = withContext(Dispatchers.IO) {
                runCatching { Mind.runDirect(c.tool, JSONObject(c.argsJson)) }
                    .map { if (it.ok) it.ar else "فشل: " + it.ar }
                    .getOrElse { "فشل: " + (it.message ?: it.javaClass.simpleName) }
            }
            result = out
        }
    }

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Text(
            "${CommandManifest.all.size} أمر · ${CommandManifest.all.count { it.safety == Safety.READ_ONLY }} قراءة بس",
            color = Mint, fontSize = 12.sp, fontWeight = FontWeight.Bold
        )
        Text("مكتبة الأوامر · ${CommandManifest.all.size} أمر", color = Dim, fontSize = 10.sp)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TextButton(onClick = { byTask = false }) {
                Text("بالأداة", color = if (!byTask) Mint else Dim, fontSize = 11.sp)
            }
            TextButton(onClick = { byTask = true }) {
                Text("بالمهمة", color = if (byTask) Mint else Dim, fontSize = 11.sp)
            }
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("دوّر على أمر أو أداة أو مهمة…", color = Dim, fontSize = 12.sp) },
            singleLine = true
        )
        if (result.isNotBlank()) {
            Text(result, color = Amber, fontSize = 10.sp, lineHeight = 14.sp, modifier = Modifier.padding(vertical = 4.dp))
        }
        Spacer(Modifier.height(6.dp))
        if (shown == 0) {
            EmptyState(
                title = "مفيش أمر بالاسم ده",
                body = "مفيش أمر ولا أداة ولا مهمة فيها «$query». جرّب كلمة أقصر، أو ارجع لـ" +
                    "${CommandManifest.all.size} أمر.",
                action = "امسح البحث",
                onAction = { query = "" },
            )
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            groups.forEach { (group, rows) ->
                item(key = "h-$group") {
                    Text(
                        "$group · ${rows.size}",
                        color = Violet, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                    )
                }
                items(rows, key = { it.id }) { c ->
                    CommandCard(
                        c = c,
                        onCopy = { clipboard.setText(AnnotatedString(c.argsJson)) },
                        onRun = { if (c.safety == Safety.READ_ONLY) run(c) else confirm = c }
                    )
                }
            }
        }
    }

    confirm?.let { c ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("أنفّذ الأمر ده؟", color = Mint, fontSize = 14.sp) },
            text = {
                Column {
                    Text("${c.nameAr} · ${c.safety.ar}", color = Amber, fontSize = 11.sp)
                    Text(c.argsJson, color = Color(0xFFDCE4F7), fontSize = 10.sp)
                    if (c.caveat.isNotBlank()) {
                        Text(c.caveat, color = Dim, fontSize = 10.sp, lineHeight = 14.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { confirm = null; run(c) }) { Text("نفّذ", color = Mint) }
            },
            dismissButton = {
                TextButton(onClick = { confirm = null }) { Text("إلغاء", color = Dim) }
            }
        )
    }
}

@Composable
private fun CommandCard(c: CommandDef, onCopy: () -> Unit, onRun: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val chip = when (c.safety) {
        Safety.READ_ONLY -> Color(0xFF7ED3A0)
        Safety.CHANGES -> Amber
        Safety.SENDS -> Color(0xFFE38B8B)
    }
    Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(10.dp)).padding(10.dp)) {
        Row {
            Text(c.nameEn, color = Mint, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.weight(1f))
            Text(c.safety.en, color = chip, fontSize = 9.sp)
        }
        Text(c.nameAr, color = Dim, fontSize = 10.sp)
        Text(c.whatEn, color = Color(0xFFDCE4F7), fontSize = 11.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 2.dp))
        Text("«${c.trigger}»", color = Amber, fontSize = 10.sp, modifier = Modifier.padding(top = 2.dp))
        Text("${c.tool} · ${c.task}", color = Dim, fontSize = 9.sp)
        if (open) {
            Text(c.argsJson, color = Color(0xFFC7D0E6), fontSize = 9.sp, lineHeight = 13.sp, modifier = Modifier.padding(top = 4.dp))
            if (c.caveat.isNotBlank()) {
                Text(c.caveat, color = Violet, fontSize = 9.sp, lineHeight = 13.sp, modifier = Modifier.padding(top = 3.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onCopy) { Text("انسخ", color = Mint, fontSize = 11.sp) }
                TextButton(onClick = onRun) { Text("نفّذ", color = Mint, fontSize = 11.sp) }
            }
        } else {
            TextButton(onClick = { open = true }) { Text("افتح", color = Dim, fontSize = 11.sp) }
        }
    }
}
