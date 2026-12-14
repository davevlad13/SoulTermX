package com.soultechnologies.soultermx.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.soultechnologies.soultermx.DState
import com.soultechnologies.soultermx.Debian
import com.soultechnologies.soultermx.Env
import com.soultechnologies.soultermx.MindService
import com.soultechnologies.soultermx.control.Control
import com.soultechnologies.soultermx.control.Profile
import com.soultechnologies.soultermx.control.talkerNoticeNeeded
import com.soultechnologies.soultermx.memory.MindDb
import com.soultechnologies.soultermx.mind.Engine
import com.soultechnologies.soultermx.mind.Escalate
import com.soultechnologies.soultermx.mind.Lang
import com.soultechnologies.soultermx.mind.Models
import com.soultechnologies.soultermx.radio.RadioMemory
import com.soultechnologies.soultermx.sleep.Sleep
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.testTag
import com.soultechnologies.soultermx.control.BackupManager
import com.soultechnologies.soultermx.tools.Tools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * He owns the mind and the app. Two tabs, one profile: the mind tab decides who it is
 * and what it may do, the app tab decides what exists on the phone, what runs in the
 * background, what is kept and for how long. Both save into the same JSON he can export
 * and paste back.
 */
@Composable
fun ControlScreen() {
    var tab by remember { mutableStateOf(0) }
    var p: Profile by remember { mutableStateOf(Control.active) }
    var msg by remember { mutableStateOf("") }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    fun reload() { p = Control.active }

    val safExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val json = BackupManager.exportFullJson()
                    ctx.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
                }.isSuccess
            }
            msg = if (ok) "اتصدّرت النسخة الشاملة بنجاح" else "فشل حفظ الملف"
        }
    }

    val safImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val rep = withContext(Dispatchers.IO) {
                val raw = runCatching {
                    ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }.getOrNull() ?: ""
                if (raw.isBlank()) BackupManager.RestoreReport(false, "تعذر قراءة الملف")
                else BackupManager.importFullJson(raw)
            }
            reload()
            msg = rep.summary
        }
    }

    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = tab, containerColor = Panel, contentColor = Mint) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("العقل", fontSize = 13.sp) })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("التطبيق", fontSize = 13.sp) })
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // ---- profile header, shared by both tabs ----
            Section("البروفايل والنسخ الاحتياطي") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProfileButton("التجربة — مفتوح", Control.activeId == "test") { Control.select("test"); reload() }
                    ProfileButton("الإصدار — للتوزيع", Control.activeId == "release") { Control.select("release"); reload() }
                }
                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = { safExportLauncher.launch("soultermx-backup-${System.currentTimeMillis()}.json") },
                        colors = ButtonDefaults.buttonColors(containerColor = Mint),
                        modifier = Modifier.testTag("control_saf_export_btn"),
                    ) { Text("تصدير شامل (SAF)", color = OnAccent, fontSize = 11.sp) }
                    Button(
                        onClick = { safImportLauncher.launch(arrayOf("application/json", "*/*")) },
                        colors = ButtonDefaults.buttonColors(containerColor = PanelHi),
                        modifier = Modifier.testTag("control_saf_import_btn"),
                    ) { Text("استيراد شامل", color = Body, fontSize = 11.sp) }
                }
                Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        msg = Control.exportActive()?.let { "اتصدّر: $it" } ?: "مقدرتش أكتب على /sdcard"
                    }) { Text("صدّر JSON", color = Mint, fontSize = 12.sp) }
                    TextButton(onClick = { Control.resetActive(); reload(); msg = "رجعت الافتراضي" }) {
                        Text("رجّع الافتراضي", color = Dim, fontSize = 12.sp)
                    }
                }
                if (msg.isNotBlank()) Text(msg, color = Amber, fontSize = 10.sp)
            }

            // ---- a line, not a switch: the interface is Arabic, the mind is English and fixed ----
            Section("اللغة") {
                Text(
                    "الواجهة عربي. العقل شغال إنجليزي وثابت كده: البرومبت والأمثلة والقواعد كلها إنجليزي، " +
                        "ومفيش حاجة هنا بتغيّر لغة العقل.",
                    color = Dim, fontSize = 10.sp, lineHeight = 14.sp, modifier = Modifier.padding(top = 4.dp)
                )
            }

            if (tab == 0) MindTab(p, ::reload) else AppTab(p, ::reload, scope, ctx, { msg = it })

            Text(
                "كل أداة بتتنفذ بتتسجل في تبويب السجل: الاسم، الوسائط، النتيجة، والوقت.",
                color = Dim, fontSize = 10.sp, lineHeight = 15.sp
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun MindTab(p: Profile, reload: () -> Unit) {
    Section("شخصية العقل (البرومبت)") {
        OutlinedTextField(
            value = p.systemPrompt,
            onValueChange = { v -> Control.editActive { it.copy(systemPrompt = v) }; reload() },
            modifier = Modifier.fillMaxWidth().height(190.dp),
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 11.sp, lineHeight = 16.sp)
        )
    }

    Section("قواعد الرفض والأمان (سطر لكل قاعدة — سيبها فاضية لو مش عايزها)") {
        OutlinedTextField(
            value = p.rules.joinToString("\n"),
            onValueChange = { v -> Control.editActive { it.copy(rules = v.lines()) }; reload() },
            modifier = Modifier.fillMaxWidth().height(130.dp),
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 11.sp, lineHeight = 16.sp)
        )
    }

    Section("الأدوات (${p.enabledTools.size} شغالة من ${Tools.all.size})") {
        for (t in Tools.all) {
            Row(Modifier.fillMaxWidth().padding(vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(t.titleAr, color = Body, fontSize = 12.sp)
                    Text(t.name + if (t.writes) " · بيكتب" else "", color = Dim, fontSize = 9.sp)
                }
                Switch(
                    checked = p.enabledTools.contains(t.name),
                    onCheckedChange = { on ->
                        Control.editActive { prof ->
                            prof.copy(enabledTools = if (on) prof.enabledTools + t.name else prof.enabledTools - t.name)
                        }
                        reload()
                    }
                )
            }
        }
    }

    Section("الحدود") {
        // Asked once, then never again, and only when the budget is not the scored one: the app
        // says what it wants and why instead of changing his setting quietly.
        if (talkerNoticeNeeded(Control.talkerNoticeDone(), p.talkerMaxTokens)) {
            Column(
                Modifier.fillMaxWidth().background(PanelHi, RoundedCornerShape(12.dp)).padding(10.dp)
            ) {
                Text(
                    "الموديل اتقاس على ${Control.TRAINED_TALKER_TOKENS} توكن للرد، والبروفايل ده على ${p.talkerMaxTokens}. أظبطه على ${Control.TRAINED_TALKER_TOKENS}؟",
                    color = Body, fontSize = 12.sp, lineHeight = 17.sp,
                )
                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        Control.setTalkerTokens(Control.TRAINED_TALKER_TOKENS)
                        Control.finishTalkerNotice()
                        reload()
                    }) { Text("ظبطها ${Control.TRAINED_TALKER_TOKENS}", fontSize = 12.sp) }
                    TextButton(onClick = { Control.finishTalkerNotice(); reload() }) {
                        Text("سيبها زي ما هي", color = Dim, fontSize = 12.sp)
                    }
                }
            }
        }
        LimitSlider("أقصى توكنز للراوتر", p.routerMaxTokens.toFloat(), 32f..200f) { v ->
            Control.editActive { it.copy(routerMaxTokens = v.toInt()) }; reload()
        }
        LimitSlider("أقصى توكنز للرد", p.talkerMaxTokens.toFloat(), 64f..600f) { v ->
            Control.setTalkerTokens(v.toInt()); reload()
        }
        LimitSlider("الحرارة (temp)", p.temp, 0f..1f) { v -> Control.editActive { it.copy(temp = v) }; reload() }
        LimitSlider("أعلى k", p.topK.toFloat(), 1f..100f) { v -> Control.editActive { it.copy(topK = v.toInt()) }; reload() }
        LimitSlider("مدة المسح (ثانية)", p.scanSeconds.toFloat(), 5f..60f) { v ->
            Control.editActive { it.copy(scanSeconds = v.toInt()) }; reload()
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("العقل يشرح نتيجة الأداة بكلامه", color = Body, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Switch(checked = p.narrateResults, onCheckedChange = { on ->
                Control.editActive { it.copy(narrateResults = on) }; reload()
            })
        }
        // The tap before a command. Level 0 is his own rule and the shipped default; the other two
        // are here because he asked for them, and nothing moves without him tapping one.
        Text("قبل ما ينفّذ", color = Body, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        for ((level, label) in listOf(
            Control.ASK_ALWAYS to "يسألني قبل كل أمر — حتى القراءة (الافتراضي)",
            Control.ASK_WRITES to "يسألني بس قبل اللي بيغيّر أو بيبعت",
            Control.ASK_NEVER to "ينفّذ على طول ويسجّل في السجل",
        )) {
            TextButton(onClick = { Control.editActive { it.copy(askLevel = level) }; reload() }) {
                Text(
                    (if (p.askLevel == level) "✔ " else "• ") + label,
                    color = if (p.askLevel == level) Mint else Dim,
                    fontSize = 11.sp,
                )
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("الوضع الصامت", color = Body, fontSize = 12.sp)
                Text("مش هيتكلم ومش هيشرح نتيجة الأداة بكلامه: الرد نص بس", color = Dim, fontSize = 9.sp)
            }
            Switch(checked = p.silentMode, onCheckedChange = { on ->
                Control.editActive { it.copy(silentMode = on) }; reload()
            })
        }
    }

    Section("الموديل") {
        for (m in Models.catalog) {
            // A bundled model is always available: it is inside the APK and gets copied out on
            // first use, so it is never offered as a download.
            val bundled = m.assetName.isNotBlank()
            val installed = bundled || Models.installed(m) != null
            val active = Models.selected == m.id
            // Selected is not the same as loaded: the model in the RAM right now is the one
            // Engine holds, and switching is only real once that handle has moved.
            val loaded = Engine.ready && Engine.loadedFile == Models.fileOf(m).path
            Column(
                Modifier.fillMaxWidth().background(if (active) PanelHi else Panel, RoundedCornerShape(12.dp)).padding(10.dp)
            ) {
                Text(m.displayName, color = if (active) Mint else Body, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Text("${m.bytes / 1048576} ميجا · ${m.note}", color = Dim, fontSize = 10.sp, lineHeight = 15.sp)
                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!installed) {
                        Button(
                            onClick = { Models.download(m) },
                            enabled = !Models.downloading,
                            colors = ButtonDefaults.buttonColors(containerColor = Mint)
                        ) { Text("نزّل", color = Ink, fontSize = 11.sp) }
                    } else {
                        Button(
                            onClick = {
                                Models.select(m.id)
                                Thread { Models.ensure(m)?.let { Engine.load(it, m.ctx) } }.start()
                                reload()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = if (active) PanelHi else Mint)
                        ) {
                            Text(
                                when {
                                    loaded -> "محمّل دلوقتي"
                                    active -> "بيتحمّل…"
                                    else -> "حمّل ده"
                                },
                                color = if (active) Mint else Ink, fontSize = 11.sp
                            )
                        }
                        if (!bundled) {
                            TextButton(onClick = { Models.delete(m) }) { Text("امسح", color = Danger, fontSize = 11.sp) }
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
        if (Models.downloading) {
            LinearProgressIndicator(progress = { Models.progress }, modifier = Modifier.fillMaxWidth())
            Text(Models.downloadNote, color = Amber, fontSize = 10.sp)
        }
        if (Engine.ready) Text(Engine.state, color = Mint, fontSize = 10.sp)
    }

    // The bigger model: off by default, his key, his model id, and nothing runs without both.
    Section("الموديل الكبير (نفيديا) — لما العقل يتلخبط") {
        var key by remember { mutableStateOf("") }
        var modelId by remember { mutableStateOf(Escalate.model) }
        var testNote by remember { mutableStateOf("") }
        val scope = rememberCoroutineScope()

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("اسأل موديل أكبر لما العقل المحلي يقف", color = Body, fontSize = 12.sp)
                Text("بيبعت سؤالك بس — مفيش أي حاجة تانية من التليفون", color = Dim, fontSize = 9.sp)
            }
            Switch(checked = Escalate.enabled, onCheckedChange = { Escalate.enable(it) })
        }

        if (Escalate.keyPresent()) {
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "المفتاح محفوظ على التليفون، ومش بيتعرض تاني",
                    color = Mint, fontSize = 11.sp, modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { Escalate.forgetKey(); testNote = "" }) {
                    Text("امسح المفتاح", color = Danger, fontSize = 11.sp)
                }
            }
        } else {
            OutlinedTextField(
                value = key,
                onValueChange = { key = it },
                label = { Text("مفتاح نفيديا (nvidia_api_key)", fontSize = 11.sp) },
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                maxLines = 1,
            )
            Button(
                onClick = { Escalate.saveKey(key); key = ""; testNote = "" },
                enabled = key.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = Mint),
                modifier = Modifier.padding(top = 4.dp),
            ) { Text("احفظ المفتاح", color = Ink, fontSize = 11.sp) }
            Text(
                "اعمله من build.nvidia.com/settings — الطبقة المجانية مش محتاجة كارت",
                color = Dim, fontSize = 9.sp, lineHeight = 13.sp
            )
        }

        OutlinedTextField(
            value = modelId,
            onValueChange = { modelId = it },
            label = { Text("اسم الموديل", fontSize = 11.sp) },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            maxLines = 1,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
            Button(
                onClick = { Escalate.useModel(modelId); modelId = Escalate.model },
                colors = ButtonDefaults.buttonColors(containerColor = Mint),
            ) { Text("احفظ الاسم", color = Ink, fontSize = 11.sp) }
            TextButton(onClick = {
                testNote = "بيسأل نفيديا…"
                scope.launch(Dispatchers.IO) {
                    val r = Escalate.listModels()
                    testNote = r.fold(
                        onSuccess = { ids ->
                            val has = ids.any { it == Escalate.model }
                            "المفتاح شغال · ${ids.size} موديل متاح · موديلك " + if (has) "موجود" else "مش في القايمة"
                        },
                        onFailure = { "المفتاح مش شغال: ${it.message}" }
                    )
                }
            }) { Text("اختبر المفتاح", color = Mint, fontSize = 11.sp) }
        }
        if (testNote.isNotBlank()) {
            Text(testNote, color = Amber, fontSize = 10.sp, lineHeight = 14.sp, modifier = Modifier.padding(top = 3.dp))
        }
        if (Escalate.lastNote.isNotBlank()) Text(Escalate.lastNote, color = Dim, fontSize = 9.sp)

        Text(
            "بيشتغل بس لما العقل ما يلاقيش أداة وما يقدرش يرد، وبياخد موافقتك قبل ما يبعت. " +
                "من غير مفتاح أو من غير نت، التطبيق زي ما هو بالظبط.",
            color = Dim, fontSize = 9.sp, lineHeight = 13.sp, modifier = Modifier.padding(top = 4.dp)
        )
    }
}

