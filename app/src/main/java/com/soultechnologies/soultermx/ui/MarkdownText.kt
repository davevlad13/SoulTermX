package com.soultechnologies.soultermx.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soultechnologies.soultermx.mind.ShellExplainer
import com.soultechnologies.soultermx.term.Session
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

internal sealed interface MdBlock {
    data class TextBlock(val text: String) : MdBlock
    data class CodeBlock(val lang: String, val code: String) : MdBlock
}

internal fun parseMarkdownBlocks(raw: String): List<MdBlock> {
    if (!raw.contains("```")) return listOf(MdBlock.TextBlock(raw))
    val out = ArrayList<MdBlock>()
    val lines = raw.lines()
    val buf = StringBuilder()
    var inCode = false
    var lang = ""

    fun flushText() {
        val s = buf.toString().trim('\n')
        if (s.isNotEmpty()) out.add(MdBlock.TextBlock(s))
        buf.setLength(0)
    }

    for (line in lines) {
        val trimmed = line.trim()
        if (trimmed.startsWith("```")) {
            if (!inCode) {
                flushText()
                inCode = true
                lang = trimmed.removePrefix("```").trim()
            } else {
                val code = buf.toString().trimEnd('\n')
                if (code.isNotEmpty()) out.add(MdBlock.CodeBlock(lang, code))
                buf.setLength(0)
                inCode = false
                lang = ""
            }
        } else {
            if (buf.isNotEmpty()) buf.append('\n')
            buf.append(line)
        }
    }
    if (inCode) {
        val code = buf.toString().trimEnd('\n')
        if (code.isNotEmpty()) out.add(MdBlock.CodeBlock(lang, code))
    } else {
        flushText()
    }
    return if (out.isEmpty()) listOf(MdBlock.TextBlock(raw)) else out
}

@Composable
internal fun MarkdownText(
    raw: String,
    textColor: Color,
    onOpenTerminal: () -> Unit = {},
) {
    val blocks = remember(raw) { parseMarkdownBlocks(raw) }
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.TextBlock -> {
                    Text(
                        text = styleInline(Bidi.isolate(block.text)),
                        color = textColor,
                        fontSize = 14.sp,
                        lineHeight = 21.sp,
                    )
                }
                is MdBlock.CodeBlock -> {
                    var explained by remember(block.code) { mutableStateOf(false) }
                    var copied by remember(block.code) { mutableStateOf(false) }
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .background(Ink, RoundedCornerShape(10.dp))
                            .padding(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                block.lang.ifBlank { "shell" },
                                color = Violet,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.weight(1f))
                            TextButton(
                                onClick = { explained = !explained },
                                modifier = Modifier.testTag("md_explain_btn"),
                            ) {
                                Text(if (explained) "إخفاء الشرح" else "اشرحلي", color = Amber, fontSize = 10.sp)
                            }
                            TextButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(block.code))
                                    copied = true
                                },
                                modifier = Modifier.testTag("md_copy_btn"),
                            ) {
                                Text(if (copied) "اتنسخ ✓" else "نسخ", color = Mint, fontSize = 10.sp)
                            }
                            TextButton(
                                onClick = {
                                    scope.launch(Dispatchers.IO) { Session.runMine(block.code) }
                                    onOpenTerminal()
                                },
                                modifier = Modifier.testTag("md_run_btn"),
                            ) {
                                Text("▶ شغّل", color = Mint, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(
                                block.code,
                                color = Body2,
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                            )
                        }
                        if (explained) {
                            val exp = remember(block.code) { ShellExplainer.explain(block.code) }
                            Spacer(Modifier.height(4.dp))
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .background(PanelHi, RoundedCornerShape(8.dp))
                                    .padding(8.dp)
                            ) {
                                Text(exp.riskLabel, color = if (exp.riskLevel >= 2) Danger else if (exp.riskLevel == 1) Amber else Mint, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                Text(exp.summary, color = Body, fontSize = 10.sp)
                                exp.flags.forEach { (flag, desc) ->
                                    Text("• $flag: $desc", color = Dim, fontSize = 10.sp, lineHeight = 14.sp)
                                }
                                Text(exp.impactPreview, color = Body2, fontSize = 10.sp, lineHeight = 14.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun styleInline(text: String): AnnotatedString {
    if (!text.contains('`') && !text.contains("**")) return AnnotatedString(text)
    return buildAnnotatedString {
        var i = 0
        while (i < text.length) {
            if (text[i] == '`') {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    withStyle(SpanStyle(fontFamily = FontFamily.Monospace, color = Mint, background = PanelHi)) {
                        append(text.substring(i + 1, end))
                    }
                    i = end + 1
                    continue
                }
            }
            if (i + 1 < text.length && text[i] == '*' && text[i + 1] == '*') {
                val end = text.indexOf("**", i + 2)
                if (end > i + 2) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append(text.substring(i + 2, end))
                    }
                    i = end + 2
                    continue
                }
            }
            append(text[i])
            i++
        }
    }
}
