package com.soultechnologies.soultermx.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soultechnologies.soultermx.Env
import com.soultechnologies.soultermx.control.Control
import com.soultechnologies.soultermx.memory.MindDb
import com.soultechnologies.soultermx.mind.Engine
import com.soultechnologies.soultermx.mind.Mind
import com.soultechnologies.soultermx.mind.Models
import com.soultechnologies.soultermx.sleep.Sleep
import com.soultechnologies.soultermx.voice.Voice
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatScreen(onOpenTerminal: () -> Unit = {}) {
    val ctx = LocalContext.current
    var input by remember { mutableStateOf("") }
    var speakReplies by remember { mutableStateOf(false) }
    var notesOpen by remember { mutableStateOf(false) }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val listState = rememberLazyListState()
    val card = remember { MindDb.latestCard() }
    var cardHidden by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == android.app.Activity.RESULT_OK) {
            val said = res.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!said.isNullOrBlank()) {
                input = said
                Mind.ask(said, speak = speakReplies)
                input = ""
            }
        }
    }

    LaunchedEffect(Mind.lines.size, Mind.busy, Mind.streamingText.length) {
        if (Mind.lines.isNotEmpty()) listState.animateScrollToItem(Mind.lines.size - 1)
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp).imePadding()) {
        StatusChip()

        QuickActions(
            onPick = { phrase -> if (!Mind.busy) Mind.ask(phrase) },
            enabled = !Mind.busy,
        )

        PersonaAndNotesStrip(onOpenNotes = { notesOpen = true })

        MissionHud()

        if (card != null && !cardHidden && card.date == java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())) {
            Card(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                colors = CardDefaults.cardColors(containerColor = PanelHi),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("☀ كارت الصبح", color = Amber, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Spacer(Modifier.width(8.dp))
                        Text(card.date, color = Dim, fontSize = 11.sp)
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { cardHidden = true }) { Text("تمام", color = Dim, fontSize = 12.sp) }
                    }
                    Text(card.text, color = Body, fontSize = 14.sp, lineHeight = 21.sp)
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 10.dp)
        ) {
            if (Mind.lines.isEmpty()) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp)) {
                        Column(Modifier.padding(14.dp)) {
                            Text("أنا عقل SoulTerm X", color = Mint, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "بشتغل جوه التليفون من غير نت. اكتب أو اتكلم: «امسح» أشوف الواي فاي حواليك، " +
                                    "«الأجهزة» أعدّ الموبايلات اللي حواليها، «نفذ ls» أشغّل شل أندرويد، " +
                                    "أو اكتب `/plan <هدف>` لخطة خطوة بخطوة، وقولي «مساعدة» أشوف كل اللي بعرفه.",
                                color = Dim, fontSize = 13.sp, lineHeight = 20.sp
                            )
                        }
                    }
                }
            }
            items(Mind.lines) { line ->
                val mine = line.role == "user"
                var actionsOpen by remember(line.ts, line.text) { mutableStateOf(false) }
                var flash by remember(line.ts, line.text) { mutableStateOf("") }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.Start else Arrangement.End) {
                    Box(
                        Modifier
                            .fillMaxWidth(0.92f)
                            .background(if (mine) PanelHi else Panel, RoundedCornerShape(14.dp))
                            .combinedClickable(
                                onClick = { actionsOpen = !actionsOpen },
                                onLongClick = { actionsOpen = true },
                            )
                            .padding(11.dp)
                    ) {
                        Column {
                            if (line.via.isNotBlank()) {
                                Text(
                                    line.via,
                                    color = Amber, fontSize = 9.sp, lineHeight = 13.sp,
                                    modifier = Modifier.padding(bottom = 3.dp)
                                )
                            }
                            if (mine) {
                                Text(Bidi.isolate(line.text), color = Body2, fontSize = 14.sp, lineHeight = 21.sp)
                            } else {
                                MarkdownText(
                                    raw = line.text,
                                    textColor = Body,
                                    onOpenTerminal = onOpenTerminal,
                                )
                            }
                            if (line.stats.isNotBlank()) {
                                Text(
                                    line.stats,
                                    color = Dim, fontSize = 9.sp, lineHeight = 13.sp,
                                    modifier = Modifier.padding(top = 3.dp)
                                )
                            }
                            if (actionsOpen) {
                                Row(
                                    Modifier.padding(top = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TextButton(onClick = {
                                        clipboard.setText(androidx.compose.ui.text.AnnotatedString(line.text))
                                        flash = "اتنسخ ✓"
                                    }) { Text("انسخ", color = Mint, fontSize = 11.sp) }
                                    TextButton(onClick = { shareText(ctx, line.text) }) {
                                        Text("شارك", color = Mint, fontSize = 11.sp)
                                    }
                                    if (!mine) {
                                        TextButton(onClick = {
                                            val q = promptBefore(line)
                                            when {
                                                q == null -> flash = "مفيش سؤال أعيده"
                                                Mind.busy -> flash = "استنى لما يخلص"
                                                else -> { flash = ""; Mind.ask(q) }
                                            }
                                        }) { Text("جرب تاني", color = Amber, fontSize = 11.sp) }
                                    }
                                    if (flash.isNotBlank()) {
                                        Text(flash, color = Mint, fontSize = 10.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (Mind.streamingText.isNotBlank()) {
                item(key = "streaming") {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Box(
                            Modifier
                                .fillMaxWidth(0.92f)
                                .background(Panel, RoundedCornerShape(14.dp))
                                .padding(11.dp)
                        ) {
                            Text(Bidi.isolate(Mind.streamingText + " ▌"), color = Body, fontSize = 14.sp, lineHeight = 21.sp)
                        }
                    }
                }
            }
        }

        Mind.pending?.let { p ->
            val (ar, _) = com.soultechnologies.soultermx.tools.CommandSafety.label(p.verdict)
            var explainOpen by remember(p.command, p.tool) { mutableStateOf(false) }
            val exp = remember(p.command) {
                if (p.command.isNotBlank()) com.soultechnologies.soultermx.mind.ShellExplainer.explain(p.command) else null
            }
            Card(
                colors = CardDefaults.cardColors(containerColor = PanelHi),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            ) {
                Column(Modifier.padding(11.dp)) {
                    Text("هينفّذ أمر · " + ar, color = Mint, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        p.command.ifBlank { p.tool },
                        color = Body2, fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace, lineHeight = 17.sp,
                    )
                    if (p.impact.isNotBlank()) {
                        Text(p.impact, color = Dim, fontSize = 10.sp, lineHeight = 14.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                    if (explainOpen && exp != null) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                                .background(Panel, RoundedCornerShape(8.dp))
                                .padding(8.dp)
                        ) {
                            Text(exp.riskLabel, color = if (exp.riskLevel >= 2) Danger else if (exp.riskLevel == 1) Amber else Mint, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Text(exp.summary, color = Body, fontSize = 10.sp)
                            exp.flags.forEach { (f, desc) ->
                                Text("• $f: $desc", color = Dim, fontSize = 10.sp, lineHeight = 14.sp)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(
                            onClick = { Mind.approve(true) },
                            modifier = Modifier.testTag("pending_approve_btn"),
                            colors = ButtonDefaults.buttonColors(containerColor = Mint),
                        ) { Text("نفّذ", color = OnAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                        if (exp != null) {
                            TextButton(
                                onClick = { explainOpen = !explainOpen },
                                modifier = Modifier.testTag("pending_explain_btn"),
                            ) { Text(if (explainOpen) "إخفاء" else "اشرحلي", color = Violet, fontSize = 11.sp) }
                        }
                        p.dryRunCmd?.let { dry ->
                            TextButton(
                                onClick = {
                                    Mind.approve(false)
                                    scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                                        com.soultechnologies.soultermx.term.Session.runMine(dry)
                                    }
                                    onOpenTerminal()
                                },
                                modifier = Modifier.testTag("pending_dryrun_btn"),
                            ) { Text("معاينة آمنة", color = Amber, fontSize = 11.sp) }
                        }
                        TextButton(
                            onClick = { Mind.approve(false) },
                            modifier = Modifier.testTag("pending_cancel_btn"),
                        ) { Text("إلغاء", color = Dim, fontSize = 12.sp) }
                    }
                }
            }
        }

        Mind.pendingSend?.let { p ->
            Card(
                colors = CardDefaults.cardColors(containerColor = PanelHi),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            ) {
                Column(Modifier.padding(11.dp)) {
                    Text("هيبعت السؤال للموديل الكبير على نفيديا", color = Amber, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Spacer(Modifier.height(4.dp))
                    Text("ده اللي هيتبعت، وبس:", color = Dim, fontSize = 10.sp)
                    Text(
                        p.text,
                        color = Body2, fontSize = 12.sp,
                        lineHeight = 17.sp, modifier = Modifier.padding(top = 2.dp),
                    )
                    Text(
                        "مفيش حاجة تانية بتخرج: لا ملفات، ولا نتائج مسح، ولا مخرجات أوامر، ولا سجل. الموديل: " + p.model,
                        color = Dim, fontSize = 9.sp, lineHeight = 13.sp, modifier = Modifier.padding(top = 4.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            onClick = { Mind.approveSend(true) },
                            colors = ButtonDefaults.buttonColors(containerColor = Amber),
                        ) { Text("ابعت", color = OnAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = { Mind.approveSend(false) }) { Text("لأ", color = Dim, fontSize = 12.sp) }
                    }
                }
            }
        }

        if (Mind.busy && Mind.streamingText.isBlank()) {
            Thinking(Mind.status)
        }

        val suggestions = remember(input) { com.soultechnologies.soultermx.mind.CommandSuggest.match(input) }
        if (suggestions.isNotEmpty()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                suggestions.forEach { s ->
                    Box(
                        Modifier
                            .background(PanelHi, RoundedCornerShape(10.dp))
                            .clickable { input = s.cmd }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Column {
                            Text(s.label, color = Mint, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Text(s.desc, color = Dim, fontSize = 9.sp)
                        }
                    }
                }
            }
        }

        val canPlan = remember(input) {
            input.trim().startsWith("/plan ") || com.soultechnologies.soultermx.mind.Planner.isMulti(input)
        }

        Row(
            Modifier.fillMaxWidth().padding(bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f).testTag("chat_input_field"),
                placeholder = { Text("اكتب أو اتكلم أو / للأوامر…", color = Dim, fontSize = 13.sp) },
                maxLines = 4
            )
            Spacer(Modifier.width(6.dp))
            MicButton(
                onAsk = { said -> Mind.ask(said, speak = speakReplies) },
                onFallback = {
                    if (Voice.available(ctx)) runCatching { speech.launch(Voice.recognizerIntent()) }
                },
            )
            Spacer(Modifier.width(6.dp))
            Button(
                onClick = {
                    val t = input.trim()
                    if (t.isNotEmpty()) {
                        if (t.startsWith("/plan ")) {
                            com.soultechnologies.soultermx.mind.MissionRunner.start(t)
                        } else {
                            Mind.ask(t, speak = speakReplies)
                        }
                        input = ""
                    }
                },
                modifier = Modifier.testTag("chat_send_btn"),
                colors = ButtonDefaults.buttonColors(containerColor = Mint)
            ) { Text("ابعت", color = Ink, fontSize = 13.sp) }
        }

        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { speakReplies = !speakReplies }) {
                Text(if (speakReplies) "🔊 الصوت: شغال" else "🔇 الصوت: مقفول", color = Dim, fontSize = 11.sp)
            }
            if (canPlan && !com.soultechnologies.soultermx.mind.MissionRunner.active) {
                TextButton(
                    onClick = {
                        val t = input.trim()
                        if (t.isNotEmpty()) {
                            com.soultechnologies.soultermx.mind.MissionRunner.start(t)
                            input = ""
                        }
                    },
                    modifier = Modifier.testTag("chat_plan_btn"),
                ) { Text("🗺 نفّذ كخطة", color = Violet, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = {
                Mind.clearHistory()
                Toasts.say("اتمسحت المحادثة")
            }) { Text("مسح المحادثة", color = Dim, fontSize = 11.sp) }
        }
    }

    if (notesOpen) {
        VoiceNotesDialog(onDismiss = { notesOpen = false })
    }
}

@Composable
private fun PersonaAndNotesStrip(onOpenNotes: () -> Unit) {
    val activePersona = com.soultechnologies.soultermx.mind.AiPersona.current
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .background(Panel, RoundedCornerShape(50))
                .clickable { onOpenNotes() }
                .padding(horizontal = 10.dp, vertical = 5.dp)
                .testTag("voice_notes_btn")
        ) {
            Text("🎙 مذكرات (${com.soultechnologies.soultermx.mind.VoiceNotes.items.size})", color = Amber, fontSize = 10.sp)
        }
        com.soultechnologies.soultermx.mind.AiPersona.values().forEach { p ->
            val on = activePersona == p
            Box(
                Modifier
                    .background(if (on) Violet else Panel, RoundedCornerShape(50))
                    .clickable { com.soultechnologies.soultermx.mind.AiPersona.select(p) }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
                    .testTag("persona_${p.id}")
            ) {
                Text(p.titleAr, color = if (on) Ink else Dim, fontSize = 10.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}

@Composable
private fun VoiceNotesDialog(onDismiss: () -> Unit) {
    var draft by remember { mutableStateOf("") }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Panel,
        title = { Text("🎙 مذكرات الميدان", color = Mint, fontWeight = FontWeight.Bold, fontSize = 15.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("سجّل ملاحظة سريعة مربوطة بمساحة العمل الحالية.", color = Dim, fontSize = 11.sp)
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text("اكتب ملاحظة…", fontSize = 11.sp) },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 3,
                )
                Button(
                    onClick = {
                        if (draft.isNotBlank()) {
                            com.soultechnologies.soultermx.mind.VoiceNotes.add(
                                draft,
                                com.soultechnologies.soultermx.radio.Target.line(),
                            )
                            draft = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Mint),
                ) { Text("احفظ المذكرة", color = Ink, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                com.soultechnologies.soultermx.mind.VoiceNotes.items.take(6).forEach { note ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(PanelHi, RoundedCornerShape(8.dp))
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(note.text, color = Body, fontSize = 11.sp)
                            Text(
                                com.soultechnologies.soultermx.mind.Arabic.clock(note.ts) +
                                    if (note.context.isNotBlank()) " · ${note.context}" else "",
                                color = Dim,
                                fontSize = 9.sp,
                            )
                        }
                        TextButton(onClick = { com.soultechnologies.soultermx.mind.VoiceNotes.remove(note.id) }) {
                            Text("حذف", color = Danger, fontSize = 10.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("إغلاق", color = Mint, fontSize = 12.sp) }
        },
    )
}

@Composable
private fun StatusChip() {
    val ready = Engine.ready
    val spec = Models.spec(Models.selected)
    val text = when {
        ready -> "العقل: ${spec?.displayName ?: "موديل"} · ${"%.1f".format(Engine.tokensPerSec)} توكن/ث"
        Models.downloading -> Models.downloadNote
        com.soultechnologies.soultermx.mind.Escalate.ready() -> "الوضع السحابي جاهز (${com.soultechnologies.soultermx.mind.Escalate.model.substringAfterLast('/')})"
        else -> "الموديل مش محمّل — الأدوات شغالة، والكلام الحر بعد التنزيل"
    }
    Row(
        Modifier.fillMaxWidth().padding(top = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(8.dp).background(if (ready || com.soultechnologies.soultermx.mind.Escalate.ready()) Mint else Amber, RoundedCornerShape(4.dp)))
        Spacer(Modifier.width(8.dp))
        Text(text, color = Dim, fontSize = 11.sp)
        Spacer(Modifier.weight(1f))
        Text(Control.active.title.take(14), color = Violet, fontSize = 10.sp)
    }
}
