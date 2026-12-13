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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soultechnologies.soultermx.mind.Lang
import com.soultechnologies.soultermx.tools.ToolDef
import com.soultechnologies.soultermx.tools.ToolManifest

/**
 * The tools reference: everything the mind can do, grouped by category, with the arguments and
 * one real example for each. It is drawn straight from ToolManifest, the same list that generates
 * the model's catalogue and the grammar, so this page cannot describe a tool the model was not given.
 *
 * English is the primary line because English is what the model reads now, and the Arabic sits
 * under it so nothing is lost for him.
 */
@Composable
fun ToolsScreen() {
    // The subtab survives leaving the tab and coming back, and a rotation.
    var sub by rememberSaveable { mutableStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = sub, containerColor = Panel, contentColor = Mint) {
            Tab(selected = sub == 0, onClick = { sub = 0 }, text = { Text("الأدوات", fontSize = 12.sp) })
            Tab(selected = sub == 1, onClick = { sub = 1 }, text = { Text("الأوامر", fontSize = 12.sp) })
            Tab(selected = sub == 2, onClick = { sub = 2 }, text = { Text("المكتبة", fontSize = 12.sp) })
            Tab(selected = sub == 3, onClick = { sub = 3 }, text = { Text("السريعة", fontSize = 12.sp) })
        }
        when (sub) {
            0 -> ToolsTab()
            1 -> CommandsScreen()
            2 -> CorpusScreen()
            else -> DailyToolsScreen()
        }
    }
}

@Composable
private fun ToolsTab() {
    var query by rememberSaveable { mutableStateOf("") }
    val groups = remember(query) { ToolManifest.grouped(query) }
    val shown = groups.sumOf { it.second.size }

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Text("الأدوات", color = Mint, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Text(
            "${ToolManifest.all.size} أداة · ${ToolManifest.paramCount()} وسيط · " +
                "${ToolManifest.all.count { !it.matcherOnly }} منهم للموديل",
            color = Dim, fontSize = 9.sp
        )
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("دوّر على أداة أو وسيط", color = Dim, fontSize = 12.sp) },
            singleLine = true
        )
        Spacer(Modifier.height(8.dp))
        if (shown == 0) {
            EmptyState(
                title = "مفيش أداة بالاسم ده",
                body = "مفيش أداة ولا وسيط فيه «$query». جرّب كلمة أقصر، أو ارجع لكل الـ" +
                    "${ToolManifest.all.size} أداة.",
                action = "امسح البحث",
                onAction = { query = "" },
            )
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            groups.forEach { (category, tools) ->
                item(key = "h-${category.name}") {
                    Column(Modifier.padding(top = 6.dp, bottom = 2.dp)) {
                        // One heading, not two: the category was printed twice and pushed the first
                        // tool down the screen for nothing.
                        Text(
                            "${category.ar} · ${tools.size} أداة",
                            color = Violet, fontSize = 12.sp, fontWeight = FontWeight.Bold
                        )
                    }
                }
                items(tools, key = { it.name }) { t -> ToolCard(t, Lang.current) }
            }
        }
    }
}

@Composable
private fun ToolCard(t: ToolDef, lang: Lang) {
    // The interface is Arabic, so the Arabic side is the one shown. The mind's own English catalogue
    // is generated from the same manifest and is untouched by anything on this screen.
    val enFirst = false
    Column(
        Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(10.dp)).padding(10.dp)
    ) {
        Row {
            Text(
                if (enFirst) t.titleEn.ifBlank { t.name } else t.titleAr,
                color = Mint, fontSize = 13.sp, fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.weight(1f))
            Text(t.name, color = Dim, fontSize = 9.sp)
        }
        Text(t.titleAr, color = Dim, fontSize = 10.sp)
        Text(
            t.doesAr,
            color = Body2, fontSize = 11.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 3.dp)
        )
        if (t.params.isEmpty()) {
            Text("من غير وسائط", color = Dim, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp))
        } else {
            Text("الوسائط:", color = Dim, fontSize = 10.sp, modifier = Modifier.padding(top = 5.dp))
            t.params.forEach { p ->
                Row(verticalAlignment = androidx.compose.ui.Alignment.Top) {
                    Text("• ", color = Body3, fontSize = 11.sp)
                    Column(Modifier.weight(1f)) {
                        Text(p.ar, color = Body3, fontSize = 11.sp, lineHeight = 16.sp)
                        // One isolated run for the whole Latin part: splitting it into two Texts let
                        // the row's own direction decide which half came first.
                        Text(
                            Bidi.isolate(
                                p.name + " · " + p.type +
                                    (if (p.required) " · required" else " · optional") +
                                    (if (p.default.isNotBlank()) " · default: ${p.default}" else "")
                            ),
                            color = Dim, fontSize = 10.sp, lineHeight = 14.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }
        Text(
            "يرجّع: ${t.returnsAr}",
            color = Dim, fontSize = 11.sp, lineHeight = 15.sp, modifier = Modifier.padding(top = 4.dp)
        )
        Text(
            "مثال: «${t.exampleAr}»",
            color = Amber, fontSize = 11.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 3.dp)
        )
        if (t.exampleArgs != "{}") {
            // The JSON was drawn raw inside the Arabic paragraph, so the braces and the colon were
            // reordered and the example looked broken. It is its own line now, isolated and monospaced.
            Text(
                "الوسائط: " + Bidi.isolate(t.exampleArgs),
                color = Dim, fontSize = 10.sp, lineHeight = 15.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
        val notes = buildList {
            if (t.writes) add("بيكتب على الجهاز")
            if (t.matcherOnly) add("بيتنادى من المطابق، مش من الموديل")
            if (t.needsAr.isNotBlank()) add("يحتاج: ${t.needsAr}")
        }
        if (notes.isNotEmpty()) {
            Text(notes.joinToString(" · "), color = Violet, fontSize = 9.sp, lineHeight = 13.sp, modifier = Modifier.padding(top = 3.dp))
        }
    }
}
