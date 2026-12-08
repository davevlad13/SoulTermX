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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
    var sub by remember { mutableStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = sub, containerColor = Panel, contentColor = Mint) {
            Tab(selected = sub == 0, onClick = { sub = 0 }, text = { Text("Tools · الأدوات", fontSize = 12.sp) })
            Tab(selected = sub == 1, onClick = { sub = 1 }, text = { Text("Commands · الأوامر", fontSize = 12.sp) })
            Tab(selected = sub == 2, onClick = { sub = 2 }, text = { Text("Library · المكتبة", fontSize = 12.sp) })
        }
        when (sub) {
            0 -> ToolsTab()
            1 -> CommandsScreen()
            else -> CorpusScreen()
        }
    }
}

@Composable
private fun ToolsTab() {
    var query by remember { mutableStateOf("") }
    val lang = Lang.current
    val groups = remember(query) { ToolManifest.grouped(query) }
    val shown = groups.sumOf { it.second.size }

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Text("Tools", color = Mint, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Text("الأدوات", color = Mint, fontSize = 11.sp)
        Text(
            "${ToolManifest.all.size} tools · ${ToolManifest.paramCount()} arguments · " +
                "${ToolManifest.all.count { !it.matcherOnly }} of them reach the model",
            color = Dim, fontSize = 10.sp
        )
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
            placeholder = { Text("Search a tool or an argument · دوّر على أداة", color = Dim, fontSize = 12.sp) },
            singleLine = true
        )
        Spacer(Modifier.height(8.dp))
        if (shown == 0) {
            Text("No tool matches «$query».", color = Dim, fontSize = 12.sp)
            Text("مفيش أداة مطابقة لـ«$query».", color = Dim, fontSize = 10.sp)
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            groups.forEach { (category, tools) ->
                item(key = "h-${category.name}") {
                    Column(Modifier.padding(top = 6.dp, bottom = 2.dp)) {
                        Text(
                            "${category.en} · ${tools.size}",
                            color = Violet, fontSize = 11.sp, fontWeight = FontWeight.Bold
                        )
                        Text(category.ar, color = Dim, fontSize = 9.sp)
                    }
                }
                items(tools, key = { it.name }) { t -> ToolCard(t, lang) }
            }
        }
    }
}

@Composable
private fun ToolCard(t: ToolDef, lang: Lang) {
    val enFirst = lang == Lang.EN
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
        Text(if (enFirst) t.titleAr else t.titleEn, color = Dim, fontSize = 10.sp)
        // what it does, both languages, the one the mind uses first
        Text(
            if (enFirst) t.doesEn else t.doesAr,
            color = Color(0xFFDCE4F7), fontSize = 11.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 3.dp)
        )
        Text(
            if (enFirst) t.doesAr else t.doesEn,
            color = Dim, fontSize = 10.sp, lineHeight = 15.sp, modifier = Modifier.padding(top = 2.dp)
        )
        if (t.params.isEmpty()) {
            Text("No arguments · من غير وسائط", color = Dim, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp))
        } else {
            Text("Arguments · الوسائط:", color = Dim, fontSize = 10.sp, modifier = Modifier.padding(top = 5.dp))
            t.params.forEach { p ->
                val flags = buildString {
                    append(p.type)
                    append(if (p.required) " · required · مطلوب" else " · optional · اختياري")
                    if (p.default.isNotBlank()) append(" · default: ${p.default}")
                }
                Text(
                    "• ${p.name} — ${if (enFirst) p.en else p.ar}  ($flags)",
                    color = Color(0xFFC7D0E6), fontSize = 10.sp, lineHeight = 15.sp
                )
                Text(
                    "    ${if (enFirst) p.ar else p.en}",
                    color = Dim, fontSize = 9.sp, lineHeight = 14.sp
                )
            }
        }
        Text(
            "Returns · يرجّع: ${if (enFirst) t.returnsEn else t.returnsAr}",
            color = Dim, fontSize = 10.sp, lineHeight = 15.sp, modifier = Modifier.padding(top = 4.dp)
        )
        Text(
            "    ${if (enFirst) t.returnsAr else t.returnsEn}",
            color = Dim, fontSize = 9.sp, lineHeight = 14.sp
        )
        Text(
            "Example · مثال: «${if (enFirst) t.exampleEn else t.exampleAr}»",
            color = Amber, fontSize = 10.sp, lineHeight = 15.sp, modifier = Modifier.padding(top = 3.dp)
        )
        Text(
            "    «${if (enFirst) t.exampleAr else t.exampleEn}»",
            color = Dim, fontSize = 9.sp, lineHeight = 14.sp
        )
        if (t.exampleArgs != "{}") {
            Text(t.exampleArgs, color = Dim, fontSize = 9.sp)
        }
        val notes = buildList {
            if (t.writes) add("writes to the phone · بيكتب على الجهاز")
            if (t.matcherOnly) add("picked by the matcher, never by the model · بيتنادى من المطابق")
            if (t.needsEn.isNotBlank()) add("needs: ${t.needsEn} · يحتاج: ${t.needsAr}")
        }
        if (notes.isNotEmpty()) {
            Text(notes.joinToString(" · "), color = Violet, fontSize = 9.sp, lineHeight = 13.sp, modifier = Modifier.padding(top = 3.dp))
        }
    }
}
