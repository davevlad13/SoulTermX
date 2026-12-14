package com.soultechnologies.soultermx

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import com.soultechnologies.soultermx.control.Control
import com.soultechnologies.soultermx.mind.Engine
import com.soultechnologies.soultermx.mind.Mind
import com.soultechnologies.soultermx.mind.Models
import com.soultechnologies.soultermx.mind.Workspaces
import com.soultechnologies.soultermx.ui.BrandHeader
import com.soultechnologies.soultermx.ui.BrandSplash
import com.soultechnologies.soultermx.ui.ChatScreen
import com.soultechnologies.soultermx.ui.ControlScreen
import com.soultechnologies.soultermx.ui.Dim
import com.soultechnologies.soultermx.ui.Ink
import com.soultechnologies.soultermx.ui.Mint
import com.soultechnologies.soultermx.ui.Panel
import com.soultechnologies.soultermx.ui.RadioScreen
import com.soultechnologies.soultermx.ui.SoulTheme
import com.soultechnologies.soultermx.ui.TermScreen
import com.soultechnologies.soultermx.ui.Toasts
import com.soultechnologies.soultermx.ui.ToolsScreen
import com.soultechnologies.soultermx.voice.Voice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Voice.init()
        Control.load()
        Workspaces.load()
        Mind.loadHistory()
        Models.select(Models.selected)
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                SoulTheme {
                    var splash by remember { mutableStateOf(true) }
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
 * Five streamlined primary destinations (Skills & Logs live inside Tools, keeping the bottom bar
 * airy and uncluttered while preserving TABS shape for SessionScreenshotTest).
 */
internal val TABS = listOf(
    "المحادثة" to "✉",
    "الراديو" to "◉",
    "الطرفية" to "▮",
    "الأدوات" to "▦",
    "التحكم" to "⚙",
)

private fun tabIcon(index: Int): ImageVector = when (index) {
    0 -> Icons.Rounded.ChatBubble
    1 -> Icons.Rounded.Sensors
    2 -> Icons.Rounded.Terminal
    3 -> Icons.Rounded.Build
    else -> Icons.Rounded.Settings
}

@Composable
private fun AppRoot() {
    var tab by rememberSaveable { mutableStateOf(0) }
    val tabState = rememberSaveableStateHolder()
    val ctx = LocalContext.current
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(Toasts.current) {
        val note = Toasts.current ?: return@LaunchedEffect
        snack.showSnackbar(note.text)
        Toasts.clear(note.id)
    }

    LaunchedEffect(Unit) {
        if (!Engine.ready && Control.active.keepWarm) {
            val spec = Models.spec(Models.selected)
            withContext(Dispatchers.IO) {
                val file = Models.ensure(spec) ?: return@withContext
                MindService.start(ctx, "بحمّل العقل…")
                Engine.load(file, spec?.ctx ?: 2048)
            }
        }
    }

    val wide = LocalConfiguration.current.screenWidthDp >= 600

    Scaffold(
        containerColor = Ink,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = {
            if (!wide) {
                NavigationBar(containerColor = Panel) {
                    TABS.forEachIndexed { i, (label, _) ->
                        NavigationBarItem(
                            selected = tab == i,
                            onClick = { tab = i },
                            modifier = Modifier.testTag("nav_tab_$i"),
                            icon = {
                                Icon(
                                    imageVector = tabIcon(i),
                                    contentDescription = label,
                                    tint = if (tab == i) Mint else Dim,
                                )
                            },
                            label = { Text(label, fontSize = 11.sp, maxLines = 1) },
                        )
                    }
                }
            }
        }
    ) { pad ->
        Row(Modifier.fillMaxSize().padding(pad)) {
            if (wide) {
                NavigationRail(containerColor = Panel) {
                    TABS.forEachIndexed { i, (label, _) ->
                        NavigationRailItem(
                            selected = tab == i,
                            onClick = { tab = i },
                            modifier = Modifier.testTag("nav_rail_$i"),
                            icon = {
                                Icon(
                                    imageVector = tabIcon(i),
                                    contentDescription = label,
                                    tint = if (tab == i) Mint else Dim,
                                )
                            },
                            label = { Text(label, fontSize = 11.sp, maxLines = 1) },
                        )
                    }
                }
            }
            Column(Modifier.weight(1f).fillMaxSize().background(Ink)) {
                BrandHeader()
                Box(Modifier.weight(1f).fillMaxSize()) {
                    tabState.SaveableStateProvider(tab) {
                        when (tab) {
                            0 -> ChatScreen(onOpenTerminal = { tab = 2 })
                            1 -> RadioScreen(onOpenTerminal = { tab = 2 })
                            2 -> TermScreen()
                            3 -> ToolsScreen(
                                onOpenTerminal = { tab = 2 },
                                onOpenChat = { tab = 0 },
                            )
                            else -> ControlScreen()
                        }
                    }
                }
            }
        }
    }
}

