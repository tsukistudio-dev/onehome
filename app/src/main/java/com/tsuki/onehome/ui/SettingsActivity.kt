package com.tsuki.onehome.ui

import com.tsuki.onehome.R

import com.tsuki.onehome.core.L

import android.app.WallpaperManager
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tsuki.onehome.OneHomeApp
import com.tsuki.onehome.admin.LockHelper
import com.tsuki.onehome.core.BackupManager
import com.tsuki.onehome.core.DoubleTapAction
import com.tsuki.onehome.core.FolderStyle
import com.tsuki.onehome.core.HomeRotation
import com.tsuki.onehome.core.IconPack
import com.tsuki.onehome.core.IconShape
import com.tsuki.onehome.core.SortMode
import com.tsuki.onehome.core.ThemeMode
import com.tsuki.onehome.core.WallpaperTools
import com.tsuki.onehome.core.Workspace
import com.tsuki.onehome.service.BadgeListener
import com.tsuki.onehome.service.ShadeService
import com.tsuki.onehome.ui.common.Divider
import com.tsuki.onehome.ui.common.LargeTitle
import com.tsuki.onehome.ui.common.OneUiTopBar
import com.tsuki.onehome.ui.common.SegmentedOptions
import com.tsuki.onehome.ui.common.SettingRow
import com.tsuki.onehome.ui.common.SettingSwitch
import com.tsuki.onehome.ui.common.SettingsGroup
import com.tsuki.onehome.ui.common.StepperRow
import com.tsuki.onehome.ui.theme.OneHomeTheme
import java.io.File

/**
 * Every switch here is wired to the launcher: nothing is decorative. Screens
 * mirror Samsung's grouping with an extra Diagnostics screen that reports the
 * real state of each system grant the launcher depends on.
 */
class SettingsActivity : ComponentActivity() {

    private val app by lazy { OneHomeApp.of(this) }
    private var pendingWallpaperTarget = WallpaperManager.FLAG_SYSTEM
    private var message by mutableStateOf<String?>(null)

