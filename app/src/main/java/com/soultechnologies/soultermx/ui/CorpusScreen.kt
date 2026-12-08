package com.soultechnologies.soultermx.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soultechnologies.soultermx.corpus.Corpus
import org.json.JSONObject

/**
 * The library: every tool the old SoulTerm app carried plus the red and blue team tools added
 * later, with its examples, its options and its man page, searchable by name or description and
 * filtered by side (red / blue / both / utility) and by where it can actually run.
 *
 * Read straight from the assets, never from the network, and never fed to the model: the prompt,
 * the grammar and the tool catalogue are untouched. What he does with a command he copies is his
 * call, and it still goes through the mind or the terminal like any other command.
 */
@Composable
fun CorpusScreen() {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var query by remember { mutableStateOf("") }
    var side by remember { mutableStateOf<Corpus.Side?>(null) }
    var tier by remember { mutableStateOf<Corpus.Tier?>(null) }
    var open by remember { mutableStateOf<Corpus.Row?>(null) }

    val current = open
    if (current != null) {
        CorpusDetail(current.i, onBack = { open = null }, onCopy = { clipboard.setText(AnnotatedString(it)) })
        return
    }

    val all = remember { Corpus.rows(ctx) }
    val rows = remember(query, side, tier) { Corpus.search(ctx, query, side, tier) }
    val runnable = all.count { it.tier == Corpus.Tier.PROOT }

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Text("مكتبة الأدوات", color = Mint, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            placeholder = { Text("دوّر باسم الأداة أو وصفها", color = Dim, fontSize = 12.sp) },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("الكل", side == null) { side = null }
            Chip("أحمر", side == Corpus.Side.RED) { side = Corpus.Side.RED }
            Chip("أزرق", side == Corpus.Side.BLUE) { side = Corpus.Side.BLUE }
            Chip("أحمر وأزرق", side == Corpus.Side.BOTH) { side = Corpus.Side.BOTH }
            Chip("مساعدة", side == Corpus.Side.UTIL) { side = Corpus.Side.UTIL }
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("كل الأماكن", tier == null) { tier = null }
            Chip("شغال دلوقتي", tier == Corpus.Tier.PROOT) { tier = Corpus.Tier.PROOT }
            Chip("محتاج روت", tier == Corpus.Tier.ROOT) { tier = Corpus.Tier.ROOT }
            Chip("كارت USB", tier == Corpus.Tier.USB) { tier = Corpus.Tier.USB }
            Chip("رانر", tier == Corpus.Tier.RUNNER) { tier = Corpus.Tier.RUNNER }
            Chip("مش عملي", tier == Corpus.Tier.NOGO) { tier = Corpus.Tier.NOGO }
        }
        Spacer(Modifier.height(6.dp))
        // One count per chip. As a single interpunct string the bidi reordering put the blue count
        // first and the total last, which read as nonsense; separate chips cannot be reordered
        // inside themselves.
        if (query.isBlank() && side == null && tier == null) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CountChip("${all.size} أداة")
                CountChip("$runnable شغالة النهارده")
                CountChip("${all.count { it.side == Corpus.Side.RED }} أحمر")
                CountChip("${all.count { it.side == Corpus.Side.BLUE }} أزرق")
            }
        } else {
            Text("${rows.size} من ${all.size}", color = Dim, fontSize = 11.sp)
        }
        Spacer(Modifier.height(6.dp))
        if (rows.isEmpty()) {
            Text("مفيش أداة بالوصف ده.", color = Dim, fontSize = 12.sp)
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            items(rows, key = { it.i }) { r ->
                Column(
                    Modifier.fillMaxWidth()
                        .background(Panel, RoundedCornerShape(10.dp))
                        .clickable { open = r }
                        .padding(9.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(r.title, color = Color(0xFFDCE4F7), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.weight(1f))
                        Text(r.id, color = Mint, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // Separate labels rather than one middot-joined string: the same bidi
                        // reordering that broke the counts line put the category before the side.
                        Text(sideLabel(r.side), color = sideColor(r.side), fontSize = 9.sp)
                        Spacer(Modifier.width(6.dp))
                        Text(r.tier.short, color = tierColor(r.tier), fontSize = 9.sp)
                        if (r.category.isNotBlank()) {
                            Spacer(Modifier.width(6.dp))
                            Text(r.category, color = Dim, fontSize = 9.sp)
                        }
                        if (r.documented) {
                            Spacer(Modifier.width(6.dp))
                            Text("✓ موثّق", color = Mint, fontSize = 9.sp)
                        }
                    }
                    Text(r.what, color = Dim, fontSize = 10.sp, lineHeight = 14.sp, maxLines = 2)
                }
            }
        }
    }
}

