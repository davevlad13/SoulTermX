package com.soultechnologies.soultermx.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.soultechnologies.soultermx.Env
import com.soultechnologies.soultermx.R

/**
 * The palette, and the one switch that flips it.
 *
 * Every colour on every screen is one of these names, so the light theme is not a second skin
 * written out twice: it is the same names resolving to the other set. They are `get()` properties
 * reading a Compose state, which means a screen that draws [Panel] is subscribed to the switch and
 * redraws itself the moment he taps it. Nothing else in the app has to know a theme exists.
 */
object Palette {

    private val prefs get() = Env.app.getSharedPreferences("soultermx", Context.MODE_PRIVATE)

    private fun readDark(): Boolean = runCatching { prefs.getBoolean("theme_dark", true) }.getOrDefault(true)

    // The state is private and the name is a read-only property: a public `var dark` plus a
    // `fun setDark` compile to the same JVM signature (setDark(Z)V) and clash.
    private var darkState by mutableStateOf(readDark())

    val dark: Boolean get() = darkState

    fun setDark(on: Boolean) {
        darkState = on
        runCatching { prefs.edit().putBoolean("theme_dark", on).apply() }
    }

    fun toggle() = setDark(!dark)

    // surfaces
    val ink: Color get() = if (dark) Color(0xFF0B1020) else Color(0xFFF5F7FB)
    val panel: Color get() = if (dark) Color(0xFF141B31) else Color(0xFFFFFFFF)
    val panelHi: Color get() = if (dark) Color(0xFF1C2542) else Color(0xFFE7ECF6)

    // ink that sits on a surface, in three weights
    val body: Color get() = if (dark) Color(0xFFE8EDF9) else Color(0xFF111827)
    val body2: Color get() = if (dark) Color(0xFFDCE4F7) else Color(0xFF1F2937)
    val body3: Color get() = if (dark) Color(0xFFC7D0E6) else Color(0xFF374151)
    val dim: Color get() = if (dark) Color(0xFF9AA6C4) else Color(0xFF5B6478)

    // the one ink that sits on an accent fill
    val onAccent: Color get() = if (dark) Color(0xFF06070A) else Color(0xFFFFFFFF)

    // accents, darkened in the light theme so they stay readable on white
    val mint: Color get() = if (dark) Color(0xFF38E1B0) else Color(0xFF0A7D5F)
    val violet: Color get() = if (dark) Color(0xFF7C8BFF) else Color(0xFF4B57C8)
    val amber: Color get() = if (dark) Color(0xFFFFC46B) else Color(0xFFA15C00)
    val danger: Color get() = if (dark) Color(0xFFFF6B7A) else Color(0xFFB32636)
}

val Ink: Color get() = Palette.ink
val Panel: Color get() = Palette.panel
val PanelHi: Color get() = Palette.panelHi
val Mint: Color get() = Palette.mint
val Violet: Color get() = Palette.violet
val Amber: Color get() = Palette.amber
val Danger: Color get() = Palette.danger
val Dim: Color get() = Palette.dim

/** Body ink on a surface, three weights. Same names in both themes. */
val Body: Color get() = Palette.body
val Body2: Color get() = Palette.body2
val Body3: Color get() = Palette.body3

/** The ink that sits on a [Mint] or [Amber] fill. */
val OnAccent: Color get() = Palette.onAccent

private val darkScheme = darkColorScheme(
    primary = Color(0xFF38E1B0),
    onPrimary = Color(0xFF0B1020),
    secondary = Color(0xFF7C8BFF),
    onSecondary = Color.White,
    background = Color(0xFF0B1020),
    onBackground = Color(0xFFE8EDF9),
    surface = Color(0xFF141B31),
    onSurface = Color(0xFFE8EDF9),
    surfaceVariant = Color(0xFF1C2542),
    onSurfaceVariant = Color(0xFF9AA6C4),
    error = Color(0xFFFF6B7A),
)

private val lightScheme = lightColorScheme(
    primary = Color(0xFF0B8F6D),
    onPrimary = Color.White,
    secondary = Color(0xFF4B57C8),
    onSecondary = Color.White,
    background = Color(0xFFF5F7FB),
    onBackground = Color(0xFF111827),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF111827),
    surfaceVariant = Color(0xFFE7ECF6),
    onSurfaceVariant = Color(0xFF5B6478),
    error = Color(0xFFB32636),
)

val SoulArabicFont: FontFamily = FontFamily(
    Font(R.font.ibm_plex_arabic_semibold, FontWeight.Normal),
    Font(R.font.ibm_plex_arabic_semibold, FontWeight.Medium),
    Font(R.font.ibm_plex_arabic_semibold, FontWeight.SemiBold),
    Font(R.font.ibm_plex_arabic_bold, FontWeight.Bold),
)

private val type = Typography(
    displayLarge = TextStyle(fontFamily = SoulArabicFont, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 40.sp),
    headlineMedium = TextStyle(fontFamily = SoulArabicFont, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 30.sp),
    titleLarge = TextStyle(fontFamily = SoulArabicFont, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = SoulArabicFont, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 23.sp),
    titleSmall = TextStyle(fontFamily = SoulArabicFont, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = SoulArabicFont, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = SoulArabicFont, fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontFamily = SoulArabicFont, fontSize = 12.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = SoulArabicFont, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 18.sp),
    labelMedium = TextStyle(fontFamily = SoulArabicFont, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 15.sp),
    labelSmall = TextStyle(fontFamily = SoulArabicFont, fontSize = 10.sp, lineHeight = 14.sp),
)

@Composable
fun SoulTheme(content: @Composable () -> Unit) {
    // The status and navigation bars are drawn by the system, outside Compose, so they have to be
    // told the same colour the screen is using: without this a light app keeps two black bands.
    val view = LocalView.current
    LaunchedEffect(Palette.dark) {
        var c: Context? = view.context
        while (c is ContextWrapper) {
            if (c is Activity) break
            c = c.baseContext
        }
        val w = (c as? Activity)?.window ?: return@LaunchedEffect
        runCatching {
            w.statusBarColor = Palette.ink.toArgb()
            w.navigationBarColor = Palette.ink.toArgb()
            val ctrl = WindowCompat.getInsetsController(w, view)
            ctrl.isAppearanceLightStatusBars = !Palette.dark
            ctrl.isAppearanceLightNavigationBars = !Palette.dark
        }
    }
    MaterialTheme(
        colorScheme = if (Palette.dark) darkScheme else lightScheme,
        typography = type,
        content = content,
    )
}

/**
 * One set of spacing, type and touch sizes for every card in the app.
 *
 * Cards take these instead of their own numbers, so a later visual pass changes one file and every
 * screen moves with it. Material 3 already enforces a 48dp minimum touch target for its buttons;
 * Space.touch is here for the rows that are tappable without being a Button.
 */
object Space {
    val xs = 4.dp
    val s = 6.dp
    val m = 10.dp
    val l = 16.dp
    val touch = 48.dp
    val corner = 10.dp
}

/** Type scale. Same three sizes the cards already used, now named once. */
object Type {
    val card = 13.sp
    val label = 12.sp
    val body = 11.sp
    val meta = 10.sp
}
