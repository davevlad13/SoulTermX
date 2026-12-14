package com.soultechnologies.soultermx.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soultechnologies.soultermx.mind.Lang
import com.soultechnologies.soultermx.mind.Mind
import com.soultechnologies.soultermx.tools.ToolDef
import com.soultechnologies.soultermx.tools.ToolManifest

/**
 * The tools hub: everything the mind can do, quick command recipes, the 342-tool corpus library,
 * everyday phone utilities, activity/skills/logs, Debian GUI package manager, and the Security Lab.
 */
@Composable
fun ToolsScreen(
    onOpenTerminal: () -> Unit = {},
    onOpenChat: () -> Unit = {},
) {
    var sub by rememberSaveable { mutableIntStateOf(0) }
    val subTabs = listOf(
        "الأدوات",
        "الأوامر",
        "المكتبة",
        "السريعة",
        "النشاط",
        "ديبيان",
        "المختبر",
    )
    Column(Modifier.fillMaxSize()) {
        ScrollableTabRow(
            selectedTabIndex = sub,
            containerColor = Panel,
            contentColor = Mint,
            edgePadding = 8.dp,
        ) {
            subTabs.forEachIndexed { idx, title ->
                Tab(
                    selected = sub == idx,
                    onClick = { sub = idx },
                    text = { Text(title, fontSize = 12.sp, fontWeight = if (sub == idx) FontWeight.Bold else FontWeight.Normal) },
                    modifier = Modifier.testTag("tools_subtab_$idx"),
                )
            }
        }
        when (sub) {
            0 -> ToolsTab(onOpenChat)
            1 -> CommandsScreen()
            2 -> CorpusScreen(onOpenTerminal = onOpenTerminal)
            3 -> DailyToolsScreen()
            4 -> ActivityHubScreen()
            5 -> DebianManagerScreen(onOpenTerminal = onOpenTerminal)
            else -> SecurityLabHub()
        }
    }
}

@Composable
private fun ActivityHubScreen() {
    var page by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().background(Panel).padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf("المهارات وكروت الصبح", "سجل الأفعال").forEachIndexed { idx, title ->
                val selected = page == idx
                Box(
                    Modifier
                        .weight(1f)
                        .background(if (selected) PanelHi else Ink, RoundedCornerShape(10.dp))
                        .clickable { page = idx }
                        .heightIn(min = 40.dp)
                        .testTag("activity_toggle_$idx"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        title,
                        color = if (selected) Mint else Body2,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    )
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (page == 0) SkillsScreen() else LogScreen()
        }
    }
}

@Composable
private fun ToolsTab(onOpenChat: () -> Unit) {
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
            modifier = Modifier.fillMaxWidth().testTag("tools_search_input"),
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
                        Text(
                            "${category.ar} · ${tools.size} أداة",
                            color = Violet, fontSize = 12.sp, fontWeight = FontWeight.Bold
                        )
                    }
                }
                items(tools, key = { it.name }) { t -> ToolCard(t, Lang.current, onOpenChat) }
            }
        }
    }
}

@Composable
private fun ToolCard(t: ToolDef, lang: Lang, onOpenChat: () -> Unit) {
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
                Row(verticalAlignment = Alignment.Top) {
                    Text("• ", color = Body3, fontSize = 11.sp)
                    Column(Modifier.weight(1f)) {
                        Text(p.ar, color = Body3, fontSize = 11.sp, lineHeight = 16.sp)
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
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 3.dp)) {
            Text(
                "مثال: «${t.exampleAr}»",
                color = Amber, fontSize = 11.sp, lineHeight = 16.sp, modifier = Modifier.weight(1f)
            )
            if (t.exampleAr.isNotBlank()) {
                TextButton(
                    onClick = {
                        Mind.ask(t.exampleAr)
                        onOpenChat()
                    },
                    modifier = Modifier.testTag("tool_try_${t.name}"),
                ) { Text("جرّب في الشات ←", color = Mint, fontSize = 10.sp) }
            }
        }
        if (t.exampleArgs != "{}") {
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