@Composable
private fun CountChip(label: String) {
    Box(
        Modifier
            .background(Panel, RoundedCornerShape(20.dp))
            .padding(horizontal = 9.dp, vertical = 4.dp)
    ) {
        Text(label, color = Dim, fontSize = 10.sp)
    }
}

@Composable
private fun Chip(label: String, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .background(if (on) PanelHi else Panel, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(label, color = if (on) Mint else Dim, fontSize = 11.sp)
    }
}

private fun sideLabel(side: Corpus.Side): String = when (side) {
    Corpus.Side.RED -> "أحمر"
    Corpus.Side.BLUE -> "أزرق"
    Corpus.Side.BOTH -> "أحمر وأزرق"
    Corpus.Side.UTIL -> "مساعدة"
}

private fun sideColor(side: Corpus.Side): Color = when (side) {
    Corpus.Side.RED -> Color(0xFFE06C75)
    Corpus.Side.BLUE -> Color(0xFF6C9BF0)
    Corpus.Side.BOTH -> Color(0xFFC792EA)
    Corpus.Side.UTIL -> Dim
}

private fun tierColor(tier: Corpus.Tier): Color = when (tier) {
    Corpus.Tier.PROOT -> Mint
    Corpus.Tier.NOGO -> Dim
    else -> Color(0xFFE5C07B)
}

private sealed class D {
    data class Head(val title: String, val id: String, val cat: String, val what: String, val use: String) : D()
    data class Where(val side: String, val sideColor: Color, val tier: String, val tierColor: Color, val line: String) : D()
    data class Cmd(val label: String, val value: String) : D()
    data class Section(val text: String) : D()
    data class Ex(val command: String, val what: String) : D()
    data class Rec(val program: String, val name: String, val synopsis: String) : D()
    data class Opt(val flag: String, val text: String) : D()
    data class Manual(val text: String) : D()
    data class Note(val text: String) : D()
}

