package com.soultechnologies.soultermx

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.soultechnologies.soultermx.control.Control
import com.soultechnologies.soultermx.mind.Engine
import com.soultechnologies.soultermx.mind.Mind
import com.soultechnologies.soultermx.mind.Models
import com.soultechnologies.soultermx.ui.BrandHeader
import com.soultechnologies.soultermx.ui.BrandSplash
import com.soultechnologies.soultermx.ui.ChatScreen
import com.soultechnologies.soultermx.ui.ControlScreen
import com.soultechnologies.soultermx.ui.LogScreen
import com.soultechnologies.soultermx.ui.RadioScreen
import com.soultechnologies.soultermx.ui.SkillsScreen
import com.soultechnologies.soultermx.ui.TermScreen
import com.soultechnologies.soultermx.ui.Toasts
import com.soultechnologies.soultermx.ui.ToolsScreen
import com.soultechnologies.soultermx.ui.SoulTheme
import com.soultechnologies.soultermx.voice.Voice

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Voice.init()
        Control.load()
        Mind.loadHistory()
        Models.select(Models.selected)
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                SoulTheme {
                    var splash by remember { mutableStateOf(true) }
                    // First run explains the five permissions before the system asks for them, and
                    // remembers that it did: the screen is a one-time introduction, not a gate.
                    var onboarded by remember { mutableStateOf(com.soultechnologies.soultermx.ui.onboardingDone()) }
                    when {
                        splash -> BrandSplash(onDone = { splash = false })
                        !onboarded -> com.soultechnologies.soultermx.ui.PermissionsGate(onDone = {
                            com.soultechnologies.soultermx.ui.markOnboardingDone()
                            onboarded = true
                        })
                        else -> AppRoot()
                    }
                }
            }
        }
    }
}

/**
 * The seven tabs, with one monochrome glyph set.
 *
 * They used to be emoji: four drawing styles, full colour, and one of them a plain block, so the bar
 * looked assembled from different apps. These are text glyphs from the same font at the same weight,
 * tinted by the theme, which is what "understated and consistent" means here.
 */
internal val TABS = listOf(
    "المحادثة" to "✉",
    "الراديو" to "◉",
    "المهارات" to "✦",
    "السجل" to "≡",
    "الأدوات" to "▦",
    "الطرفية" to "▮",
    "التحكم" to "⚙",
)

@Composable
private fun AppRoot() {
    // The tab is saved, not just remembered: a rotation used to drop him back on Chat, and a tab
    // that forgets itself is the same class of bug as a screen that forgets its place.
    var tab by rememberSaveable { mutableStateOf(0) }
    // Each tab keeps its own remembered state (subtab, filters, open item, scroll) while it is off
    // screen, so coming back lands him where he was instead of at the top of a reset screen.
    val tabState = rememberSaveableStateHolder()
    val ctx = LocalContext.current
    // One place shows what any screen wants to say, so a failure cannot scroll past unseen in a
    // list that is already moving.
    val snack = remember { androidx.compose.material3.SnackbarHostState() }
    LaunchedEffect(Toasts.current) {
        val note = Toasts.current ?: return@LaunchedEffect
        snack.showSnackbar(note.text)
        Toasts.clear(note.id)
    }

    val perms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }
    LaunchedEffect(Unit) {
        val wanted = listOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE,
        ).filter { ContextCompat.checkSelfPermission(ctx, it) != PackageManager.PERMISSION_GRANTED }
        if (wanted.isNotEmpty()) perms.launch(wanted.toTypedArray())
    }

    // Warm the mind once, off the main thread, so the first question is not a cold start. A
    // bundled model is copied out of the APK on the first launch: 400 MB of writing that must
    // never happen on the UI thread. With the profile's keep-warm switch off nothing is read here
    // at all: Mind.ensureModel brings the model up on the first question that needs it.
    LaunchedEffect(Unit) {
        if (!Engine.ready && Control.active.keepWarm) {
            val spec = Models.spec(Models.selected)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val file = Models.ensure(spec) ?: return@withContext
                MindService.start(ctx, "بحمّل العقل…")
                Engine.load(file, spec?.ctx ?: 2048)
            }
        }
    }

    // Item 32: a wide screen gets a rail on the leading edge instead of a bottom bar. The rail is
    // the same six tabs in the same order, so nothing new is learned; on a phone nothing changes.
    val wide = LocalConfiguration.current.screenWidthDp >= 600

    Scaffold(
        containerColor = com.soultechnologies.soultermx.ui.Ink,
        snackbarHost = { androidx.compose.material3.SnackbarHost(snack) },
        bottomBar = {
            if (!wide) {
                NavigationBar(containerColor = com.soultechnologies.soultermx.ui.Panel) {
                    TABS.forEachIndexed { i, (label, icon) ->
                        NavigationBarItem(
                            selected = tab == i,
                            onClick = { tab = i },
                            icon = { Text(icon, fontSize = 16.sp, color = if (tab == i) com.soultechnologies.soultermx.ui.Ink else com.soultechnologies.soultermx.ui.Dim) },
                            label = { Text(label) },
                        )
                    }
                }
            }
        }
    ) { pad ->
      androidx.compose.foundation.layout.Row(Modifier.fillMaxSize().padding(pad)) {
        if (wide) {
            NavigationRail(containerColor = com.soultechnologies.soultermx.ui.Panel) {
                TABS.forEachIndexed { i, (label, icon) ->
                    NavigationRailItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Text(icon, fontSize = 16.sp, color = if (tab == i) com.soultechnologies.soultermx.ui.Ink else com.soultechnologies.soultermx.ui.Dim) },
                        label = { Text(label) },
                    )
                }
            }
        }
        Column(Modifier.weight(1f).fillMaxSize().background(com.soultechnologies.soultermx.ui.Ink)) {
            BrandHeader()
            Box(Modifier.weight(1f).fillMaxSize()) {
                tabState.SaveableStateProvider(tab) {
                    when (tab) {
                        0 -> ChatScreen()
                        1 -> RadioScreen(onOpenTerminal = { tab = 5 })
                        2 -> SkillsScreen()
                        3 -> LogScreen()
                        4 -> ToolsScreen()
                        5 -> TermScreen()
                        else -> ControlScreen()
                    }
                }
            }
        }
      }
    }
}