@Composable
private fun AppTab(
    p: Profile,
    reload: () -> Unit,
    scope: kotlinx.coroutines.CoroutineScope,
    ctx: android.content.Context,
    say: (String) -> Unit,
) {
    var importText by remember { mutableStateOf("") }
    var showImport by remember { mutableStateOf(false) }
    var freeText by remember { mutableStateOf("") }

    Section("الأدوات الموجودة في التطبيق") {
        Text(
            "دول كل الأدوات اللي الكود بيعرفها. اللي بتقفله من تبويب العقل بيتشال من قدام الموديل " +
                "وبيرفض ينفذ لو طلبه.",
            color = Dim, fontSize = 10.sp, lineHeight = 15.sp
        )
        Spacer(Modifier.height(6.dp))
        for (t in Tools.all) {
            Row(Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
                Text(
                    (if (p.enabledTools.contains(t.name)) "● " else "○ ") + t.titleAr,
                    color = if (p.enabledTools.contains(t.name)) Mint else Dim, fontSize = 11.sp,
                    modifier = Modifier.weight(1f)
                )
                Text(t.name, color = Dim, fontSize = 9.sp)
            }
        }
    }

    Section("الصلاحيات") {
        val list = listOf(
            Manifest.permission.ACCESS_FINE_LOCATION to "الموقع (لازم لأسماء شبكات الواي فاي والبلوتوث)",
            Manifest.permission.RECORD_AUDIO to "الميكروفون (عشان تتكلم بدل ما تكتب)",
            Manifest.permission.WRITE_EXTERNAL_STORAGE to "التخزين (تصدير WiGLE والبروفايل)",
        )
        for ((perm, label) in list) {
            val granted = ContextCompat.checkSelfPermission(ctx, perm) == PackageManager.PERMISSION_GRANTED
            Text((if (granted) "✔ " else "✖ ") + label, color = if (granted) Mint else Danger, fontSize = 11.sp)
        }
        TextButton(onClick = {
            runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }) { Text("افتح إعدادات التطبيق", color = Mint, fontSize = 11.sp) }
        TextButton(onClick = {
            runCatching {
                ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }) { Text("استثناء من توفير البطارية", color = Mint, fontSize = 11.sp) }
    }

    Section("الخلفية") {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("العقل يفضل محمّل", color = Body, fontSize = 12.sp)
                Text("سرفيس في الخلفية بيسيب الموديل في الرام", color = Dim, fontSize = 9.sp)
            }
            Switch(checked = p.keepWarm, onCheckedChange = { on ->
                Control.editActive { it.copy(keepWarm = on) }
                if (on) MindService.start(ctx, "العقل صاحي") else MindService.stop(ctx)
                reload()
            })
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("تلخيص الليل", color = Body, fontSize = 12.sp)
                Text("بيشتغل والتليفون بيتشحن", color = Dim, fontSize = 9.sp)
            }
            Switch(checked = p.sleepEnabled, onCheckedChange = { on ->
                Control.editActive { it.copy(sleepEnabled = on) }
                Sleep.install(ctx)
                reload()
            })
        }
        LimitSlider("مدة الاحتفاظ بسجل الأفعال (يوم)", p.logRetentionDays.toFloat(), 1f..180f) { v ->
            Control.editActive { it.copy(logRetentionDays = v.toInt()) }; reload()
        }
        TextButton(onClick = {
            scope.launch(Dispatchers.IO) {
                MindDb.pruneActions(Control.active.logRetentionDays)
            }
            say("اتنضف السجل على ${Control.active.logRetentionDays} يوم")
        }) { Text("نضّف السجل دلوقتي", color = Dim, fontSize = 11.sp) }
    }

    Section("التخزين") {
        val modelsMb = Env.models.listFiles()?.sumOf { it.length() }?.div(1048576L) ?: 0L
        Text("الموديلات: $modelsMb ميجا", color = Body, fontSize = 11.sp)
        Text("شبكات في الذاكرة: ${RadioMemory.countNets()} · أجهزة: ${RadioMemory.countDevices()}", color = Dim, fontSize = 11.sp)
        Text("أفعال في السجل: ${MindDb.actions(500).size}", color = Dim, fontSize = 11.sp)
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = {
                RadioMemory.clearHistory()
                say("اتمسح تاريخ الراديو")
            }) { Text("امسح تاريخ الراديو", color = Danger, fontSize = 11.sp) }
            TextButton(onClick = {
                MindDb.clearMessages()
                say("اتمسحت المحادثة")
            }) { Text("امسح المحادثة", color = Danger, fontSize = 11.sp) }
        }
    }

    Section("ديبيان (شل كامل)") {
        // The application refreshes this at start; this covers the case where Debian was installed
        // while this process was already running, which is the common one: he taps install, it
        // finishes, and the screen has to say so.
        LaunchedEffect(Unit) { Debian.refresh() }
        val dstate = Debian.state
        val txt = when (dstate) {
            is DState.Ready -> "متثبت وجاهز"
            is DState.Missing -> "مش متثبت — جوه الـ APK، وبياخد ~700 ميجا بعد الفك"
            is DState.Working -> "${dstate.phase} ${(dstate.progress * 100).toInt()}% ${dstate.detail}"
            is DState.Failed -> "فشل: ${dstate.msg}"
        }
        Text(txt, color = Dim, fontSize = 11.sp)
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (dstate !is DState.Ready) {
                Button(
                    onClick = { Debian.install() },
                    enabled = dstate !is DState.Working,
                    colors = ButtonDefaults.buttonColors(containerColor = Mint)
                ) { Text("ثبّت", color = Ink, fontSize = 11.sp) }
            } else {
                TextButton(onClick = { Debian.remove() }) { Text("احذف", color = Danger, fontSize = 11.sp) }
            }
        }
        if (Debian.lastMessage.isNotBlank()) Text(Debian.lastMessage, color = Amber, fontSize = 10.sp)
    }

    Section("استرجاع بروفايل") {
        TextButton(onClick = { showImport = !showImport }) {
            Text(if (showImport) "اقفل" else "الصق JSON لبروفايل", color = Mint, fontSize = 11.sp)
        }
        if (showImport) {
            OutlinedTextField(
                value = importText,
                onValueChange = { importText = it },
                modifier = Modifier.fillMaxWidth().height(120.dp),
                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 10.sp, lineHeight = 14.sp)
            )
            Button(
                onClick = {
                    say(if (Control.importInto(importText)) "البروفايل اترجع" else "الجيسون مش مقروء")
                    reload()
                },
                colors = ButtonDefaults.buttonColors(containerColor = Mint)
            ) { Text("رجّعه", color = Ink, fontSize = 11.sp) }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(14.dp)).padding(11.dp)) {
        Text(title, color = Violet, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        content()
    }
}

@Composable
private fun ProfileButton(label: String, active: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = if (active) Mint else PanelHi)
    ) { Text(label, color = if (active) Ink else Body, fontSize = 11.sp) }
}

@Composable
private fun LimitSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text(label, color = Body, fontSize = 11.sp, modifier = Modifier.weight(1f))
            Text(if (value % 1f == 0f) value.toInt().toString() else "%.2f".format(value), color = Mint, fontSize = 11.sp)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}
