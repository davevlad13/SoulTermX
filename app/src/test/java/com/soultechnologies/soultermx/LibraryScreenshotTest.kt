package com.soultechnologies.soultermx

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.printToString
import androidx.test.core.app.ApplicationProvider
import com.soultechnologies.soultermx.ui.CorpusScreen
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
 * Draws the tools library and writes the pixels to a file, so the screen can be looked at in CI.
 *
 * The bitmap comes from drawing the window's view tree onto a Canvas rather than from
 * captureToImage: under Robolectric the compose capture waits for a redraw that never arrives, and
 * times out. Drawing the view tree is the same code path the phone uses to paint the frame.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [33],
    qualifiers = "w411dp-h891dp-xxhdpi",
    // SoulApp calls Env.init, which writes launcher scripts into the app's native library dir and
    // that directory does not exist off a device. The screen only needs Env.app, set below.
    application = Application::class,
)
class LibraryScreenshotTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val out = File("build/screens")

    /** The app object is set by SoulApp on a device; the screen reads paths through it. */
    @Before
    fun setUp() {
        Env.app = ApplicationProvider.getApplicationContext()
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        ShadowLooper.idleMainLooper()
        val view: View = compose.activity.window.decorView
        if (view.width == 0 || view.height == 0) {
            val w = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
            val h = View.MeasureSpec.makeMeasureSpec(2280, View.MeasureSpec.EXACTLY)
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

    @Test
    fun theLibraryScreenRenders() {
        try {
            render()
        } catch (t: Throwable) {
            // The CI log only prints the top frame; this puts the whole stack in the log.
            t.printStackTrace(System.out)
            throw t
        }
    }

    /**
     * The six entries that have no commands upstream must read as an ordinary row with no badge,
     * not as a broken one. This searches for one of them by name and keeps the picture.
     */
    @Test
    fun anUndocumentedToolRenders() {
        compose.setContent { CorpusScreen() }
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).performTextInput("impacket")
        compose.waitForIdle()
        println("TREE undocumented:\n" + compose.onRoot().printToString(maxDepth = 6))
        shot("library-undocumented")
    }

    /** He is on a 360dp phone; the chip rows have to be checked at that width, not at 411dp. */
    @Test
    @Config(qualifiers = "w360dp-h800dp-xxhdpi")
    fun theLibraryScreenAt360dp() {
        compose.setContent { CorpusScreen() }
        compose.waitForIdle()
        println("TREE 360:\n" + compose.onRoot().printToString(maxDepth = 6))
        shot("library-360")
    }

    /**
     * Robolectric does not pump a background coroutine on its own: the command search reads the
     * assets off the main thread, so the test has to keep the looper moving until the rows appear.
     */
    private fun awaitText(substring: String, tries: Int = 400) {
        repeat(tries) {
            compose.waitForIdle()
            ShadowLooper.idleMainLooper()
            if (compose.onAllNodesWithText(substring, substring = true).fetchSemanticsNodes().isNotEmpty()) return
            Thread.sleep(50)
        }
        throw AssertionError("the screen never showed \"$substring\"")
    }

    /** The thin end of the library: two subcommand lines and two options. */
    @Test
    @Config(qualifiers = "w360dp-h800dp-xxhdpi")
    fun aThinToolReadsAt360dp() {
        compose.setContent { CorpusScreen() }
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).performTextInput("cowpatty")
        compose.waitForIdle()
        compose.onNodeWithText("cowpatty - كسر WPA").performClick()
        compose.waitForIdle()
        println("TREE thin detail:\n" + compose.onRoot().printToString(maxDepth = 8))
        shot("library-detail-thin")

        compose.onAllNodesWithText("خيارات", substring = true).onFirst().performClick()
        compose.waitForIdle()
        shot("library-detail-thin-options")
    }

    /** The heavy end: git carries 153 subcommand lines and 2,301 options. */
    @Test
    @Config(qualifiers = "w360dp-h800dp-xxhdpi")
    fun theBiggestToolReadsAt360dp() {
        compose.setContent { CorpusScreen() }
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).performTextInput("git")
        compose.waitForIdle()
        compose.onNodeWithText("Git - إدارة نسخ الكود").performClick()
        compose.waitForIdle()
        println("TREE git detail:\n" + compose.onRoot().printToString(maxDepth = 8))
        shot("library-detail-git")

        compose.onAllNodesWithText("خيارات", substring = true).onFirst().performClick()
        compose.waitForIdle()
        shot("library-detail-git-options")
    }

    /** A word that lives inside the commands, not in any tool name. */
    @Test
    @Config(qualifiers = "w360dp-h800dp-xxhdpi")
    fun theCommandSearchFindsAWordInsideCommands() {
        compose.setContent { CorpusScreen() }
        compose.waitForIdle()
        compose.onNodeWithText("ابحث في الأوامر").performClick()
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).performTextInput("kerberos")
        awaitText("أداة فيها أوامر")
        println("TREE command search:\n" + compose.onRoot().printToString(maxDepth = 8))
        shot("library-commands")
    }

    private fun render() {
        compose.setContent { CorpusScreen() }
        compose.waitForIdle()
        println("TREE library:\n" + compose.onRoot().printToString(maxDepth = 6))
        shot("library")

        // One chip from each filter row, so the filtered state is in the pictures too.
        // The word also appears as a badge on every red tool row, so take the chip itself: it is
        // the first match, the one at the top of the screen.
        compose.onAllNodesWithText("أحمر").onFirst().performClick()
        shot("library-red")

        compose.onAllNodesWithText("شغال دلوقتي").onFirst().performClick()
        println("TREE filtered:\n" + compose.onRoot().printToString(maxDepth = 6))
        shot("library-red-runnable")
    }
}
