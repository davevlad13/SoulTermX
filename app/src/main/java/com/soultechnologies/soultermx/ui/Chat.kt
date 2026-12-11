package com.soultechnologies.soultermx.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatScreen() {
    val ctx = LocalContext.current
    var input by remember { mutableStateOf("") }
    var speakReplies by remember { mutableStateOf(false) }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val listState = rememberLazyListState()
    val card = remember { MindDb.latestCard() }
    var cardHidden by remember { mutableStateOf(false) }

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

    LaunchedEffect(Mind.lines.size, Mind.busy) {
        if (Mind.lines.isNotEmpty()) listState.animateScrollToItem(Mind.lines.size - 1)
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        StatusChip()

        QuickActions(
            onPick = { phrase -> if (!Mind.busy) Mind.ask(phrase) },
            enabled = !Mind.busy,
        )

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
                    Text(card.text, color = Color(0xFFE8EDF9), fontSize = 14.sp, lineHeight = 21.sp)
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
                                "بشتغل جوه التليفون من غير نت. قولي «امسح» أشوف الواي فاي حواليك، " +
                                    "«الأجهزة» أعدّ الموبايلات اللي حواليها، «نفذ ls» أشغّل شل أندرويد، " +
                                    "أو اسألني أي حاجة والموديل يرد.",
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
                            .fillMaxWidth(0.9f)
                            .background(if (mine) PanelHi else Panel, RoundedCornerShape(14.dp))
                            // A tap opens the three things he does with a line he already has;
                            // a long press does the same, because a tap is also how a text field
                            // gets focus and a stray tap should not hide the actions again.
                            .combinedClickable(
                                onClick = { actionsOpen = !actionsOpen },
                                onLongClick = { actionsOpen = true },
                            )
                            .padding(11.dp)
                    ) {
                        Column {
                            // Where the answer came from, when it was not the mind on this phone.
                            // Its own Text, in the default family: a monospace font has no Arabic
                            // glyphs and a mixed run gets reordered.
                            if (line.via.isNotBlank()) {
                                Text(
                                    line.via,
                                    color = Amber, fontSize = 9.sp, lineHeight = 13.sp,
                                    modifier = Modifier.padding(bottom = 3.dp)
                                )
                            }
                            Text(Bidi.isolate(line.text), color = if (mine) Color(0xFFDCE4F7) else Color(0xFFE8EDF9), fontSize = 14.sp, lineHeight = 21.sp)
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
        }

        Mind.pending?.let { p ->
            val (ar, en) = com.soultechnologies.soultermx.tools.CommandSafety.label(p.verdict)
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
                        color = Color(0xFFDCE4F7), fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace, lineHeight = 17.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            onClick = { Mind.approve(true) },
                            colors = ButtonDefaults.buttonColors(containerColor = Mint),
                        ) { Text("نفّذ", color = Color(0xFF06070A), fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = { Mind.approve(false) }) { Text("إلغاء", color = Dim, fontSize = 12.sp) }
                    }
                }
            }
        }

        // A question about to leave the phone. It shows the exact text, because that text is the
        // whole of what leaves: no files, no scan results, no command output, no history.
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
                        color = Color(0xFFDCE4F7), fontSize = 12.sp,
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
                        ) { Text("ابعت", color = Color(0xFF06070A), fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = { Mind.approveSend(false) }) { Text("لأ", color = Dim, fontSize = 12.sp) }
                    }
                }
            }
        }

        if (Mind.busy) {
            Text(
                Mind.status.ifBlank { "شغال…" },
                color = Mint, fontSize = 12.sp, modifier = Modifier.padding(bottom = 6.dp)
            )
        }

        Row(
            Modifier.fillMaxWidth().padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("اكتب أو اتكلم…", color = Dim, fontSize = 13.sp) },
                maxLines = 4
            )
            Spacer(Modifier.width(6.dp))
            Button(
                onClick = {
                    if (Voice.available(ctx)) runCatching { speech.launch(Voice.recognizerIntent()) }
                },
                colors = ButtonDefaults.buttonColors(containerColor = PanelHi),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp)
            ) { Text("🎙", fontSize = 16.sp) }
            Spacer(Modifier.width(6.dp))
            Button(
                onClick = {
                    val t = input.trim()
                    if (t.isNotEmpty()) {
                        Mind.ask(t, speak = speakReplies)
                        input = ""
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Mint)
            ) { Text("ابعت", color = Ink, fontSize = 13.sp) }
        }

        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { speakReplies = !speakReplies }) {
                Text(if (speakReplies) "🔊 الرد بالصوت: شغال" else "🔇 الرد بالصوت: مقفول", color = Dim, fontSize = 12.sp)
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { Mind.clearHistory() }) { Text("مسح المحادثة", color = Dim, fontSize = 12.sp) }
        }
    }
}

@Composable
private fun StatusChip() {
    val ready = Engine.ready
    val spec = Models.spec(Models.selected)
    val text = when {
        ready -> "العقل: ${spec?.displayName ?: "موديل"} · ${"%.1f".format(Engine.tokensPerSec)} توكن/ث"
        Models.downloading -> Models.downloadNote
        else -> "الموديل مش محمّل — الأدوات شغالة، والكلام الحر بعد التنزيل"
    }
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(8.dp).background(if (ready) Mint else Amber, RoundedCornerShape(4.dp)))
        Spacer(Modifier.width(8.dp))
        Text(text, color = Dim, fontSize = 11.sp)
        Spacer(Modifier.weight(1f))
        Text(Control.active.title.take(14), color = Violet, fontSize = 10.sp)
    }
}
