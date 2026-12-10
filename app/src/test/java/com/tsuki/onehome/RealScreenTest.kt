package com.tsuki.onehome

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tsuki.onehome.core.L
import com.tsuki.onehome.ui.SettingsActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Screenshots of the real SettingsActivity: the real activity, the real state
 * from OneHomeApp, the real navigation. No mock screens.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w411dp-h891dp-xxhdpi")
class RealScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<SettingsActivity>()

    private val outDir = File("/downloads/onehome-shots").apply { mkdirs() }

    private fun shot(name: String) {
        compose.waitForIdle()
        val decor: View = compose.activity.window.decorView
        if (decor.width == 0 || decor.height == 0) {
            decor.measure(
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2340, View.MeasureSpec.EXACTLY)
            )
            decor.layout(0, 0, 1080, 2340)
        }
        val bmp = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
        decor.draw(Canvas(bmp))
        File(outDir, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("shot $name ${bmp.width}x${bmp.height}")
    }

    private fun openRow(vararg candidateLabels: String) {
        for (label in candidateLabels) {
            val nodes = compose.onAllNodesWithText(label)
            if (nodes.fetchSemanticsNodes().isNotEmpty()) {
                nodes[0].performClick()
                compose.waitForIdle()
                return
            }
        }
        error("no row found for ${candidateLabels.toList()}")
    }

    @Test
    fun real_settings_main() {
        shot("10-real-settings.png")
    }

    @Test
    fun real_settings_home_section() {
        openRow(L.s(R.string.home_screen), "Home screen")
        shot("11-real-home-section.png")
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp-xxhdpi")
    fun real_settings_main_arabic() {
        shot("12-real-settings-ar.png")
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp-xxhdpi")
    fun real_settings_apps_section_arabic() {
        openRow(L.s(R.string.apps_screen), "Apps screen", "شاشة التطبيقات")
        shot("13-real-apps-section-ar.png")
    }
}
