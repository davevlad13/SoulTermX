package com.soultechnologies.soultermx.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soultechnologies.soultermx.voice.PushToTalk

/**
 * Press and hold to talk, let go and the sentence goes in.
 *
 * The hold is the point: with the old dialog he pressed once, a system window took the whole
 * screen, and the recogniser decided for itself when he was finished. Here the finger is the
 * end-of-speech signal, so a short question stays short.
 *
 * When the phone has no recogniser installed at all, the same button falls back to the system
 * dialog through [onFallback], so nothing that worked before stops working.
 *
 * The note replaces the icon in place instead of opening a snackbar: it is one short word, and a
 * snackbar at the bottom of the screen is nowhere near the finger that just pressed this.
 */
@Composable
internal fun MicButton(onAsk: (String) -> Unit, onFallback: () -> Unit) {
    val ctx = LocalContext.current
    var listening by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    val holdOk = remember { PushToTalk.available(ctx) }
    DisposableEffect(Unit) { onDispose { PushToTalk.release() } }

    Box(
        Modifier
            .background(if (listening) Mint else PanelHi, RoundedCornerShape(14.dp))
            .pointerInput(holdOk) {
                detectTapGestures(
                    onPress = {
                        if (holdOk) {
                            note = ""
                            listening = true
                            PushToTalk.start(
                                ctx,
                                onText = { said ->
                                    listening = false
                                    if (said.isNotBlank()) {
                                        note = ""
                                        onAsk(said)
                                    }
                                },
                                onFail = { why ->
                                    listening = false
                                    note = why
                                },
                            )
                            val released = tryAwaitRelease()
                            if (released) PushToTalk.stop() else PushToTalk.cancel()
                        } else {
                            onFallback()
                        }
                    }
                )
            }
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        if (note.isBlank()) Text("🎙", fontSize = 16.sp)
        else Text(note, color = Amber, fontSize = 9.sp)
    }
}
