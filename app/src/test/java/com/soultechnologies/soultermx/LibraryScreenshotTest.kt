package com.soultechnologies.soultermx

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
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
import java.io.File
import java.io.FileOutputStream

/**
 * Draws the tools library and writes the pixels to a file, so the screen can be looked at in CI.
 *
 * This is a real render: Robolectric's native graphics mode runs the same Compose code the phone
 * runs and produces a bitmap. It is not the phone, and it proves layout and text, not touch feel.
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
    val compose = createComposeRule()

    private val out = File("build/screens")

    /** The app object is set by SoulApp on a device; the screen reads paths through it. */
    @Before
    fun setUp() {
        Env.app = ApplicationProvider.getApplicationContext()
    }

    private fun write(name: String) {
        out.mkdirs()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        FileOutputStream(File(out, "$name.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        println("wrote ${File(out, "$name.png").absolutePath}")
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

    private fun render() {
        compose.setContent { CorpusScreen() }
        compose.waitForIdle()
        println("TREE library:\n" + compose.onRoot().printToString(maxDepth = 6))
        write("library")

        // One chip from each filter row, so the filtered state is in the pictures too.
        compose.onNodeWithText("أحمر").performClick()
        compose.waitForIdle()
        write("library-red")

        compose.onNodeWithText("شغال دلوقتي").performClick()
        compose.waitForIdle()
        println("TREE filtered:\n" + compose.onRoot().printToString(maxDepth = 6))
        write("library-red-runnable")
    }
}
