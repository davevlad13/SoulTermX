package com.soultechnologies.soultermx.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.activity.compose.BackHandler
import androidx.compose.ui.platform.testTag
import com.soultechnologies.soultermx.corpus.CmdSearch
import com.soultechnologies.soultermx.corpus.Corpus
import com.soultechnologies.soultermx.term.Session
import org.json.JSONObject

/**
 * The library: every tool the old SoulTerm app carried plus the red and blue team tools added
 * later, with its examples, its options and its man page, searchable by name or description and
 * filtered by side (red / blue / both / utility) and by where it can actually run.
 */
@Composable
fun CorpusScreen(onOpenTerminal: () -> Unit = {}) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    // Saved, not just remembered: the search, the two filters and the open tool survive leaving
    // the tab. The enums are kept by name so they can be saved at all.
    var query by rememberSaveable { mutableStateOf("") }
    var sideName by rememberSaveable { mutableStateOf("") }
    var tierName by rememberSaveable { mutableStateOf("") }
    var open by rememberSaveable { mutableStateOf<Int?>(null) }
    var inCommands by rememberSaveable { mutableStateOf(false) }
    val side = sideName.takeIf { it.isNotBlank() }?.let { runCatching { Corpus.Side.valueOf(it) }.getOrNull() }
    val tier = tierName.takeIf { it.isNotBlank() }?.let { runCatching { Corpus.Tier.valueOf(it) }.getOrNull() }
    var hits by remember { mutableStateOf<List<CmdSearch.Hit>?>(null) }
    var searching by remember { mutableStateOf(false) }

    val current = open
    if (current != null) {
        BackHandler { open = null }
        CorpusDetail(
            i = current,
            onBack = { open = null },
            onCopy = { clipboard.setText(AnnotatedString(it)) },
            onRun = { cmd ->
                Session.runMine(cmd)
                onOpenTerminal()
            },
        )
        return
    }

    val all = remember { Corpus.rows(ctx) }
    val rows = remember(query, side, tier) { Corpus.search(ctx, query, side, tier) }
    val runnable = all.count { it.tier == Corpus.Tier.PROOT }

    // Searching every command line is only worth doing once he has typed something: the whole
    // library is 5 MB of entries and reading them for a one-letter query is wasted work.
    LaunchedEffect(inCommands, query) {
        if (!inCommands || query.trim().length < 2) {
            hits = null
            searching = false
            return@LaunchedEffect
        }
        searching = true
        hits = CmdSearch.run(ctx, query)
        searching = false
    }

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Text("مكتبة الأدوات", color = Mint, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            placeholder = {
                Text(
                    if (inCommands) "دوّر في أوامر كل الأدوات" else "دوّر باسم الأداة أو وصفها",
                    color = Dim,
                    fontSize = 12.sp,
                )
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("ابحث في الأوامر", inCommands) { inCommands = !inCommands }
            if (!inCommands) {
                Chip("الكل", side == null) { sideName = "" }
                Chip("أحمر", side == Corpus.Side.RED) { sideName = Corpus.Side.RED.name }
                Chip("أزرق", side == Corpus.Side.BLUE) { sideName = Corpus.Side.BLUE.name }
                Chip("أحمر وأزرق", side == Corpus.Side.BOTH) { sideName = Corpus.Side.BOTH.name }
                Chip("مساعدة", side == Corpus.Side.UTIL) { sideName = Corpus.Side.UTIL.name }
            }
        }
        Spacer(Modifier.height(4.dp))

        if (inCommands) {
            CommandHits(
                hits = hits,
                searching = searching,
                query = query,
                onCopy = { clipboard.setText(AnnotatedString(it)) },
                onRun = { cmd ->
                    Session.runMine(cmd)
                    onOpenTerminal()
                },
                onOpen = { open = it },
            )
            return@Column
        }

        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("كل الأماكن", tier == null) { tierName = "" }
            Chip("شغال دلوقتي", tier == Corpus.Tier.PROOT) { tierName = Corpus.Tier.PROOT.name }
            Chip("محتاج روت", tier == Corpus.Tier.ROOT) { tierName = Corpus.Tier.ROOT.name }
            Chip("كارت USB", tier == Corpus.Tier.USB) { tierName = Corpus.Tier.USB.name }
            Chip("رانر", tier == Corpus.Tier.RUNNER) { tierName = Corpus.Tier.RUNNER.name }
            Chip("مش عملي", tier == Corpus.Tier.NOGO) { tierName = Corpus.Tier.NOGO.name }
        }
        Spacer(Modifier.height(6.dp))

        // One count per chip. As a single interpunct string the bidi reordering put the blue count
        // first and the total last, which read as nonsense; separate chips cannot be reordered
        // inside themselves.
        if (query.isBlank() && side == null && tier == null) {
            // Numbers are not filters. As pills they looked exactly like the two rows above them and
            // he tried to press them; as one plain line they read as what they are.
            Text(
                "${all.size} أداة · $runnable شغالة النهارده · " +
                    "${all.count { it.side == Corpus.Side.RED }} أحمر · ${all.count { it.side == Corpus.Side.BLUE }} أزرق",
                color = Dim, fontSize = 11.sp, lineHeight = 16.sp
            )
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
                        .clickable { open = r.i }
                        .padding(9.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(r.title, color = Body2, fontSize = 13.sp, fontWeight = FontWeight.Medium)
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
                    Text(Bidi.mix(r.what), color = Dim, fontSize = 11.sp, lineHeight = 16.sp, maxLines = 3)
                }
            }
        }
    }
}

