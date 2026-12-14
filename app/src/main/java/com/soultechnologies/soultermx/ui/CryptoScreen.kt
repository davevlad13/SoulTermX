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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soultechnologies.soultermx.tools.CryptoTools

/**
 * Interactive Security Lab Crypto Studio:
 * - JWT Decoder & expiry check
 * - Base64 / Hex / URL encoder & decoder
 * - SHA-256 / SHA-512 / SHA-1 / MD5 & HMAC-SHA256
 * - X.509 PEM certificate inspector
 */
@Composable
fun CryptoScreen() {
    val clip = LocalClipboardManager.current
    var mode by remember { mutableIntStateOf(0) }
    var input by remember { mutableStateOf("") }
    var secretKey by remember { mutableStateOf("") }
    var output by remember { mutableStateOf("") }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("معمل التشفير والـ JWT", color = Mint, fontWeight = FontWeight.Bold, fontSize = 15.sp)

        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf("JWT", "Base64 / Hex / URL", "Hash & HMAC", "شهادة X.509").forEachIndexed { idx, title ->
                Box(
                    Modifier
                        .background(if (mode == idx) PanelHi else Panel, RoundedCornerShape(20.dp))
                        .clickable { mode = idx; output = "" }
                        .heightIn(min = 42.dp)
                        .padding(horizontal = 12.dp)
                        .testTag("crypto_mode_$idx"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(title, color = if (mode == idx) Mint else Body2, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            label = {
                Text(
                    when (mode) {
                        0 -> "ألصق التوكن (eyJ...)"
                        3 -> "ألصق شهادة PEM"
                        else -> "النص أو البيانات"
                    },
                    fontSize = 11.sp,
                )
            },
            minLines = 3,
            maxLines = 6,
            modifier = Modifier.fillMaxWidth().testTag("crypto_input"),
        )

        if (mode == 2) {
            OutlinedTextField(
                value = secretKey,
                onValueChange = { secretKey = it },
                label = { Text("مفتاح HMAC (اختياري)", fontSize = 11.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("crypto_hmac_key"),
            )
        }

        when (mode) {
            0 -> {
                Button(
                    onClick = {
                        val info = CryptoTools.decodeJwt(input)
                        output = if (info == null) "مش توكن JWT صالح (لازم جزئين أو ٣ مفصولين بنقطة)."
                        else buildString {
                            appendLine("== Header ==")
                            appendLine(info.headerJson)
                            appendLine("\n== Payload ==")
                            appendLine(info.payloadJson)
                            appendLine("\nالصلاحية: ${info.expText}" + when (info.expired) {
                                true -> " (منتهي ⚠)"
                                false -> " (ساري ✓)"
                                null -> ""
                            })
                            if (info.signature.isNotBlank()) append("التوقيع: ${info.signature.take(36)}…")
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Mint),
                    modifier = Modifier.testTag("crypto_jwt_decode_btn"),
                ) { Text("فك الـ JWT", color = OnAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
            }
            1 -> {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ActionBtn("B64 ترميز") { output = CryptoTools.base64Encode(input) }
                    ActionBtn("B64 فك") { output = CryptoTools.base64Decode(input) ?: "Base64 غير صالح" }
                    ActionBtn("Hex ترميز") { output = CryptoTools.hexEncode(input) }
                    ActionBtn("Hex فك") { output = CryptoTools.hexDecode(input) ?: "Hex غير صالح" }
                    ActionBtn("URL ترميز") { output = CryptoTools.urlEncode(input) }
                    ActionBtn("URL فك") { output = CryptoTools.urlDecode(input) ?: "URL غير صالح" }
                }
            }
            2 -> {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf("SHA-256", "SHA-512", "SHA-1", "MD5").forEach { alg ->
                        ActionBtn(alg) { output = "$alg:\n" + CryptoTools.digest(alg, input) }
                    }
                    ActionBtn("HMAC-SHA256") {
                        output = if (secretKey.isBlank()) "اكتب مفتاح HMAC فوق الأول."
                        else "HMAC-SHA256:\n" + CryptoTools.hmacSha256(secretKey, input)
                    }
                }
            }
            3 -> {
                Button(
                    onClick = { output = CryptoTools.inspectPemCert(input) },
                    colors = ButtonDefaults.buttonColors(containerColor = Mint),
                    modifier = Modifier.testTag("crypto_cert_inspect_btn"),
                ) { Text("افحص الشهادة", color = OnAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
            }
        }

        if (output.isNotBlank()) {
            Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(10.dp)).padding(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("النتيجة", color = Mint, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    TextButton(
                        onClick = {
                            clip.setText(AnnotatedString(output))
                            Toasts.say("اتنسخ")
                        },
                        modifier = Modifier.testTag("crypto_copy_btn"),
                    ) { Text("نسخ", color = Mint, fontSize = 11.sp) }
                }
                Text(
                    output,
                    color = Body2,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun ActionBtn(label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = PanelHi),
    ) { Text(label, color = Body, fontSize = 11.sp) }
}
