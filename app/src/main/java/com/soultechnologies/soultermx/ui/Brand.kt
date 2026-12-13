/*
 * SoulTerm X - proprietary software.
 * Copyright (c) 2026 Soul Technologies / Ahmed Adel. All rights reserved.
 */
package com.soultechnologies.soultermx.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soultechnologies.soultermx.R
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.delay

/**
 * The brand layer: the SoulTerm X lockup, the splash and the start-screen header.
 *
 * The mark is the SoulTerm ghost cropped to its painted box (res/drawable/ic_ghost_mark.xml,
 * ratio 0.580). Its height is set and the width follows, always. The name is IBM Plex Sans
 * Arabic SemiBold with the X in Bold ember: Alexandria is not bundled, so Plex is the shipped
 * face and nothing may let the system substitute a default face silently.
 */
object BrandInk {
    val base = Color(0xFF06070A)
    val textHi = Color(0xFFF3F5F8)
    val ember = Color(0xFFFF7A2F)
    val faint = Color(0xFF4E5663)
}

val BrandFace: FontFamily = FontFamily(
    Font(R.font.ibm_plex_arabic_semibold, FontWeight.SemiBold),
    Font(R.font.ibm_plex_arabic_bold, FontWeight.Bold),
)

/**
 * Ghost, gap, "SoulTerm X". LTR inside an RTL document, never mirrored, never translated.
 */
@Composable
fun BrandLockup(
    markHeight: Dp,
    gap: Dp,
    nameSize: TextUnit,
    tracking: TextUnit,
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            Image(
                painter = painterResource(R.drawable.ic_ghost_mark),
                contentDescription = null,
                modifier = Modifier.height(markHeight),
            )
            Text(
                text = buildAnnotatedString {
                    // The wordmark is near-white, which is right on the ink background and
                    // invisible on the light one, so it follows the theme like everything else.
                    withStyle(SpanStyle(color = if (Palette.dark) BrandInk.textHi else Palette.body)) { append("SoulTerm ") }
                    withStyle(SpanStyle(color = BrandInk.ember, fontWeight = FontWeight.Bold)) { append("X") }
                },
                fontFamily = BrandFace,
                fontWeight = FontWeight.SemiBold,
                fontSize = nameSize,
                letterSpacing = tracking,
                lineHeight = nameSize,
                maxLines = 1,
            )
        }
    }
}

/** Splash: the lockup centred, 26 dp above the middle, fading in over 220 ms. */
@Composable
fun BrandSplash(onDone: () -> Unit) {
    var shown by remember { mutableStateOf(false) }
    val alpha by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(durationMillis = 220),
        label = "splashAlpha",
    )
    LaunchedEffect(Unit) {
        shown = true
        delay(360)
        onDone()
    }
    // The splash follows the theme too: a near-white wordmark on a light splash is invisible.
    Box(Modifier.fillMaxSize().background(Palette.ink)) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(Modifier.offset(y = (-26).dp).graphicsLayer { this.alpha = alpha }) {
                    BrandLockup(markHeight = 42.dp, gap = 10.dp, nameSize = 34.sp, tracking = (-0.8).sp)
                }
            }
            Text(
                text = "على الجهاز · v1.0",
                color = BrandInk.faint,
                fontFamily = FontFamily.Monospace,
                fontSize = 9.5.sp,
                letterSpacing = 2.09.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 38.dp),
            )
        }
    }
}

/** Start-screen header: 60 dp tall, lockup at the reading edge, LTR inside. */
@Composable
fun BrandHeader(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(60.dp)
            .padding(start = 16.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        BrandLockup(markHeight = 20.dp, gap = 9.dp, nameSize = 16.sp, tracking = (-0.35).sp)
        Spacer(Modifier.weight(1f))
        // Day and night, on every screen, in the one strip that is always on screen. It is a
        // word and not an icon because a sun and a moon at 10 sp are the same grey smudge.
        Box(
            Modifier
                .background(PanelHi, RoundedCornerShape(50))
                .clickable { Palette.toggle() }
                .padding(horizontal = 10.dp, vertical = 5.dp)
        ) {
            Text(
                if (Palette.dark) "☀ نهاري" else "🌙 ليلي",
                color = Dim, fontSize = 10.sp,
            )
        }
    }
}