/** The command search: one card per tool, the lines in it that match what he typed, copy and open. */
@Composable
private fun ColumnScope.CommandHits(
    hits: List<CmdSearch.Hit>?,
    searching: Boolean,
    query: String,
    onCopy: (String) -> Unit,
    onRun: (String) -> Unit,
    onOpen: (Int) -> Unit,
) {
    when {
        query.trim().length < 2 ->
            Text("اكتب كلمتين على الأقل، وهدوّر في أوامر المكتبة كلها.", color = Dim, fontSize = 12.sp)
        searching -> Text("بيدوّر…", color = Dim, fontSize = 12.sp)
        hits == null || hits.isEmpty() -> Text("مفيش أمر فيه الكلمة دي.", color = Dim, fontSize = 12.sp)
        else -> {
            Text("${hits.size} أداة فيها أوامر بالكلمة دي", color = Dim, fontSize = 11.sp)
            Spacer(Modifier.height(6.dp))
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                items(hits, key = { it.i }) { hit ->
                    Column(
                        Modifier.fillMaxWidth()
                            .background(Panel, RoundedCornerShape(10.dp))
                            .clickable { onOpen(hit.i) }
                            .padding(9.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(hit.title, color = Body2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            Spacer(Modifier.weight(1f))
                            Text(hit.id, color = Mint, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                        }
                        for (line in hit.lines) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    line,
                                    color = Body2,
                                    fontSize = 10.sp,
                                    lineHeight = 14.sp,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = { onRun(line) }) { Text("▶", color = Amber, fontSize = 10.sp) }
                                TextButton(onClick = { onCopy(line) }) { Text("نسخ", color = Mint, fontSize = 9.sp) }
                            }
                        }
                    }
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
            .heightIn(min = 44.dp)
            .padding(horizontal = 12.dp),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        Text(label, color = if (on) Mint else Body2, fontSize = 12.sp)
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

/** One subcommand of a tool: the line that runs it, and every option it takes. */
internal data class Mode(val base: String, val name: String, val synopsis: String, val opts: List<Pair<String, String>>)

internal sealed class D {
    data class Head(val title: String, val id: String, val cat: String, val what: String, val use: String) : D()
    data class Where(val side: String, val sideColor: Color, val tier: String, val tierColor: Color, val line: String) : D()
    data class Cmd(val label: String, val value: String) : D()
    data class Section(val text: String) : D()
    data class Ex(val command: String, val what: String) : D()
    data class Opt(val base: String, val flag: String, val text: String) : D()
    data class Manual(val text: String) : D()
    data class Note(val text: String) : D()
}

/** How many rows one page of a long list shows before "المزيد". */
private const val PAGE = 50

@Composable
private fun CorpusDetail(i: Int, onBack: () -> Unit, onCopy: (String) -> Unit, onRun: (String) -> Unit) {
    val ctx = LocalContext.current
    val entry = remember(i) { Corpus.entry(ctx, i) }
    val manual = remember(i) { Corpus.manual(ctx, i) }
    var seg by remember(i) { mutableStateOf(0) }
    var q by remember(i) { mutableStateOf("") }
    var shown by remember(i, seg, q) { mutableStateOf(PAGE) }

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
        val modes = remember(i) { modesOf(entry) }
        val examples = remember(i) { examplesOf(entry) }
        val opts = remember(i) { modes.sumOf { it.opts.size } }
        val head = remember(i) { headOf(entry) }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Chip("أوامر · ${examples.size + modes.size}", seg == 0) { seg = 0 }
            Chip("خيارات · $opts", seg == 1) { seg = 1 }
            Chip("الدليل", seg == 2) { seg = 2 }
        }
        if (seg != 2) {
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = q,
                onValueChange = { q = it },
                singleLine = true,
                placeholder = { Text(if (seg == 0) "دوّر في أوامر الأداة" else "دوّر في خياراتها", color = Dim, fontSize = 11.sp) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            )
        }
        Spacer(Modifier.height(6.dp))

        val rows = remember(i, seg, q) {
            when (seg) {
                0 -> commandRows(head, entry, examples, modes, q)
                1 -> optionRows(head, modes, q)
                else -> manualRows(head, manual, entry)
            }
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            items(rows.take(shown)) { d -> DrawRow(d, onCopy, onRun) }
            if (rows.size > shown) {
                item {
                    TextButton(onClick = { shown += PAGE }) {
                        Text("المزيد · فاضل ${rows.size - shown}", color = Mint, fontSize = 11.sp)
                    }
                }
            }
            item { Spacer(Modifier.height(20.dp)) }
        }
    }
}

@Composable
private fun DrawRow(d: D, onCopy: (String) -> Unit, onRun: (String) -> Unit) {
    when (d) {
        is D.Head -> Column {
            Text(d.title, color = Body, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            if (d.cat.isNotBlank()) Text(d.cat, color = Dim, fontSize = 10.sp)
            Spacer(Modifier.height(4.dp))
            Text(d.what, color = Body2, fontSize = 12.sp, lineHeight = 18.sp)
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
            Text(d.line, color = Body2, fontSize = 10.sp, lineHeight = 15.sp)
        }
        is D.Section -> Text(d.text, color = Mint, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
        is D.Cmd -> Row(
            Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(8.dp)).padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(d.label, color = Dim, fontSize = 9.sp)
                Text(d.value, color = Body2, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            }
            TextButton(onClick = { onRun(d.value) }) { Text("▶", color = Amber, fontSize = 10.sp) }
            TextButton(onClick = { onCopy(d.value) }) { Text("نسخ", color = Mint, fontSize = 10.sp) }
        }
        is D.Ex -> Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(8.dp)).padding(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(d.command, color = Body2, fontSize = 11.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f))
                TextButton(onClick = { onRun(d.command) }) { Text("▶", color = Amber, fontSize = 10.sp) }
                TextButton(onClick = { onCopy(d.command) }) { Text("نسخ", color = Mint, fontSize = 10.sp) }
            }
            if (d.what.isNotBlank()) Text(d.what, color = Dim, fontSize = 10.sp, lineHeight = 14.sp)
        }
        is D.Opt -> Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(8.dp)).padding(7.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val cmd = withFlag(d.base, d.flag)
                Text(cmd, color = Mint, fontSize = 10.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f))
                TextButton(onClick = { onRun(cmd) }) { Text("▶", color = Amber, fontSize = 9.sp) }
                TextButton(onClick = { onCopy(cmd) }) { Text("نسخ", color = Mint, fontSize = 9.sp) }
            }
            if (d.text.isNotBlank()) Text(d.text, color = Dim, fontSize = 10.sp, lineHeight = 14.sp)
        }
        is D.Manual -> Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(8.dp)).padding(8.dp)) {
            Text(d.text, color = Dim, fontSize = 9.sp, fontFamily = FontFamily.Monospace, lineHeight = 13.sp)
        }
        is D.Note -> Column(Modifier.fillMaxWidth().background(PanelHi, RoundedCornerShape(8.dp)).padding(8.dp)) {
            Text("على أندرويد", color = Mint, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Text(d.text, color = Body2, fontSize = 10.sp, lineHeight = 15.sp)
        }
    }
}

