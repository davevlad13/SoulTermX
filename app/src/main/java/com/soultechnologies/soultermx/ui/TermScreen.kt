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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soultechnologies.soultermx.term.Term
import com.soultechnologies.soultermx.tools.SysTools
import java.util.Locale

/**
 * The shell he can type into himself.
 *
 * One command at a time, and the screen says so in the first line he reads: there is no session
 * carried between commands yet, so `cd /tmp` on one line and `ls` on the next are two fresh
 * processes. That is the difference between a thing that looks broken and a thing that is honest
 * about what it does.
 *
 * Everything runs through [SysTools.exec], the same function the mind's shell_run and debian_run
 * call, so what he types here behaves exactly like what the mind runs.
 */
@Composable
fun TermScreen() {
    var text by remember { mutableStateOf("") }
    val list = rememberLazyListState()

    LaunchedEffect(Unit) { Term.defaultOnce() }
    LaunchedEffect(Term.runs.size) {
        if (Term.runs.isNotEmpty()) list.animateScrollToItem(Term.runs.size - 1)
    }

    Column(Modifier.fillMaxSize().padding(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("الطرفية", color = Mint, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Spacer(Modifier.weight(1f))
            if (Term.busy) Text("بينفذ…", color = Amber, fontSize = 10.sp)
            TextButton(onClick = { Term.clear() }) { Text("امسح", color = Dim, fontSize = 11.sp) }
        }

        if (Term.runs.isEmpty()) {
            // Said once, where he is looking, in his own language. He will type `cd /tmp` and then
            // `ls`, and without this line the app looks broken when the second command starts over.
            Column(
                Modifier.fillMaxWidth().background(PanelHi, RoundedCornerShape(10.dp)).padding(10.dp)
            ) {
                Text("كل أمر بيبدأ من جديد", color = Amber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text(
                    "مفيش ذاكرة بين الأوامر: «cd /tmp» لوحده مش هيفضل للأمر اللي بعده. " +
                        "لو عايز سلسلة، اكتبهم في سطر واحد: cd /tmp && ls",
                    color = Color(0xFFDCE4F7), fontSize = 11.sp, lineHeight = 17.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            Spacer(Modifier.height(8.dp))
        } else {
            Text("كل أمر بيبدأ من جديد · عايز سلسلة؟ اكتبهم في سطر واحد بـ &&", color = Dim, fontSize = 9.sp)
            Spacer(Modifier.height(6.dp))
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            SysTools.Shell.values().forEach { s ->
                val on = Term.shell == s
                Text(
                    s.ar,
                    color = if (on) Ink else Dim,
                    fontSize = 11.sp,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier
                        .background(if (on) shellColor(s) else Panel, RoundedCornerShape(6.dp))
                        .clickable { Term.shell = s }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                if (Term.shell == SysTools.Shell.DEBIAN) "proot · bash" else "/system/bin/sh",
                color = Dim, fontSize = 9.sp
            )
        }

        Spacer(Modifier.height(6.dp))

        LazyColumn(
            state = list,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(Term.runs, key = { it.at.toString() + "|" + it.command }) { r -> RunBlock(r) }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.weight(1f),
                    enabled = !Term.busy,
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Left,
                        color = Color(0xFFDCE4F7)
                    ),
                    placeholder = {
                        Text(
                            if (Term.shell == SysTools.Shell.DEBIAN) "apt update" else "getprop ro.product.model",
                            color = Dim, fontSize = 11.sp, fontFamily = FontFamily.Monospace
                        )
                    }
                )
            }
            Spacer(Modifier.width(6.dp))
            TextButton(
                onClick = { Term.run(text); text = "" },
                enabled = !Term.busy && text.isNotBlank()
            ) {
                Text("نفّذ", color = if (!Term.busy && text.isNotBlank()) Mint else Dim, fontSize = 12.sp)
            }
        }
    }
}

private fun shellColor(s: SysTools.Shell): Color =
    if (s == SysTools.Shell.DEBIAN) Violet else Mint

@Composable
private fun RunBlock(r: Term.Run) {
    Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(10.dp)).padding(9.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Which side it ran on, first thing on the line: half the confusion is not knowing
            // whether a command ran on Android or inside Debian.
            Text(
                r.shell.ar,
                color = Ink,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .background(shellColor(r.shell), RoundedCornerShape(4.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(Term.exitLabel(r.exit), color = Color(Term.chipColor(r.exit)), fontSize = 10.sp)
            Spacer(Modifier.weight(1f))
            Text(
                String.format(Locale.US, "%.1f ث", r.ms / 1000.0),
                color = Dim, fontSize = 9.sp
            )
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Text(
                "$ " + r.command,
                color = Color(0xFFDCE4F7), fontSize = 11.sp,
                fontFamily = FontFamily.Monospace, textAlign = TextAlign.Left,
                modifier = Modifier.fillMaxWidth().padding(top = 5.dp)
            )
            Text(
                r.output.ifBlank { "(مفيش أي مخرجات)" }.take(6000),
                color = if (r.exit == 0) Color(0xFFC7D0E6) else Color(0xFFFFD9DE),
                fontSize = 10.sp, lineHeight = 14.sp,
                fontFamily = FontFamily.Monospace, textAlign = TextAlign.Left,
                modifier = Modifier.fillMaxWidth().padding(top = 3.dp)
            )
        }
    }
}