    private val wallpaperPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) applyWallpaper(uri, pendingWallpaperTarget)
    }
    private val exportPicker =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri != null) {
                val ok = BackupManager.export(this, app.workspace, app.settings, uri)
                message = if (ok) L.s(R.string.config_exported) else L.s(R.string.export_failed)
            }
        }
    private val importPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val ok = BackupManager.import(this, app.workspace, app.settings, uri)
            message = if (ok) L.s(R.string.config_restored) else L.s(R.string.file_unreadable)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings by app.settings.state.collectAsState()
            OneHomeTheme(settings.themeMode) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .systemBarsPadding()
                ) {
                    SettingsRoot(initial = intent.getStringExtra(EXTRA_SECTION))
                }
                message?.let { msg ->
                    AlertDialog(
                        onDismissRequest = { message = null },
                        title = { Text(L.s(R.string.app_name)) },
                        text = { Text(msg) },
                        confirmButton = { TextButton(onClick = { message = null }) { Text(L.s(R.string.ok)) } }
                    )
                }
            }
        }
    }

    private fun applyWallpaper(uri: Uri, flags: Int) {
        val bmp = WallpaperTools.loadCropped(this, uri) ?: return
        WallpaperTools.apply(this, bmp, flags)
        val out = File(filesDir, "wallpaper.jpg")
        runCatching { out.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) } }
        app.settings.set { s -> s.copy(wallpaperPath = out.absolutePath) }
        message = when (flags) {
            WallpaperManager.FLAG_LOCK -> L.s(R.string.wallpaper_lock_set)
            WallpaperManager.FLAG_SYSTEM -> L.s(R.string.wallpaper_home_set)
            else -> L.s(R.string.wallpaper_both_set)
        }
    }

    @Composable
    private fun SettingsRoot(initial: String?) {
        var screen by remember {
            mutableStateOf(
                when (initial) {
                    "wallpaper" -> Screen.Wallpaper
                    "gestures" -> Screen.Gestures
                    "appearance" -> Screen.Appearance
                    "home" -> Screen.Home
                    "apps" -> Screen.Apps
                    "backup" -> Screen.Backup
                    "about" -> Screen.About
                    "diagnostics" -> Screen.Diagnostics
                    else -> Screen.Main
                }
            )
        }
        BackHandler(enabled = screen != Screen.Main) { screen = Screen.Main }
        when (screen) {
            Screen.Main -> MainScreen(onOpen = { screen = it })
            Screen.Home -> HomeScreen { screen = Screen.Main }
            Screen.Apps -> AppsScreen(onBack = { screen = Screen.Main }, onHidden = { screen = Screen.Hidden })
            Screen.Folders -> FoldersScreen { screen = Screen.Main }
            Screen.Appearance -> AppearanceScreen(
                onBack = { screen = Screen.Main },
                onWallpaper = { screen = Screen.Wallpaper },
                onIconPacks = { screen = Screen.IconPacks }
            )
            Screen.Gestures -> GesturesScreen { screen = Screen.Main }
            Screen.Wallpaper -> WallpaperScreen { screen = Screen.Main }
            Screen.IconPacks -> IconPacksScreen { screen = Screen.Main }
            Screen.Hidden -> HiddenAppsScreen { screen = Screen.Main }
            Screen.Backup -> BackupScreen { screen = Screen.Main }
            Screen.About -> AboutScreen { screen = Screen.Main }
            Screen.Diagnostics -> DiagnosticsScreen { screen = Screen.Main }
        }
    }

    @Composable
    private fun MainScreen(onOpen: (Screen) -> Unit) {
        val settings by app.settings.state.collectAsState()
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            LargeTitle(L.s(R.string.settings_title), L.s(R.string.app_name))
            SettingsGroup {
                SettingRow(L.s(R.string.home_screen), L.s(R.string.home_screen_sub), onClick = { onOpen(Screen.Home) })
                Divider()
                SettingRow(L.s(R.string.apps_screen), L.s(R.string.apps_screen_sub), onClick = { onOpen(Screen.Apps) })
                Divider()
                SettingRow(L.s(R.string.folders), L.s(R.string.folders_sub), onClick = { onOpen(Screen.Folders) })
            }
            SettingsGroup {
                SettingRow(L.s(R.string.appearance), themeLabel(settings.themeMode), onClick = { onOpen(Screen.Appearance) })
                Divider()
                SettingRow(L.s(R.string.wallpaper), L.s(R.string.wallpaper_sub), onClick = { onOpen(Screen.Wallpaper) })
                Divider()
                SettingRow(L.s(R.string.gestures), L.s(R.string.gestures_sub), onClick = { onOpen(Screen.Gestures) })
            }
            SettingsGroup {
                SettingRow(L.s(R.string.backup_restore), L.s(R.string.backup_sub), onClick = { onOpen(Screen.Backup) })
                Divider()
                SettingRow(L.s(R.string.diagnostics), L.s(R.string.diagnostics_sub), onClick = { onOpen(Screen.Diagnostics) })
                Divider()
                SettingRow(L.s(R.string.about), L.s(R.string.about_sub), onClick = { onOpen(Screen.About) })
            }
            Spacer(Modifier.height(30.dp))
        }
    }

    @Composable
    private fun HomeScreen(onBack: () -> Unit) {
        val settings by app.settings.state.collectAsState()
        val workspace by app.workspace.state.collectAsState()
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            OneUiTopBar(L.s(R.string.home_screen), onBack)
            SettingsGroup(L.s(R.string.layout)) {
                StepperRow(L.s(R.string.grid_columns), settings.homeColumns, 3..6) { v ->
                    app.settings.set { it.copy(homeColumns = v) }
                }
                Divider()
                StepperRow(L.s(R.string.grid_rows), settings.homeRows, 4..8) { v ->
                    app.settings.set { it.copy(homeRows = v) }
                }
                Divider()
                SettingRow(
                    L.s(R.string.home_rotation),
                    rotationLabel(settings.homeRotation),
                    onClick = {
                        val next = when (settings.homeRotation) {
                            HomeRotation.AUTO -> HomeRotation.PORTRAIT
                            HomeRotation.PORTRAIT -> HomeRotation.LANDSCAPE
                            HomeRotation.LANDSCAPE -> HomeRotation.AUTO
                        }
                        app.settings.set { it.copy(homeRotation = next) }
                    }
                )
            }
            SettingsGroup(L.s(R.string.icons_labels)) {
                StepperRow(L.s(R.string.icon_size), settings.iconSizeDp, 40..80, " dp") { v ->
                    app.settings.set { it.copy(iconSizeDp = v) }
                }
                Divider()
                StepperRow(L.s(R.string.label_size), settings.labelSizeSp, 9..16, " sp") { v ->
                    app.settings.set { it.copy(labelSizeSp = v) }
                }
                Divider()
                SettingRow(L.s(R.string.show_app_labels), trailing = {
                    SettingSwitch(settings.showLabels) { v -> app.settings.set { it.copy(showLabels = v) } }
                })
                Divider()
                SettingRow(L.s(R.string.show_dock_labels), trailing = {
                    SettingSwitch(settings.showDockLabels) { v -> app.settings.set { it.copy(showDockLabels = v) } }
                })
            }
            SettingsGroup(L.s(R.string.home_screen)) {
                SettingRow(L.s(R.string.page_indicators), trailing = {
                    SettingSwitch(settings.showPageIndicators) { v ->
                        app.settings.set { it.copy(showPageIndicators = v) }
                    }
                })
                Divider()
                SettingRow(L.s(R.string.lock_layout), L.s(R.string.lock_layout_sub), trailing = {
                    SettingSwitch(settings.lockLayout) { v -> app.settings.set { it.copy(lockLayout = v) } }
                })
                Divider()
                SettingRow(L.s(R.string.notification_dots), trailing = {
                    SettingSwitch(settings.showBadges) { v -> app.settings.set { it.copy(showBadges = v) } }
                })
                Divider()
                SettingRow(
                    L.s(R.string.default_page),
                    L.f(R.string.page_x_of_y, workspace.defaultPage + 1, workspace.pageCount),
                    onClick = {
                        val ws = app.workspace.state.value
                        app.workspace.setDefaultPage((ws.defaultPage + 1) % ws.pageCount)
                    }
                )
            }
            Spacer(Modifier.height(30.dp))
        }
    }

    @Composable
    private fun AppsScreen(onBack: () -> Unit, onHidden: () -> Unit) {
        val settings by app.settings.state.collectAsState()
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            OneUiTopBar(L.s(R.string.apps_screen), onBack)
            SettingsGroup(L.s(R.string.layout)) {
                StepperRow(L.s(R.string.grid_columns), settings.drawerColumns, 3..6) { v ->
                    app.settings.set { it.copy(drawerColumns = v) }
                }
                Divider()
                StepperRow(L.s(R.string.grid_rows), settings.drawerRows, 4..8) { v ->
                    app.settings.set { it.copy(drawerRows = v) }
                }
            }
            SettingsGroup(L.s(R.string.sorting)) {
                SegmentedOptions(
                    options = listOf(SortMode.ALPHABETICAL, SortMode.CUSTOM),
                    selected = settings.sortMode,
                    label = { if (it == SortMode.ALPHABETICAL) L.s(R.string.alphabetical) else L.s(R.string.as_installed) },
                    onSelect = { v -> app.settings.set { it.copy(sortMode = v) } }
                )
                Divider()
                SettingRow(L.s(R.string.hidden_apps), L.f(R.string.n_hidden, settings.hiddenApps.size), onClick = onHidden)
            }
            SettingsGroup(L.s(R.string.drawer)) {
                SettingRow(L.s(R.string.opaque_bg), L.s(R.string.covers_wallpaper), trailing = {
                    SettingSwitch(settings.drawerOpaque) { v -> app.settings.set { it.copy(drawerOpaque = v) } }
                })
                Divider()
                SettingRow(L.s(R.string.recent_apps), L.s(R.string.needs_usage_access), trailing = {
                    SettingSwitch(settings.showRecentApps) { v ->
                        app.settings.set { it.copy(showRecentApps = v) }
                    }
                })
                Divider()
                SettingRow(L.s(R.string.app_suggestions), trailing = {
                    SettingSwitch(settings.showSuggestions) { v ->
                        app.settings.set { it.copy(showSuggestions = v) }
                    }
                })
            }
            Spacer(Modifier.height(30.dp))
        }
    }

    @Composable
    private fun FoldersScreen(onBack: () -> Unit) {
        val settings by app.settings.state.collectAsState()
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            OneUiTopBar(L.s(R.string.folders), onBack)
            SettingsGroup(L.s(R.string.layout)) {
                StepperRow(L.s(R.string.folder_grid_columns), settings.folderColumns, 2..5) { v ->
                    app.settings.set { it.copy(folderColumns = v) }
                }
            }
            SettingsGroup(L.s(R.string.appearance)) {
                SegmentedOptions(
                    options = listOf(FolderStyle.LIGHT_BLUR, FolderStyle.DARK_BLUR, FolderStyle.SOLID),
                    selected = settings.folderStyle,
                    label = {
                        when (it) {
                            FolderStyle.LIGHT_BLUR -> L.s(R.string.light)
                            FolderStyle.DARK_BLUR -> L.s(R.string.dark)
                            else -> L.s(R.string.solid)
                        }
                    },
                    onSelect = { v -> app.settings.set { it.copy(folderStyle = v) } }
                )
                Divider()
                SettingRow(L.s(R.string.folder_name_row), L.s(R.string.folder_rename_hint))
            }
            Spacer(Modifier.height(30.dp))
        }
    }

    @Composable
    private fun AppearanceScreen(onBack: () -> Unit, onWallpaper: () -> Unit, onIconPacks: () -> Unit) {
        val settings by app.settings.state.collectAsState()
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            OneUiTopBar(L.s(R.string.appearance), onBack)
            SettingsGroup(L.s(R.string.theme)) {
                SegmentedOptions(
                    options = listOf(ThemeMode.SYSTEM, ThemeMode.LIGHT, ThemeMode.DARK),
                    selected = settings.themeMode,
                    label = {
                        when (it) {
                            ThemeMode.SYSTEM -> L.s(R.string.system_theme)
                            ThemeMode.LIGHT -> L.s(R.string.light)
                            ThemeMode.DARK -> L.s(R.string.dark)
                        }
                    },
                    onSelect = { v -> app.settings.set { it.copy(themeMode = v) } }
                )
            }
            SettingsGroup(L.s(R.string.icons)) {
                StepperRow(L.s(R.string.icon_size), settings.iconSizeDp, 40..80, " dp") { v ->
                    app.settings.set { it.copy(iconSizeDp = v) }
                }
                Divider()
                SettingRow(
                    L.s(R.string.icon_shape),
                    iconShapeLabel(settings.iconShape),
                    onClick = {
                        val shapes = IconShape.values()
                        val next = shapes[(settings.iconShape.ordinal + 1) % shapes.size]
                        app.settings.set { it.copy(iconShape = next) }
                        app.icons.invalidate()
                    }
                )
                Divider()
                SettingRow(
                    L.s(R.string.icon_pack),
                    if (settings.iconPack.isBlank()) L.s(R.string.none) else settings.iconPack,
                    onClick = onIconPacks
                )
            }
            SettingsGroup(L.s(R.string.wallpaper)) {
                SettingRow(L.s(R.string.wallpaper), L.s(R.string.wallpaper_sub), onClick = onWallpaper)
                Divider()
                SettingRow(L.s(R.string.blur_wallpaper), trailing = {
                    SettingSwitch(settings.blurWallpaper) { v -> app.settings.set { it.copy(blurWallpaper = v) } }
                })
                Divider()
                SettingRow(L.s(R.string.dim), "${(settings.wallpaperDim * 100).toInt()}%", trailing = {
                    Slider(
                        value = settings.wallpaperDim,
                        onValueChange = { v -> app.settings.set { it.copy(wallpaperDim = v) } },
                        valueRange = 0f..0.6f,
                        modifier = Modifier.size(width = 140.dp, height = 32.dp)
                    )
                })
            }
            Spacer(Modifier.height(30.dp))
        }
    }

    @Composable
    private fun GesturesScreen(onBack: () -> Unit) {
        val settings by app.settings.state.collectAsState()
        val shadeOn = ShadeService.isRunning()
        val adminOn = LockHelper.isActive(this)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            OneUiTopBar(L.s(R.string.gestures), onBack)
            SettingsGroup(L.s(R.string.swipe)) {
                SettingRow(L.s(R.string.swipe_up_apps), trailing = {
                    SettingSwitch(settings.gestureSwipeUpDrawer) { v ->
                        app.settings.set { it.copy(gestureSwipeUpDrawer = v) }
                    }
                })
                Divider()
                SettingRow(L.s(R.string.swipe_down_search), trailing = {
                    SettingSwitch(settings.gestureSwipeDownSearch) { v ->
                        app.settings.set { it.copy(gestureSwipeDownSearch = v) }
                    }
                })
                Divider()
                SettingRow(
                    L.s(R.string.swipe_down_notif),
                    if (shadeOn) L.s(R.string.accessibility_on) else L.s(R.string.needs_accessibility),
                    trailing = {
                        SettingSwitch(settings.gestureSwipeDownNotifications) { v ->
                            app.settings.set { it.copy(gestureSwipeDownNotifications = v) }
                            if (v && !ShadeService.isRunning()) ShadeService.openSettings(this@SettingsActivity)
                        }
                    }
                )
            }
            SettingsGroup(L.s(R.string.double_tap)) {
                SegmentedOptions(
                    options = listOf(
                        DoubleTapAction.LOCK, DoubleTapAction.SEARCH,
                        DoubleTapAction.DRAWER, DoubleTapAction.NONE
                    ),
                    selected = settings.gestureDoubleTapAction,
                    label = {
                        when (it) {
                            DoubleTapAction.LOCK -> L.s(R.string.lock)
                            DoubleTapAction.SEARCH -> L.s(R.string.search)
                            DoubleTapAction.DRAWER -> L.s(R.string.apps)
                            else -> L.s(R.string.off)
                        }
                    },
                    onSelect = { v ->
                        app.settings.set { it.copy(gestureDoubleTapAction = v) }
                        if (v == DoubleTapAction.LOCK && !LockHelper.isActive(this@SettingsActivity)) {
                            LockHelper.requestActivation(this@SettingsActivity)
                        }
                    }
                )
                Divider()
                SettingRow(
                    L.s(R.string.lock_grant),
                    if (adminOn) L.s(R.string.device_admin_active) else L.s(R.string.needs_device_admin),
                    onClick = { if (!adminOn) LockHelper.requestActivation(this@SettingsActivity) }
                )
            }
            SettingsGroup(L.s(R.string.other)) {
                SettingRow(L.s(R.string.pinch_edit), trailing = {
                    SettingSwitch(settings.gesturePinchToEdit) { v ->
                        app.settings.set { it.copy(gesturePinchToEdit = v) }
                    }
                })
                Divider()
                SettingRow(L.s(R.string.long_press_menu), L.s(R.string.long_press_icon_hint))
                Divider()
                SettingRow(L.s(R.string.back_default_page), L.s(R.string.always_on))
            }
            Spacer(Modifier.height(30.dp))
        }
    }

    @Composable
    private fun WallpaperScreen(onBack: () -> Unit) {
        val settings by app.settings.state.collectAsState()
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            OneUiTopBar(L.s(R.string.wallpaper), onBack)
            SettingsGroup(L.s(R.string.pick_image)) {
                SettingRow(L.s(R.string.home_screen), onClick = {
                    pendingWallpaperTarget = WallpaperManager.FLAG_SYSTEM
                    wallpaperPicker.launch("image/*")
                })
                Divider()
                SettingRow(L.s(R.string.lock_screen), L.s(R.string.where_android_allows), onClick = {
                    pendingWallpaperTarget = WallpaperManager.FLAG_LOCK
                    wallpaperPicker.launch("image/*")
                })
                Divider()
                SettingRow(L.s(R.string.both_screens), onClick = {
                    pendingWallpaperTarget = WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK
                    wallpaperPicker.launch("image/*")
                })
            }
            SettingsGroup(L.s(R.string.live_wallpaper)) {
                SettingRow(
                    L.s(R.string.open_live_picker),
                    L.s(R.string.live_picker_hint),
                    onClick = { WallpaperTools.openLiveWallpaperChooser(this@SettingsActivity) }
                )
            }
            SettingsGroup(L.s(R.string.home_screen)) {
                SettingRow(L.s(R.string.blur_wallpaper), trailing = {
                    SettingSwitch(settings.blurWallpaper) { v -> app.settings.set { it.copy(blurWallpaper = v) } }
                })
                Divider()
                SettingRow(L.s(R.string.dim), "${(settings.wallpaperDim * 100).toInt()}%", trailing = {
                    Slider(
                        value = settings.wallpaperDim,
                        onValueChange = { v -> app.settings.set { it.copy(wallpaperDim = v) } },
                        valueRange = 0f..0.6f,
                        modifier = Modifier.size(width = 140.dp, height = 32.dp)
                    )
                })
                if (settings.wallpaperPath.isNotBlank()) {
                    Divider()
                    SettingRow(L.s(R.string.clear_custom_wallpaper), L.s(R.string.falls_back), onClick = {
                        app.settings.set { it.copy(wallpaperPath = "") }
                    })
                }
            }
            Spacer(Modifier.height(30.dp))
        }
    }

    @Composable
    private fun IconPacksScreen(onBack: () -> Unit) {
        val settings by app.settings.state.collectAsState()
        val packs = remember { IconPack.availablePacks(this) }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            OneUiTopBar(L.s(R.string.icon_packs), onBack)
            SettingsGroup(L.s(R.string.installed_packs)) {
                SettingRow(
                    L.s(R.string.system_icons),
                    if (settings.iconPack.isBlank()) L.s(R.string.selected) else L.s(R.string.tap_to_use),
                    onClick = {
                        app.settings.set { it.copy(iconPack = "") }
                        app.icons.invalidate()
                    }
                )
                packs.forEach { (pkg, label) ->
                    Divider()
                    SettingRow(
                        label,
                        if (settings.iconPack == pkg) L.s(R.string.selected) else pkg,
                        onClick = {
                            app.settings.set { it.copy(iconPack = pkg) }
                            app.icons.invalidate()
                        }
                    )
                }
                if (packs.isEmpty()) {
                    Divider()
                    SettingRow(L.s(R.string.no_packs), L.s(R.string.install_adw))
                }
            }
            Spacer(Modifier.height(30.dp))
        }
    }

    @Composable
    private fun HiddenAppsScreen(onBack: () -> Unit) {
        val settings by app.settings.state.collectAsState()
        val apps by app.appRepo.apps.collectAsState()
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            OneUiTopBar(L.s(R.string.hidden_apps), onBack)
            SettingsGroup(L.f(R.string.n_hidden, settings.hiddenApps.size)) {
                apps.forEach { entry ->
                    val hidden = entry.key in settings.hiddenApps
                    SettingRow(
                        entry.label,
                        if (hidden) L.s(R.string.hidden) else entry.pkg,
                        trailing = {
                            SettingSwitch(hidden) { v ->
                                app.settings.set { s ->
                                    s.copy(hiddenApps = if (v) s.hiddenApps + entry.key else s.hiddenApps - entry.key)
                                }
                            }
                        }
                    )
                    Divider()
                }
            }
            Spacer(Modifier.height(30.dp))
        }
    }

    @Composable
    private fun BackupScreen(onBack: () -> Unit) {
        var confirmReset by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            OneUiTopBar(L.s(R.string.backup_restore), onBack)
            SettingsGroup(L.s(R.string.configuration)) {
                SettingRow(L.s(R.string.export_config), L.s(R.string.export_config_sub), onClick = {
                    exportPicker.launch("onehome-backup.json")
                })
                Divider()
                SettingRow(L.s(R.string.import_config), L.s(R.string.import_config_sub), onClick = {
                    importPicker.launch(arrayOf("application/json", "text/plain", "*/*"))
                })
            }
            SettingsGroup(L.s(R.string.reset)) {
                SettingRow(L.s(R.string.restore_defaults), L.s(R.string.restore_defaults_sub), onClick = {
                    confirmReset = true
                })
            }
            SettingsGroup(L.s(R.string.automatic)) {
                SettingRow(L.s(R.string.saved_automatically), L.s(R.string.saved_auto_sub))
            }
            Spacer(Modifier.height(30.dp))
        }
        if (confirmReset) {
            AlertDialog(
                onDismissRequest = { confirmReset = false },
                title = { Text(L.s(R.string.restore_defaults_q)) },
                text = { Text(L.s(R.string.restore_defaults_body)) },
                confirmButton = {
                    TextButton(onClick = {
                        app.workspace.replace(Workspace())
                        app.settings.resetToDefaults()
                        app.icons.invalidate()
                        confirmReset = false
                        message = L.s(R.string.defaults_restored)
                    }) { Text(L.s(R.string.restore)) }
                },
                dismissButton = { TextButton(onClick = { confirmReset = false }) { Text(L.s(R.string.cancel)) } }
            )
        }
    }

    @Composable
    private fun AboutScreen(onBack: () -> Unit) {
        val version = remember {
            runCatching {
                packageManager.getPackageInfo(packageName, 0).versionName
            }.getOrNull() ?: "1.0"
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            OneUiTopBar(L.s(R.string.about), onBack)
            SettingsGroup(L.s(R.string.app_name)) {
                SettingRow(L.s(R.string.version), version)
                Divider()
                SettingRow(L.s(R.string.package_label), packageName)
                Divider()
                SettingRow(L.s(R.string.android), "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            }
            SettingsGroup(L.s(R.string.privacy)) {
                SettingRow(L.s(R.string.no_network),
                    L.s(R.string.no_network_sub))
                Divider()
                SettingRow(L.s(R.string.local_data_only),
                    L.s(R.string.local_data_sub))
            }
            SettingsGroup("Permissions") {
                SettingRow(L.s(R.string.notifications_access), L.s(R.string.optional_icon_dots))
                Divider()
                SettingRow(L.s(R.string.accessibility), L.s(R.string.optional_shade))
                Divider()
                SettingRow(L.s(R.string.device_admin), L.s(R.string.optional_lock))
                Divider()
                SettingRow(L.s(R.string.usage_access), L.s(R.string.optional_recent))
            }
            Spacer(Modifier.height(30.dp))
        }
    }

    @Composable
    private fun DiagnosticsScreen(onBack: () -> Unit) {
        val settings by app.settings.state.collectAsState()
        val workspace by app.workspace.state.collectAsState()
        val apps by app.appRepo.apps.collectAsState()
        val isHome = remember {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            packageManager.resolveActivity(intent, 0)?.activityInfo?.packageName == packageName
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            OneUiTopBar(L.s(R.string.diagnostics), onBack)
            SettingsGroup(L.s(R.string.launcher_role)) {
                CheckRow(L.s(R.string.default_home_app), isHome, L.s(R.string.set_in_settings))
                Divider()
                CheckRow(L.s(R.string.live_capable), true, L.s(R.string.live_picker_system))
            }
            SettingsGroup(L.s(R.string.optional_grants)) {
                CheckRow(L.s(R.string.notification_access), BadgeListener.hasAccess(this@SettingsActivity), L.s(R.string.for_icon_dots))
                Divider()
                CheckRow(L.s(R.string.accessibility_service), ShadeService.isRunning(), L.s(R.string.for_shade))
                Divider()
                CheckRow(L.s(R.string.device_admin), LockHelper.isActive(this@SettingsActivity), L.s(R.string.for_lock))
                Divider()
                CheckRow(L.s(R.string.usage_access), app.usage.hasAccess(), L.s(R.string.for_recent))
            }
            SettingsGroup(L.s(R.string.inventory)) {
                SettingRow(L.s(R.string.installed_apps_found), "${apps.size}")
                Divider()
                SettingRow(L.s(R.string.widget_providers), "${app.widgets.installedProviders().size}")
                Divider()
                SettingRow(L.s(R.string.home_pages), "${workspace.pageCount}")
                Divider()
                SettingRow(L.s(R.string.dock_items), "${workspace.dock.size}")
                Divider()
                SettingRow(L.s(R.string.widgets_on_screen), "${workspace.pages.sumOf { p -> p.items.count { it.isWidget } }}")
                Divider()
                SettingRow(L.s(R.string.layout_file), layoutFileStatus())
                Divider()
                SettingRow(
                    L.s(R.string.grid),
                    "${settings.homeColumns}x${settings.homeRows} home, " +
                        "${settings.drawerColumns}x${settings.drawerRows} apps"
                )
            }
            Spacer(Modifier.height(30.dp))
        }
    }

    private fun layoutFileStatus(): String {
        val f = File(filesDir, "workspace.json")
        return if (f.exists()) L.f(R.string.n_bytes, f.length()) else L.s(R.string.not_written_yet)
    }

    @Composable
    private fun CheckRow(label: String, ok: Boolean, hint: String) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(if (ok) Color(0xFF30D158) else Color(0xFFFF9F0A))
            )
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                Text(
                    hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                if (ok) L.s(R.string.on) else L.s(R.string.off),
                color = if (ok) Color(0xFF30D158) else MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp
            )
        }
    }

    private fun themeLabel(mode: ThemeMode) = when (mode) {
        ThemeMode.SYSTEM -> L.s(R.string.follow_system)
        ThemeMode.LIGHT -> L.s(R.string.light)
        ThemeMode.DARK -> L.s(R.string.dark)
    }

    companion object {
        const val EXTRA_SECTION = "section"
    }
}

private enum class Screen {
    Main, Home, Apps, Folders, Appearance, Gestures, Wallpaper, IconPacks, Hidden, Backup, About, Diagnostics
}

/** Enum values rendered through resources so they follow the UI language. */
private fun rotationLabel(r: HomeRotation): String = when (r) {
    HomeRotation.AUTO -> L.s(R.string.rotation_auto)
    HomeRotation.PORTRAIT -> L.s(R.string.rotation_portrait)
    HomeRotation.LANDSCAPE -> L.s(R.string.rotation_landscape)
}

private fun iconShapeLabel(shape: IconShape): String = when (shape) {
    IconShape.SYSTEM -> L.s(R.string.shape_system)
    IconShape.SQUIRCLE -> L.s(R.string.shape_squircle)
    IconShape.CIRCLE -> L.s(R.string.shape_circle)
    IconShape.ROUNDED_SQUARE -> L.s(R.string.shape_rounded_square)
    IconShape.SQUARE -> L.s(R.string.shape_square)
    IconShape.TEARDROP -> L.s(R.string.shape_teardrop)
}