/** A subcommand line with one option appended, which is the smallest thing worth copying. */
internal fun withFlag(base: String, flag: String): String {
    val b = base.trim()
    val f = flag.trim()
    return when {
        f.isEmpty() -> b
        b.isEmpty() -> f
        else -> "$b $f"
    }
}

internal fun modesOf(entry: JSONObject): List<Mode> {
    val records = entry.optJSONArray("m") ?: return emptyList()
    val out = ArrayList<Mode>(records.length())
    for (k in 0 until records.length()) {
        val rec = records.optJSONObject(k) ?: continue
        val pairs = ArrayList<Pair<String, String>>()
        val opts = rec.optJSONArray("o")
        if (opts != null) {
            for (j in 0 until opts.length()) {
                val pair = opts.optJSONArray(j) ?: continue
                val raw = pair.optString(0).trim()
                val desc = pair.optString(1).trim()
                val flag = Corpus.runnableFlag(raw, desc)
                if (flag.isEmpty()) continue
                pairs.add(flag to desc)
            }
        }
        out.add(Mode(rec.optString("b").trim(), rec.optString("n").trim(), rec.optString("y").trim(), pairs))
    }
    return out
}

internal fun examplesOf(entry: JSONObject): List<Pair<String, String>> {
    val arr = entry.optJSONArray("e") ?: return emptyList()
    val out = ArrayList<Pair<String, String>>(arr.length())
    for (k in 0 until arr.length()) {
        val o = arr.optJSONObject(k) ?: continue
        val cmd = o.optString("c").trim()
        if (cmd.isEmpty()) continue
        out.add(cmd to o.optString("w").trim())
    }
    return out
}