@Composable
private fun CorpusDetail(i: Int, onBack: () -> Unit, onCopy: (String) -> Unit) {
    val ctx = LocalContext.current
    val entry = remember(i) { Corpus.entry(ctx, i) }
    val manual = remember(i) { Corpus.manual(ctx, i) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("رجوع", color = Mint, fontSize = 12.sp) }
            Spacer(Modifier.weight(1f))
            Text(entry?.optString("id") ?: "", color = Mint, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        }
        if (entry == null) {
            Text("مقدرتش أقرا الأداة دي.", color = Dim, fontSize = 12.sp, modifier = Modifier.padding(12.dp))
            return@Column
        }
        val detail = remember(i) { detailItems(entry, manual) }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            items(detail) { d ->
                when (d) {
                    is D.Head -> Column {
                        Text(d.title, color = Color(0xFFF3F5F8), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        if (d.cat.isNotBlank()) Text(d.cat, color = Dim, fontSize = 10.sp)
                        Spacer(Modifier.height(4.dp))
                        Text(d.what, color = Color(0xFFDCE4F7), fontSize = 12.sp, lineHeight = 18.sp)
                        if (d.use.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(d.use, color = Dim, fontSize = 11.sp, lineHeight = 16.sp)
                        }
                    }
                    is D.Where -> Column(Modifier.fillMaxWidth().background(PanelHi, RoundedCornerShape(8.dp)).padding(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(d.side, color = d.sideColor, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Text(" · ", color = Dim, fontSize = 10.sp)
                            Text(d.tier, color = d.tierColor, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                        Text(d.line, color = Color(0xFFDCE4F7), fontSize = 10.sp, lineHeight = 15.sp)
                    }
                    is D.Section -> Text(d.text, color = Mint, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                    is D.Cmd -> Row(
                        Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(8.dp)).padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(d.label, color = Dim, fontSize = 9.sp)
                            Text(d.value, color = Color(0xFFDCE4F7), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                        }
                        TextButton(onClick = { onCopy(d.value) }) { Text("نسخ", color = Mint, fontSize = 10.sp) }
                    }
                    is D.Ex -> Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(8.dp)).padding(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(d.command, color = Color(0xFFDCE4F7), fontSize = 11.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f))
                            TextButton(onClick = { onCopy(d.command) }) { Text("نسخ", color = Mint, fontSize = 10.sp) }
                        }
                        if (d.what.isNotBlank()) Text(d.what, color = Dim, fontSize = 10.sp, lineHeight = 14.sp)
                    }
                    is D.Rec -> Column(Modifier.padding(top = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(d.program, color = Mint, fontSize = 12.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(6.dp))
                            Text(d.name, color = Color(0xFFDCE4F7), fontSize = 11.sp)
                        }
                        if (d.synopsis.isNotBlank()) Text(d.synopsis, color = Dim, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                    }
                    is D.Opt -> Row(Modifier.fillMaxWidth().padding(start = 6.dp)) {
                        Text(d.flag, color = Color(0xFF9FE8D2), fontSize = 10.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.width(96.dp))
                        Text(d.text, color = Dim, fontSize = 10.sp, lineHeight = 14.sp, modifier = Modifier.weight(1f))
                    }
                    is D.Manual -> Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(8.dp)).padding(8.dp)) {
                        Text(d.text, color = Dim, fontSize = 9.sp, fontFamily = FontFamily.Monospace, lineHeight = 13.sp)
                    }
                    is D.Note -> Column(Modifier.fillMaxWidth().background(PanelHi, RoundedCornerShape(8.dp)).padding(8.dp)) {
                        Text("على أندرويد", color = Mint, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Text(d.text, color = Color(0xFFDCE4F7), fontSize = 10.sp, lineHeight = 15.sp)
                    }
                }
            }
            item { Spacer(Modifier.height(20.dp)) }
        }
    }
}

/** Flattens one entry into rows so the list stays lazy even for a tool with hundreds of options. */
private fun detailItems(entry: JSONObject, manual: String?): List<D> {
    val out = ArrayList<D>()
    out.add(
        D.Head(
            title = entry.optString("a"),
            id = entry.optString("id"),
            cat = entry.optString("c"),
            what = entry.optString("w"),
            use = entry.optString("u"),
        )
    )
    val side = Corpus.Side.of(entry.optString("s"))
    val tier = Corpus.Tier.of(entry.optString("x"))
    out.add(D.Where(sideLabel(side), sideColor(side), tier.ar, tierColor(tier), tier.line))

    val install = entry.optString("i")
    if (install.isNotBlank()) out.add(D.Cmd("التثبيت", install))
    val version = entry.optString("v")
    if (version.isNotBlank()) out.add(D.Cmd("الإصدار", version))
    val source = entry.optString("g")
    if (source.isNotBlank()) out.add(D.Cmd("المصدر", source))

    val examples = entry.optJSONArray("e")
    if (examples != null && examples.length() > 0) {
        out.add(D.Section("أوامر جاهزة · ${examples.length()} مثال"))
        for (k in 0 until examples.length()) {
            val o = examples.optJSONObject(k) ?: continue
            out.add(D.Ex(o.optString("c"), o.optString("w")))
        }
    }

    val records = entry.optJSONArray("m")
    if (records != null && records.length() > 0) {
        out.add(D.Section("الدليل والخيارات · ${records.length()} سطر"))
        for (k in 0 until records.length()) {
            val rec = records.optJSONObject(k) ?: continue
            out.add(D.Rec(rec.optString("b"), rec.optString("n"), rec.optString("y")))
            val opts = rec.optJSONArray("o") ?: continue
            for (j in 0 until opts.length()) {
                val pair = opts.optJSONArray(j) ?: continue
                out.add(D.Opt(pair.optString(0), pair.optString(1)))
            }
        }
    }

    if (!manual.isNullOrBlank()) {
        out.add(D.Section("صفحة الدليل"))
        out.add(D.Manual(if (manual.length > 60_000) manual.take(60_000) + "\n…" else manual))
    }

    val note = entry.optString("n")
    if (note.isNotBlank()) out.add(D.Note(note))
    return out
}
