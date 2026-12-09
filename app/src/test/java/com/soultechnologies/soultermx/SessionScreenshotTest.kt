package com.soultechnologies.soultermx

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import com.soultechnologies.soultermx.term.Session
import com.soultechnologies.soultermx.tools.SysTools
import com.soultechnologies.soultermx.ui.SoulTheme
import com.soultechnologies.soultermx.ui.TermScreen
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.io.FileOutputStream

/**
 * Draws the shared terminal at 360dp, the phone he has, so the screen is looked at rather than
 * assumed. The blocks are put in by hand: nothing is executed here, the screen only draws
 * [Session.blocks] and [Session.running], which is also how it works on the phone.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [33],
    qualifiers = "w360dp-h800dp-xxhdpi",
    application = Application::class,
)
class SessionScreenshotTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val out = File("build/screens")

    @Before
    fun setUp() {
        Env.app = ApplicationProvider.getApplicationContext()
        Session.blocks.clear()
        Session.running = null
        Session.notice = ""
        Session.liveText = ""
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        ShadowLooper.idleMainLooper()
        val view: View = compose.activity.window.decorView
        if (view.width == 0 || view.height == 0) {
            val w = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
            val h = View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
            view.measure(w, h)
            view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        }
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        out.mkdirs()
        FileOutputStream(File(out, "$name.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        println("wrote ${File(out, "$name.png").absolutePath} ${bitmap.width}x${bitmap.height}")
    }

    private fun render() {
        compose.setContent {
            SoulTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { TermScreen() }
            }
        }
        compose.waitForIdle()
    }

    /** First look: nothing has run, so the one thing on screen is what the session is. */
    @Test
    fun theFirstLookAtTheSharedTerminal() {
        Session.shell = SysTools.Shell.DEBIAN
        render()
        shot("term-empty")
    }

    /** A stream with both authors in it: his commands and the mind's, in the order they happened. */
    @Test
    fun bothAuthorsInOneStreamAt360dp() {
        Session.shell = SysTools.Shell.DEBIAN
        Session.blocks.addAll(
            listOf(
                Session.Block(
                    1, Session.Author.ME, SysTools.Shell.DEBIAN, "apt install -y cowpatty", 
                    "Reading package lists...\nBuilding dependency tree...\n" +
                        "Setting up cowpatty (4.8-3+b3) ...\nProcessing triggers for libc-bin ...",
                    0, 24_300, at = 1
                ),
                Session.Block(
                    2, Session.Author.MIND, SysTools.Shell.DEBIAN, "cd /root && ls -la",
                    "total 20\ndrwx------ 2 root root 4096 Dec  9 21:02 .\n-rw-r--r-- 1 root root  220 Dec  6 13:20 .bashrc",
                    0, 90, at = 2
                ),
                Session.Block(
                    3, Session.Author.ME, SysTools.Shell.ANDROID, "ls /root", "ls: /root: Permission denied", 2, 40, at = 3
                ),
                Session.Block(
                    4, Session.Author.MIND, SysTools.Shell.DEBIAN, "apt update", "", null, 600_000, cut = true, at = 4
                ),
            )
        )
        Session.notice = "قتلت الأمر اللي كان شغال. الجلسة اتقفلت وأول أمر جديد هيفتحها من جديد (الـcwd بيرجع /root)."
        render()
        shot("term-360")
    }

    /** While something runs the input is gone and the stop is the only control he has. */
    @Test
    fun aRunningCommandShowsTheStop() {
        Session.shell = SysTools.Shell.DEBIAN
        Session.blocks.add(Session.Block(1, Session.Author.ME, SysTools.Shell.DEBIAN, "cd /root", "", 0, 12, at = 1))
        Session.running = Session.Block(
            2, Session.Author.MIND, SysTools.Shell.DEBIAN, "nmap -sT 192.168.1.0/24", "", null, 0, at = 2
        )
        Session.liveText = "Starting Nmap 7.95 ( https://nmap.org )\nNmap scan report for 192.168.1.1\n" +
            "Host is up (0.0042s latency).\nNot shown: 998 closed tcp ports (conn-refused)"
        render()
        shot("term-running")
    }

    /** Seven tabs on a 360dp phone: the terminal tab must not push the labels out of shape. */
    @Test
    fun theTabBarStillFitsWithSevenTabs() {
        compose.setContent {
            SoulTheme {
                Scaffold(
                    bottomBar = {
                        NavigationBar(containerColor = com.soultechnologies.soultermx.ui.Panel) {
                            TABS.forEachIndexed { i, (label, icon) ->
                                NavigationBarItem(
                                    selected = i == 5,
                                    onClick = { },
                                    icon = { Text(icon) },
                                    label = { Text(label) },
                                )
                            }
                        }
                    }
                ) { _ -> Text("", modifier = Modifier) }
            }
        }
        compose.waitForIdle()
        shot("term-tabs")
    }
}