private fun headOf(entry: JSONObject): D.Head = D.Head(
    title = entry.optString("a"),
    id = entry.optString("id"),
    cat = entry.optString("c"),
    what = entry.optString("w"),
    use = entry.optString("u"),
)

private fun whereOf(entry: JSONObject): D.Where {
    val side = Corpus.Side.of(entry.optString("s"))
    val tier = Corpus.Tier.of(entry.optString("x"))
    return D.Where(sideLabel(side), sideColor(side), tier.ar, tierColor(tier), tier.line)
}

/** The man pages repeat the subcommand in its own name; do not print it twice. */
private fun shortName(base: String, name: String): String {
    if (base.isBlank()) return name
    if (name.startsWith(base)) {
        return name.removePrefix(base).trimStart(' ', '-', ':', '·').trim()
    }
    return name
}

private fun matches(q: String, vararg parts: String): Boolean {
    if (q.isBlank()) return true
    val needle = q.trim().lowercase()
    return parts.any { it.lowercase().contains(needle) }
}

/**
 * The commands segment: what to install it with, the curated examples, then one copy-ready line
 * per subcommand. Every line here runs as written.
 */
internal fun commandRows(head: D.Head, entry: JSONObject, examples: List<Pair<String, String>>, modes: List<Mode>, q: String): List<D> {
    val out = ArrayList<D>()
    out.add(head)
    out.add(whereOf(entry))
    val install = entry.optString("i")
    if (install.isNotBlank() && matches(q, install, "التثبيت")) out.add(D.Cmd("التثبيت", install))
    val version = entry.optString("v")
    if (version.isNotBlank() && matches(q, version, "الإصدار")) out.add(D.Cmd("الإصدار", version))
    val source = entry.optString("g")
    if (source.isNotBlank() && matches(q, source, "المصدر")) out.add(D.Cmd("المصدر", source))

    val ex = examples.filter { matches(q, it.first, it.second) }
    if (ex.isNotEmpty()) {
        out.add(D.Section("أوامر جاهزة · ${ex.size}"))
        for ((cmd, why) in ex) out.add(D.Ex(cmd, why))
    }
    val ms = modes.filter { m -> matches(q, m.base, m.name, m.synopsis) || m.opts.any { matches(q, it.first, it.second) } }
    if (ms.isNotEmpty()) {
        out.add(D.Section("أوامر فرعية · ${ms.size}"))
        for (m in ms) {
            if (m.base.isBlank()) continue
            val label = buildString {
                append("أمر")
                val short = shortName(m.base, m.name)
                if (short.isNotBlank()) append(" · ").append(short)
                if (m.opts.isNotEmpty()) append(" · ").append(m.opts.size).append(" خيار")
            }
            out.add(D.Cmd(label, m.base))
        }
    }
    return out
}

/** The options segment: every option of every subcommand, each with the line that runs it. */
internal fun optionRows(head: D.Head, modes: List<Mode>, q: String): List<D> {
    val out = ArrayList<D>()
    out.add(head)
    for (m in modes) {
        val kept = m.opts.filter { matches(q, it.first, it.second) }
        if (kept.isEmpty()) continue
        val label = buildString {
            append(m.base.ifBlank { m.name })
            val short = shortName(m.base, m.name)
            if (short.isNotBlank() && m.base.isNotBlank()) append(" · ").append(short)
            append(" · ").append(kept.size).append(" خيار")
        }
        out.add(D.Section(label))
        for ((flag, text) in kept) out.add(D.Opt(m.base, flag, text))
    }
    return out
}

private fun manualRows(head: D.Head, manual: String?, entry: JSONObject): List<D> {
    val out = ArrayList<D>()
    out.add(head)
    out.add(whereOf(entry))
    if (!manual.isNullOrBlank()) {
        out.add(D.Section("صفحة الدليل"))
        out.add(D.Manual(if (manual.length > 60_000) manual.take(60_000) + "\n…" else manual))
    } else {
        out.add(D.Section("مفيش صفحة دليل محفوظة للأداة دي."))
    }
    val note = entry.optString("n")
    if (note.isNotBlank()) out.add(D.Note(note))
    return out
}
