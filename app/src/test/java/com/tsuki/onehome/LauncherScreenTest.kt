package com.tsuki.onehome

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tsuki.onehome.core.AppEntry
import com.tsuki.onehome.core.GridConfig
import com.tsuki.onehome.core.HomeItem
import com.tsuki.onehome.ui.LauncherActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * The real LauncherActivity: the HOME screen itself, workspace grid and dock
 * drawn by the custom view group. The test runtime has no installed apps, so
 * the layout is seeded with app entries; their icons fall back to the
 * placeholder the launcher draws when a package is not installed.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w411dp-h891dp-xxhdpi")
class LauncherScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<LauncherActivity>()

    private val outDir = File("/downloads/onehome-shots").apply { mkdirs() }

    private val names = listOf(
        "Phone", "Messages", "Camera", "Gallery", "Settings", "Clock",
        "Chrome", "Maps", "Calendar", "Notes", "YouTube", "Spotify"
    )

    private fun seed() {
        val app = OneHomeApp.of(compose.activity)
        val grid = GridConfig(4, 6)
        names.take(8).forEachIndexed { i, name ->
            app.workspace.addToPage(
                0,
                HomeItem.app("com.example.app$i", "com.example.app$i.Main", 0, name),
                grid
            )
        }
        names.drop(8).take(4).forEachIndexed { i, name ->
            app.workspace.addToDock(
                HomeItem.app("com.example.dock$i", "com.example.dock$i.Main", 0, name),
                5
            )
        }
        compose.waitForIdle()
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        val decor: View = compose.activity.window.decorView
        // The test runtime has no wallpaper, so the window is white. A dark
        // backdrop stands in for a wallpaper so the white labels are readable.
        decor.setBackgroundColor(android.graphics.Color.rgb(28, 30, 38))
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

    @Test
    fun home_screen() {
        seed()
        shot("14-real-home.png")
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp-xxhdpi")
    fun home_screen_arabic() {
        seed()
        shot("15-real-home-ar.png")
    }
}
