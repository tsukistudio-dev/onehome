package com.tsuki.onehome

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tsuki.onehome.core.AppEntry
import com.tsuki.onehome.core.AppRepository
import com.tsuki.onehome.core.IconLoader
import com.tsuki.onehome.core.FolderApp
import com.tsuki.onehome.core.HomeItem
import com.tsuki.onehome.core.Settings
import com.tsuki.onehome.core.ThemeMode
import com.tsuki.onehome.ui.common.SettingsGroup
import com.tsuki.onehome.ui.common.LargeTitle
import com.tsuki.onehome.ui.common.Divider
import com.tsuki.onehome.ui.common.SettingRow
import com.tsuki.onehome.ui.common.SettingSwitch
import com.tsuki.onehome.ui.common.StepperRow
import com.tsuki.onehome.ui.common.SegmentedOptions
import com.tsuki.onehome.ui.drawer.AppDrawer
import com.tsuki.onehome.ui.folder.FolderOverlay
import com.tsuki.onehome.ui.search.FinderOverlay
import com.tsuki.onehome.ui.theme.OneHomeTheme
import androidx.activity.ComponentActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Renders the real composables to PNG with Robolectric's native graphics. These
 * are the app's own UI code paths, not mockups; app icons are placeholders here
 * because the test runtime has no installed apps.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreenshotTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val outDir = File("/downloads/onehome-shots").apply { mkdirs() }

    private val icons: IconLoader by lazy {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        IconLoader(ctx, AppRepository(ctx)) { Settings() }
    }

    private val sampleApps = listOf(
        "Phone", "Messages", "Camera", "Gallery", "Settings", "Clock",
        "Chrome", "Maps", "Calendar", "Notes", "Files", "YouTube",
        "Spotify", "WhatsApp", "Calculator", "Weather"
    ).mapIndexed { i, name ->
        AppEntry("com.example.app$i", "com.example.app$i.Main", 0, name)
    }

    private fun save(name: String, bmp: Bitmap) {
        File(outDir, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /**
     * Draws the real, laid-out view tree (the activity's window, which holds the
     * compose root) into a bitmap. captureToImage() needs a live window redraw
     * that Robolectric does not service, so we draw the view hierarchy instead.
     */
    private fun shot(name: String) {
        compose.waitForIdle()
        val decor: View = compose.activity.window.decorView
        if (decor.width == 0 || decor.height == 0) {
            val w = 1080
            val h = 2340
            decor.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
            )
            decor.layout(0, 0, w, h)
        }
        val bmp = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
        decor.draw(Canvas(bmp))
        save(name, bmp)
        println("shot $name ${bmp.width}x${bmp.height}")
    }

    @Test
    fun settings_main() {
        compose.setContent {
            OneHomeTheme(ThemeMode.DARK) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    androidx.compose.foundation.layout.Column {
                        LargeTitle("Settings", "One Home")
                        SettingsGroup {
                            SettingRow("Home screen", "Grid, icons, labels, dock")
                            Divider()
                            SettingRow("Apps screen", "Drawer grid, sorting, hidden apps")
                            Divider()
                            SettingRow("Folders", "Layout and background")
                        }
                        SettingsGroup {
                            SettingRow("Appearance", "Follow system")
                            Divider()
                            SettingRow("Wallpaper", "Home and lock screen")
                            Divider()
                            SettingRow("Gestures", "Swipe, double tap, pinch")
                        }
                        SettingsGroup {
                            SettingRow("Backup and restore", "Export or import the layout")
                            Divider()
                            SettingRow("Diagnostics", "Permissions and system grants")
                            Divider()
                            SettingRow("About", "Version and privacy")
                        }
                    }
                }
            }
        }
        shot("01-settings.png")
    }

    @Test
    fun settings_home_section() {
        compose.setContent {
            OneHomeTheme(ThemeMode.DARK) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    androidx.compose.foundation.layout.Column {
                        SettingsGroup("Layout") {
                            StepperRow("Grid columns", 4, 3..6) {}
                            Divider()
                            StepperRow("Grid rows", 6, 4..8) {}
                        }
                        SettingsGroup("Icons and labels") {
                            StepperRow("Icon size", 56, 40..80, " dp") {}
                            Divider()
                            StepperRow("Label size", 12, 9..16, " sp") {}
                            Divider()
                            SettingRow("Show app labels", trailing = { SettingSwitch(true) {} })
                            Divider()
                            SettingRow("Show dock labels", trailing = { SettingSwitch(false) {} })
                        }
                        SettingsGroup("Home screen") {
                            SettingRow("Page indicators", trailing = { SettingSwitch(true) {} })
                            Divider()
                            SettingRow("Lock home screen layout", "Blocks dragging and removing items",
                                trailing = { SettingSwitch(false) {} })
                            Divider()
                            SettingRow("Default page", "Page 1 of 3")
                        }
                    }
                }
            }
        }
        shot("02-home-settings.png")
    }

    @Test
    fun settings_light_appearance() {
        compose.setContent {
            OneHomeTheme(ThemeMode.LIGHT) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    androidx.compose.foundation.layout.Column {
                        SettingsGroup("Theme") {
                            SegmentedOptions(
                                options = listOf(ThemeMode.SYSTEM, ThemeMode.LIGHT, ThemeMode.DARK),
                                selected = ThemeMode.LIGHT,
                                label = { it.name.lowercase().replaceFirstChar { c -> c.uppercase() } },
                                onSelect = {}
                            )
                        }
                        SettingsGroup("Icons") {
                            StepperRow("Icon size", 56, 40..80, " dp") {}
                            Divider()
                            SettingRow("Icon shape", "squircle")
                            Divider()
                            SettingRow("Icon pack", "None")
                        }
                        SettingsGroup("Wallpaper") {
                            SettingRow("Blur wallpaper", trailing = { SettingSwitch(true) {} })
                            Divider()
                            SettingRow("Dim", "12%")
                        }
                    }
                }
            }
        }
        shot("03-appearance-light.png")
    }

    @Test
    fun drawer() {
        compose.setContent {
            OneHomeTheme(ThemeMode.DARK) {
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    AppDrawer(
                        apps = sampleApps,
                        settings = Settings(),
                        badges = mapOf("com.example.app1" to 3, "com.example.app7" to 1),
                        icons = icons,
                        onLaunch = {},
                        onAppMenu = {},
                        onOpenSearch = {},
                        recent = sampleApps.take(4),
                        suggested = sampleApps.drop(4).take(4)
                    )
                }
            }
        }
        shot("04-app-drawer.png")
    }

    @Test
    fun finder_empty() {
        compose.setContent {
            OneHomeTheme(ThemeMode.DARK) {
                Box(Modifier.fillMaxSize()) {
                    FinderOverlay(
                        apps = sampleApps,
                        settings = Settings(),
                        icons = icons,
                        recent = listOf("camera", "maps"),
                        onSearch = {},
                        onLaunch = {},
                        onDismiss = {}
                    )
                }
            }
        }
        shot("05-finder.png")
    }

    @Test
    fun folder() {
        val folder = HomeItem.folder(
            "Tools",
            listOf(
                FolderApp("com.example.app3", "com.example.app3.Main", 0, "Gallery"),
                FolderApp("com.example.app4", "com.example.app4.Main", 0, "Settings"),
                FolderApp("com.example.app13", "com.example.app13.Main", 0, "Calculator"),
                FolderApp("com.example.app15", "com.example.app15.Main", 0, "Weather")
            ),
            com.tsuki.onehome.core.Cell(0, 0)
        )
        compose.setContent {
            OneHomeTheme(ThemeMode.DARK) {
                Box(Modifier.fillMaxSize()) {
                    FolderOverlay(
                        item = folder,
                        settings = Settings(),
                        icons = icons,
                        allApps = sampleApps,
                        onLaunch = {},
                        onRemoveApp = {},
                        onAddApp = {},
                        onRename = {},
                        onColor = {},
                        onDismiss = {}
                    )
                }
            }
        }
        shot("06-folder.png")
    }

    // ---- Arabic (Egypt), RTL ----
    // The same composables, resolved through values-ar, with the layout direction
    // flipped by the locale. This is the language the launcher will actually be used in.

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp-xxhdpi")
    fun arabic_settings_main() {
        compose.setContent {
            OneHomeTheme(ThemeMode.DARK) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    androidx.compose.foundation.layout.Column {
                        LargeTitle(com.tsuki.onehome.core.L.s(com.tsuki.onehome.R.string.settings_title), com.tsuki.onehome.core.L.s(com.tsuki.onehome.R.string.app_name))
                        SettingsGroup {
                            SettingRow(com.tsuki.onehome.core.L.s(com.tsuki.onehome.R.string.home_screen), com.tsuki.onehome.core.L.s(com.tsuki.onehome.R.string.home_screen_sub))
                            Divider()
                            SettingRow(com.tsuki.onehome.core.L.s(com.tsuki.onehome.R.string.apps_screen), com.tsuki.onehome.core.L.s(com.tsuki.onehome.R.string.apps_screen_sub))
                            Divider()
                            SettingRow(com.tsuki.onehome.core.L.s(com.tsuki.onehome.R.string.folders), com.tsuki.onehome.core.L.s(com.tsuki.onehome.R.string.folders_sub))
                        }
                        SettingsGroup {
                            SettingRow(com.tsuki.onehome.core.L.s(com.tsuki.onehome.R.string.appearance), com.tsuki.onehome.core.L.s(com.tsuki.onehome.R.string.follow_system))
                            Divider()
                            SettingRow(com.tsuki.onehome.core.L.s(com.tsuki.onehome.R.string.wallpaper), com.tsuki.onehome.core.L.s(com.tsuki.onehome.R.string.wallpaper_sub))
                            Divider()
                            SettingRow(com.tsuki.onehome.core.L.s(com.tsuki.onehome.R.string.gestures), com.tsuki.onehome.core.L.s(com.tsuki.onehome.R.string.gestures_sub))
                        }
                    }
                }
            }
        }
        shot("07-ar-settings.png")
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp-xxhdpi")
    fun arabic_home_settings() {
        compose.setContent {
            OneHomeTheme(ThemeMode.DARK) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    androidx.compose.foundation.layout.Column {
                        SettingsGroup(com.tsuki.onehome.core.L.s(com.tsuki.onehome.R.string.layout)) {
                            StepperRow(com.tsuki.onehome.core.L.s(com.tsuki.onehome.R.string.grid_columns), 4, 3..6) {}
                            Divider()
                            StepperRow(com.tsuki.onehome.core.L.s(com.tsuki.onehome.R.string.grid_rows), 6, 4..8) {}
                        }
                        SettingsGroup(com.tsuki.onehome.core.L.s(com.tsuki.onehome.R.string.icons_labels)) {
                            StepperRow(com.tsuki.onehome.core.L.s(com.tsuki.onehome.R.string.icon_size), 56, 40..80, " dp") {}
                            Divider()
                            SettingRow(com.tsuki.onehome.core.L.s(com.tsuki.onehome.R.string.show_app_labels), trailing = { SettingSwitch(true) {} })
                            Divider()
                            SettingRow(com.tsuki.onehome.core.L.s(com.tsuki.onehome.R.string.lock_layout), com.tsuki.onehome.core.L.s(com.tsuki.onehome.R.string.lock_layout_sub),
                                trailing = { SettingSwitch(false) {} })
                        }
                    }
                }
            }
        }
        shot("08-ar-home-settings.png")
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp-xxhdpi")
    fun arabic_drawer() {
        compose.setContent {
            OneHomeTheme(ThemeMode.DARK) {
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    AppDrawer(
                        apps = sampleApps,
                        settings = Settings(),
                        badges = mapOf("com.example.app1" to 3),
                        icons = icons,
                        onLaunch = {},
                        onAppMenu = {},
                        onOpenSearch = {},
                        recent = sampleApps.take(4),
                        suggested = sampleApps.drop(4).take(4)
                    )
                }
            }
        }
        shot("09-ar-drawer.png")
    }
}
