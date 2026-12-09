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
import com.soultechnologies.soultermx.term.Term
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
 * Draws the terminal at 360dp, which is the phone he has, so the screen can be looked at rather
 * than assumed. The runs are put in by hand: nothing is executed here, the screen only draws
 * [Term.runs], which is also how it works on the phone.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [33],
    qualifiers = "w360dp-h800dp-xxhdpi",
    application = Application::class,
)
class TermScreenshotTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val out = File("build/screens")

    @Before
    fun setUp() {
        Env.app = ApplicationProvider.getApplicationContext()
        Term.runs.clear()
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

    /** First run: nothing typed yet, so the "no memory between commands" note is what he sees. */
    @Test
    fun theFirstLookAtTheTerminal() {
        Term.runs.clear()
        Term.shell = SysTools.Shell.DEBIAN
        compose.setContent {
            SoulTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { TermScreen() }
            }
        }
        compose.waitForIdle()
        shot("term-empty")
    }

    /** A session's worth of runs: both sides, a clean exit, a failure and a cut. */
    @Test
    fun aFewRunsReadAt360dp() {
        Term.runs.addAll(
            listOf(
                Term.Run(
                    SysTools.Shell.DEBIAN, "apt install -y cowpatty", 0,
                    "Reading package lists...\nBuilding dependency tree...\n" +
                        "Setting up cowpatty (4.8-3+b3) ...\nProcessing triggers for libc-bin ...",
                    24_300, at = 1
                ),
                Term.Run(
                    SysTools.Shell.ANDROID, "getprop ro.product.model", 0, "Redmi Note 7", 120, at = 2
                ),
                Term.Run(
                    SysTools.Shell.ANDROID, "ls /root", 2, "ls: /root: Permission denied", 40, at = 3
                ),
                Term.Run(
                    SysTools.Shell.DEBIAN, "apt update", SysTools.EXIT_TIMEOUT,
                    "Hit:1 http://deb.debian.org/debian trixie InRelease\n" +
                        "Get:2 http://deb.debian.org/debian trixie/main arm64 Packages [9,612 kB]\n" +
                        "[الأمر عدّى 600 ثانية واتقطع]",
                    600_000, at = 4
                ),
            )
        )
        Term.shell = SysTools.Shell.DEBIAN
        compose.setContent {
            SoulTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { TermScreen() }
            }
        }
        compose.waitForIdle()
        shot("term-360")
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
                ) { pad -> Text("", modifier = Modifier) }
            }
        }
        compose.waitForIdle()
        shot("term-tabs")
    }
}
