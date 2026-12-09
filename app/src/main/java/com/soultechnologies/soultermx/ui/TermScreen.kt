package com.soultechnologies.soultermx.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soultechnologies.soultermx.term.Session
import com.soultechnologies.soultermx.tools.SysTools
import java.util.Locale

/**
 * The terminal he asked for: one screen, one session, shared with the mind.
 *
 * He types, the mind's commands land in the same stream, and each block says who ran it, which
 * shell it ran in and how it ended. The session is live, so cwd and variables carry from one command
 * to the next - which is the thing that makes it a terminal rather than a command box.
 *
 * While a command runs the input is locked and the stop button takes its place, because with no pty
 * there is nothing to interrupt: the only stop is killing the shell.
 */
@Composable
fun TermScreen() {
    var text by remember { mutableStateOf("") }
    val list = rememberLazyListState()
    val running = Session.running

    LaunchedEffect(Unit) { Session.defaultOnce() }
    LaunchedEffect(Session.blocks.size, running != null, Session.liveText.length) {
        val count = Session.blocks.size + if (running != null) 1 else 0
        if (count > 0) runCatching { list.animateScrollToItem(count - 1) }
    }

    Column(Modifier.fillMaxSize().padding(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("الطرفية", color = Mint, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Spacer(Modifier.width(6.dp))
            Text("مشتركة مع العقل", color = Violet, fontSize = 9.sp)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { Session.clear() }) { Text("امسح", color = Dim, fontSize = 11.sp) }
        }

        if (Session.blocks.isEmpty() && running == null) {
            Column(
                Modifier.fillMaxWidth().background(PanelHi, RoundedCornerShape(10.dp)).padding(10.dp)
            ) {
                Text("جلسة واحدة، للاتنين", color = Amber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text(
                    "الأوامر بتكمل في نفس الجلسة، فـ«cd /tmp» بيفضل للأمر اللي بعده. " +
                        "العقل بيشوف اللي بتكتبه واللي بيرجع، وأوامره بتظهر هنا كمان.",
                    color = Color(0xFFDCE4F7), fontSize = 11.sp, lineHeight = 17.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            Spacer(Modifier.height(8.dp))
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            SysTools.Shell.values().forEach { s ->
                val on = Session.shell == s
                Text(
                    s.ar,
                    color = if (on) Ink else Dim,
                    fontSize = 11.sp,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier
                        .background(if (on) shellColor(s) else Panel, RoundedCornerShape(6.dp))
                        .clickable { Session.shell = s }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                if (Session.shell == SysTools.Shell.DEBIAN) "proot · bash" else "/system/bin/sh",
                color = Dim, fontSize = 9.sp
            )
        }

        Spacer(Modifier.height(6.dp))

        LazyColumn(
            state = list,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(Session.blocks, key = { it.id }) { b -> BlockCard(b, live = null) }
            if (running != null) {
                item(key = "running") { BlockCard(running, live = Session.liveText) }
            }
            if (Session.notice.isNotBlank()) {
                item(key = "notice") {
                    Text(
                        Session.notice,
                        color = Amber, fontSize = 10.sp, lineHeight = 15.sp,
                        modifier = Modifier.fillMaxWidth().background(PanelHi, RoundedCornerShape(8.dp)).padding(8.dp)
                    )
                }
            }
        }

        // The stop is the only control he has while something runs, so it takes the input's place
        // rather than sitting beside it as one more small button.
        if (running != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Danger, RoundedCornerShape(10.dp))
                    .clickable { Session.stop() }
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text("اقفل الأمر اللي شغال", color = Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(8.dp))
                Text(
                    running.command.take(40),
                    color = Ink, fontSize = 10.sp, fontFamily = FontFamily.Monospace,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(6.dp))
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.weight(1f),
                    enabled = running == null,
                    singleLine = true,
                    textStyle = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Left,
                        color = Color(0xFFDCE4F7)
                    ),
                    placeholder = {
                        Text(
                            if (running != null) "مقفول لحد ما الأمر يخلص" else
                                if (Session.shell == SysTools.Shell.DEBIAN) "apt update" else "getprop ro.product.model",
                            color = Dim, fontSize = 11.sp, fontFamily = FontFamily.Monospace
                        )
                    }
                )
            }
            Spacer(Modifier.width(6.dp))
            TextButton(
                onClick = { Session.runMine(text); text = "" },
                enabled = running == null && text.isNotBlank()
            ) {
                Text("نفّذ", color = if (running == null && text.isNotBlank()) Mint else Dim, fontSize = 12.sp)
            }
        }
    }
}

private fun shellColor(s: SysTools.Shell): Color =
    if (s == SysTools.Shell.DEBIAN) Violet else Mint

private fun authorColor(a: Session.Author): Color = when (a) {
    Session.Author.ME -> Amber
    Session.Author.MIND -> Violet
    Session.Author.NOTE -> Dim
}

@Composable
private fun BlockCard(b: Session.Block, live: String?) {
    val exit = b.exit
    Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(10.dp)).padding(9.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Who ran it, and on which side: the two things that were missing and made a line
            // impossible to place.
            Text(
                b.author.ar,
                color = Ink, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .background(authorColor(b.author), RoundedCornerShape(4.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text(
                b.shell.ar,
                color = Ink, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .background(shellColor(b.shell), RoundedCornerShape(4.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            )
            Spacer(Modifier.width(6.dp))
            when {
                live != null -> Text("بيشتغل…", color = Amber, fontSize = 10.sp)
                b.cut -> Text("اتقطع", color = Danger, fontSize = 10.sp)
                exit != null -> Text(Session.exitLabel(exit), color = Color(Session.chipColor(exit)), fontSize = 10.sp)
            }
            Spacer(Modifier.weight(1f))
            if (live == null && !b.cut && exit != null) {
                Text(String.format(Locale.US, "%.1f ث", b.ms / 1000.0), color = Dim, fontSize = 9.sp)
            }
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Text(
                "$ " + b.command,
                color = Color(0xFFDCE4F7), fontSize = 11.sp,
                fontFamily = FontFamily.Monospace, textAlign = TextAlign.Left,
                modifier = Modifier.fillMaxWidth().padding(top = 5.dp)
            )
            val body = live ?: b.output
            if (body.isNotBlank()) {
                Text(
                    body.take(6000),
                    color = if (live != null || exit == 0) Color(0xFFC7D0E6) else Color(0xFFFFD9DE),
                    fontSize = 10.sp, lineHeight = 14.sp,
                    fontFamily = FontFamily.Monospace, textAlign = TextAlign.Left,
                    modifier = Modifier.fillMaxWidth().padding(top = 3.dp)
                )
            }
        }
    }
}
