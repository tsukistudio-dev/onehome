package com.tsuki.onehome.ui

import com.tsuki.onehome.R

import com.tsuki.onehome.core.L

import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.tsuki.onehome.OneHomeApp
import com.tsuki.onehome.admin.LockHelper
import com.tsuki.onehome.core.AppEntry
import com.tsuki.onehome.core.Cell
import com.tsuki.onehome.core.DoubleTapAction
import com.tsuki.onehome.core.FolderApp
import com.tsuki.onehome.core.HomeItem
import com.tsuki.onehome.core.ItemType
import com.tsuki.onehome.core.RecentSearchStore
import com.tsuki.onehome.core.WidgetHostController
import com.tsuki.onehome.service.ShadeService
import com.tsuki.onehome.ui.common.ActionSheet
import com.tsuki.onehome.ui.common.MenuAction
import com.tsuki.onehome.ui.drawer.AppDrawer
import com.tsuki.onehome.ui.folder.FolderOverlay
import com.tsuki.onehome.ui.home.WorkspaceView
import com.tsuki.onehome.ui.search.FinderOverlay
import com.tsuki.onehome.ui.theme.OneHomeTheme
import com.tsuki.onehome.ui.widget.WidgetPickerOverlay
import java.io.File
import kotlin.math.ceil

/**
 * The HOME activity. Owns the workspace view, the widget host lifecycle and every
 * overlay. Nothing here simulates the platform: the widget host is real, apps
 * come from LauncherApps, and gestures that need a system grant ask for it.
 */
class LauncherActivity : ComponentActivity() {

    private val app by lazy { OneHomeApp.of(this) }
    private var workspaceView: WorkspaceView? = null
    private var cellHeightPx = 0

    private var drawerOpen by mutableStateOf(false)
    private var searchOpen by mutableStateOf(false)
    private var editing by mutableStateOf(false)
    private var folderId by mutableStateOf<String?>(null)
    private var menuItemId by mutableStateOf<String?>(null)
    private var drawerMenuKey by mutableStateOf<String?>(null)
    private var shortcutsFor by mutableStateOf<HomeItem?>(null)
    private var widgetPickerOpen by mutableStateOf(false)
    private var resizeTarget by mutableStateOf<HomeItem?>(null)
    private var recentSearches by mutableStateOf<List<String>>(emptyList())

    private var pendingWidgetId = -1
    private var pendingProvider: ComponentName? = null
    private var iconTargetKey: String? = null

    private lateinit var recentStore: RecentSearchStore

    private val bindLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val id = pendingWidgetId
        if (res.resultCode == RESULT_OK && id >= 0) {
            afterBind(id)
        } else {
            if (id >= 0) app.widgets.deleteId(id)
            pendingWidgetId = -1
            pendingProvider = null
        }
    }

    private val configureLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val id = pendingWidgetId
        if (id >= 0) placeWidget(id)
        pendingWidgetId = -1
        pendingProvider = null
    }

    private val iconPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val key = iconTargetKey
        if (uri != null && key != null) saveCustomIcon(uri, key)
        iconTargetKey = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        recentStore = RecentSearchStore(this)
        recentSearches = recentStore.list()

        window.setBackgroundDrawable(ColorDrawable(AndroidColor.TRANSPARENT))
        window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 29) window.isStatusBarContrastEnforced = false

        setContent { LauncherRoot() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        drawerOpen = false
        searchOpen = false
        editing = false
        folderId = null
        menuItemId = null
    }

    override fun onStart() {
        super.onStart()
        app.widgets.startListening()
    }

    override fun onStop() {
        super.onStop()
        app.widgets.stopListening()
    }

    override fun onResume() {
        super.onResume()
        val existing = app.appRepo.existingKeys()
        if (existing.isNotEmpty()) app.workspace.pruneMissing(existing)
        val widgetIds = app.workspace.state.value.pages
            .flatMap { p -> p.items.filter { it.isWidget }.map { it.appWidgetId } }
        val orphans = app.widgets.orphaned(widgetIds)
        if (orphans.isNotEmpty()) {
            orphans.forEach { app.widgets.deleteId(it) }
            app.workspace.update { ws ->
                ws.copy(pages = ws.pages.map { p ->
                    p.copy(items = p.items.filterNot { it.isWidget && it.appWidgetId in orphans })
                })
            }
        }
    }

    // ------------------------------------------------------------------ wiring

    private fun wireWorkspace(v: WorkspaceView) {
        v.setProviders(
            icons = { item, px -> app.icons.iconFor(item, px) },
            widgets = { item -> app.widgets.createView(item.appWidgetId) },
            badges = { pkg -> app.appRepo.badges.value[pkg] ?: 0 }
        )
        v.onLaunchItem = { item -> launchItem(item) }
        v.onOpenFolder = { item -> folderId = item.id }
        v.onItemMenu = { item -> menuItemId = item.id }
        v.onEditModeChanged = { editing = it }
        v.onPageChanged = { page -> app.workspace.setCurrentPage(page) }
        v.onEmptyTap = { }
        v.onDoubleTap = { handleDoubleTap() }
        v.onSwipeUp = { if (app.settings.get().gestureSwipeUpDrawer) drawerOpen = true }
        v.onSwipeDown = {
            val s = app.settings.get()
            when {
                s.gestureSwipeDownNotifications -> if (!ShadeService.expandShade()) ShadeService.openSettings(this)
                s.gestureSwipeDownSearch -> searchOpen = true
            }
        }
        v.onPinchIn = { if (app.settings.get().gesturePinchToEdit) v.setEditMode(true) }
        v.onDropCell = { item, page, cell -> dropOnCell(item, page, cell) }
        v.onDropDock = { item, slot -> app.workspace.moveToDock(item.id, slot) }
        v.onDropRemove = { item -> removeItem(item) }
        v.onResizeItem = { item, x, y, spanX, spanY -> resizeItemTo(v, item, x, y, spanX, spanY) }
    }

    /** Commit a corner-handle resize: clamp to the provider's max size, validate, then re-measure the widget. */
    private fun resizeItemTo(v: WorkspaceView, item: HomeItem, x: Int, y: Int, spanX: Int, spanY: Int) {
        val s = app.settings.get()
        val density = resources.displayMetrics.density
        val widthPx = if (v.width > 0) v.width else resources.displayMetrics.widthPixels
        val cellW = (widthPx / s.homeColumns).coerceAtLeast(1)
        val cellH = if (cellHeightPx > 0) cellHeightPx else cellW
        var w = spanX
        var h = spanY
        if (Build.VERSION.SDK_INT >= 31) {
            app.widgets.providerInfo(item.appWidgetId)?.let { info ->
                if (info.maxResizeWidth > 0) {
                    w = w.coerceAtMost(ceil(info.maxResizeWidth * density / cellW).toInt().coerceAtLeast(1))
                }
                if (info.maxResizeHeight > 0) {
                    h = h.coerceAtMost(ceil(info.maxResizeHeight * density / cellH).toInt().coerceAtLeast(1))
                }
            }
        }
        if (app.workspace.tryResizeWidget(item.id, x, y, w, h, s.homeColumns, s.homeRows)) {
            app.widgets.updateOptions(item.appWidgetId, cellW, cellH, cellW * w, cellH * h)
        } else {
            v.invalidate()
        }
    }

    private fun handleDoubleTap() {
        when (app.settings.get().gestureDoubleTapAction) {
            DoubleTapAction.LOCK ->
                if (LockHelper.isActive(this)) LockHelper.lockNow(this) else LockHelper.requestActivation(this)
            DoubleTapAction.SEARCH -> searchOpen = true
            DoubleTapAction.DRAWER -> drawerOpen = true
            DoubleTapAction.NOTIFICATIONS -> if (!ShadeService.expandShade()) ShadeService.openSettings(this)
            DoubleTapAction.NONE -> Unit
        }
    }

    private fun launchItem(item: HomeItem) {
        when (item.type) {
            ItemType.APP -> {
                val entry = app.appRepo.entryFor(item.pkg, item.cls, item.userSerial)
                    ?: AppEntry(item.pkg, item.cls, item.userSerial, item.label)
                app.appRepo.launch(entry)
            }
            ItemType.SHORTCUT -> {
                app.appRepo.entryFor(item.pkg, item.cls, item.userSerial)?.let {
                    app.appRepo.launchShortcut(it, item.shortcutId)
                }
            }
            ItemType.FOLDER -> folderId = item.id
            else -> Unit
        }
    }

    private fun removeItem(item: HomeItem) {
        if (item.isWidget && item.appWidgetId >= 0) app.widgets.deleteId(item.appWidgetId)
        app.workspace.removeItem(item.id)
    }

    /** Drop on a cell: onto an app makes a folder, otherwise move or swap. */
    private fun dropOnCell(item: HomeItem, page: Int, cell: Cell) {
        val ws = app.workspace.state.value
        val target = ws.pages.getOrNull(page)?.items?.firstOrNull { other ->
            other.id != item.id && other.cell.covers().any { it in cell.covers() }
        }
        val bothApps = target != null && !item.isWidget &&
            (target.type == ItemType.APP || target.type == ItemType.SHORTCUT) &&
            (item.type == ItemType.APP || item.type == ItemType.SHORTCUT)
        if (bothApps && target != null) {
            val apps = listOf(
                FolderApp(item.pkg, item.cls, item.userSerial, item.label),
                FolderApp(target.pkg, target.cls, target.userSerial, target.label)
            )
            app.workspace.removeItems(setOf(item.id, target.id))
            app.workspace.createFolder(page, target.cell, apps, name = "Folder")
        } else {
            app.workspace.moveItem(item.id, page, cell)
        }
    }

    // ------------------------------------------------------------- widget flow

    private fun startWidgetAdd(info: AppWidgetProviderInfo) {
        widgetPickerOpen = false
        val id = app.widgets.allocateId()
        pendingWidgetId = id
        pendingProvider = info.provider
        if (app.widgets.bindDirect(id, info.provider)) afterBind(id)
        else bindLauncher.launch(app.widgets.bindApprovalIntent(id, info.provider))
    }

    private fun afterBind(id: Int) {
        val configure = app.widgets.configureIntent(id)
        if (configure != null) configureLauncher.launch(configure) else placeWidget(id)
    }

    private fun placeWidget(id: Int) {
        val info = app.widgets.providerInfo(id)
        if (info == null) {
            app.widgets.deleteId(id)
            return
        }
        val grid = app.settings.get().homeGrid
        val density = resources.displayMetrics.density
        val v = workspaceView
        val widthPx = if (v != null && v.width > 0) v.width else resources.displayMetrics.widthPixels
        val cellW = (widthPx / grid.columns).coerceAtLeast(1)
        val cellH = if (cellHeightPx > 0) cellHeightPx else cellW
        val spanX = ceil(info.minWidth * density / cellW).toInt().coerceIn(1, grid.columns)
        val spanY = ceil(info.minHeight * density / cellH).toInt().coerceIn(1, grid.rows)
        val item = HomeItem.widget(
            appWidgetId = id,
            provider = info.provider.flattenToString(),
            cell = Cell.EMPTY,
            spanX = spanX,
            spanY = spanY,
            minSpanX = 1,
            minSpanY = 1,
            resizeMode = info.resizeMode
        )
        val page = app.workspace.state.value.currentPage
        val placed = app.workspace.addToPage(page, item, grid)
        if (placed == null) app.widgets.deleteId(id)
        else app.widgets.updateOptions(id, cellW, cellH, cellW * spanX, cellH * spanY)
    }

    private fun saveCustomIcon(uri: Uri, appKey: String) {
        runCatching {
            val dir = File(filesDir, "custom_icons").apply { mkdirs() }
            val out = File(dir, "icon_${appKey.hashCode()}.png")
            val bmp = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: return
            out.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            app.settings.set { s -> s.copy(customIcons = s.customIcons + (appKey to out.absolutePath)) }
            app.icons.invalidate()
            workspaceView?.render(app.workspace.state.value, app.settings.get())
        }
    }

    private fun openSettings(section: String?) {
        startActivity(Intent(this, SettingsActivity::class.java).apply {
            section?.let { putExtra(SettingsActivity.EXTRA_SECTION, it) }
        })
    }

    // ------------------------------------------------------------------ compose

    @Composable
    private fun LauncherRoot() {
        val settings by app.settings.state.collectAsState()
        val workspace by app.workspace.state.collectAsState()
        val apps by app.appRepo.apps.collectAsState()
        val badges by app.appRepo.badges.collectAsState()

        // A fresh install has no layout at all; seed it once the app list is in.
        LaunchedEffect(apps.isNotEmpty()) {
            if (apps.isNotEmpty()) app.workspace.seedIfEmpty(apps, settings.homeGrid, 4)
        }

        OneHomeTheme(settings.themeMode) {
            BackHandler(enabled = true) {
                when {
                    searchOpen -> searchOpen = false
                    folderId != null -> folderId = null
                    menuItemId != null -> menuItemId = null
                    widgetPickerOpen -> widgetPickerOpen = false
                    drawerOpen -> drawerOpen = false
                    editing -> workspaceView?.setEditMode(false)
                    workspace.currentPage != workspace.defaultPage ->
                        workspaceView?.goToPage(workspace.defaultPage)
                    else -> moveTaskToBack(true)
                }
            }

            Box(Modifier.fillMaxSize()) {
                WallpaperLayer(settings)

                AndroidView(
                    factory = { ctx ->
                        WorkspaceView(ctx).also {
                            workspaceView = it
                            wireWorkspace(it)
                        }
                    },
                    modifier = Modifier.fillMaxSize().systemBarsPadding(),
                    update = { v ->
                        if (cellHeightPx == 0 && v.height > 0) {
                            val grid = settings.homeGrid
                            val d = resources.displayMetrics.density
                            val dockRow = ((settings.iconSizeDp + 22) * d).toInt()
                            val indicator = (18 * d).toInt()
                            cellHeightPx = ((v.height - dockRow - indicator) / grid.rows).coerceAtLeast(1)
                        }
                        v.render(workspace, settings)
                    }
                )

                // Tap target for the app drawer. One UI opens the drawer with a
                // swipe up; a gesture-only launcher leaves a new user with no way
                // in, so the same action also has a visible handle.
                if (!editing && !drawerOpen && !searchOpen && folderId == null) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                        Box(
                            Modifier
                                // clears the dock row and the page indicator
                                .padding(bottom = 112.dp)
                                .clip(RoundedCornerShape(50))
                                .background(Color(0x2EFFFFFF))
                                .clickable { drawerOpen = true }
                                .padding(horizontal = 22.dp, vertical = 6.dp)
                        ) {
                            Text(
                                L.s(R.string.apps),
                                color = Color(0xFFEDEDF0),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }

                if (editing) {
                    EditToolbar(
                        onWallpaper = { openSettings("wallpaper") },
                        onWidgets = { widgetPickerOpen = true },
                        onSettings = { openSettings(null) },
                        onAddPage = { app.workspace.addPage() },
                        onRemovePage = { app.workspace.removePage(workspace.currentPage) },
                        onDone = { workspaceView?.setEditMode(false) }
                    )
                }

                AnimatedVisibility(
                    visible = drawerOpen,
                    enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                    exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
                ) {
                    AppDrawer(
                        apps = app.appRepo.visibleApps(settings.hiddenApps, settings.sortMode),
                        settings = settings,
                        badges = badges,
                        icons = app.icons,
                        onLaunch = { entry -> drawerOpen = false; app.appRepo.launch(entry) },
                        onAppMenu = { entry -> drawerMenuKey = entry.key },
                        onOpenSearch = { searchOpen = true },
                        recent = if (settings.showRecentApps) {
                            app.appRepo.entriesForPackages(
                                app.usage.recentPackages(5), settings.hiddenApps
                            )
                        } else emptyList(),
                        suggested = if (settings.showSuggestions) {
                            app.appRepo.entriesForPackages(
                                app.usage.suggestedPackages(app.usage.recentPackages(5), 5),
                                settings.hiddenApps
                            )
                        } else emptyList()
                    )
                }

                if (searchOpen) {
                    FinderOverlay(
                        apps = apps,
                        settings = settings,
                        icons = app.icons,
                        recent = recentSearches,
                        onSearch = { q ->
                            recentStore.add(q)
                            recentSearches = recentStore.list()
                        },
                        onLaunch = { entry -> searchOpen = false; app.appRepo.launch(entry) },
                        onDismiss = { searchOpen = false }
                    )
                }

                folderId?.let { id ->
                    val folder = workspace.itemById(id)
                    if (folder != null && folder.isFolder) {
                        FolderOverlay(
                            item = folder,
                            settings = settings,
                            icons = app.icons,
                            allApps = apps,
                            onLaunch = { fa ->
                                app.appRepo.entryFor(fa.pkg, fa.cls, fa.userSerial)?.let {
                                    folderId = null
                                    app.appRepo.launch(it)
                                }
                            },
                            onRemoveApp = { key -> app.workspace.removeAppFromFolder(folder.id, key) },
                            onAddApp = { fa -> app.workspace.addAppToFolder(folder.id, fa) },
                            onRename = { name -> app.workspace.renameFolder(folder.id, name) },
                            onColor = { c -> app.workspace.setFolderColor(folder.id, c) },
                            onDismiss = { folderId = null }
                        )
                    }
                }

                if (widgetPickerOpen) {
                    WidgetPickerOverlay(
                        providers = app.widgets.installedProviders(),
                        labelOf = { info -> app.widgets.labelOf(info) },
                        onPick = { info -> startWidgetAdd(info) },
                        onDismiss = { widgetPickerOpen = false }
                    )
                }

                menuItemId?.let { id ->
                    val item = workspace.itemById(id)
                    if (item != null) {
                        ItemContextSheet(
                            item = item,
                            onDismiss = { menuItemId = null },
                            onLaunch = { menuItemId = null; launchItem(item) },
                            onAppInfo = {
                                menuItemId = null
                                app.appRepo.entryFor(item.pkg, item.cls, item.userSerial)?.let { app.appRepo.appInfo(it) }
                            },
                            onUninstall = {
                                menuItemId = null
                                app.appRepo.entryFor(item.pkg, item.cls, item.userSerial)?.let { app.appRepo.uninstall(it) }
                            },
                            onRemove = { menuItemId = null; removeItem(item) },
                            onEditIcon = { menuItemId = null; iconTargetKey = item.appKey; iconPicker.launch("image/*") },
                            onResetIcon = {
                                menuItemId = null
                                app.settings.set { s -> s.copy(customIcons = s.customIcons - item.appKey) }
                                app.icons.invalidate()
                            },
                            onShortcuts = { menuItemId = null; shortcutsFor = item },
                            onResize = { menuItemId = null; resizeTarget = item },
                            onRenameFolder = { name -> app.workspace.renameFolder(item.id, name) }
                        )
                    }
                }

                shortcutsFor?.let { item ->
                    val entry = app.appRepo.entryFor(item.pkg, item.cls, item.userSerial)
                    val list = if (entry != null) app.appRepo.shortcutsFor(entry) else emptyList()
                    ActionSheet(
                        title = if (list.isEmpty()) L.s(R.string.no_shortcuts) else L.s(R.string.shortcuts),
                        actions = list.map { si ->
                            MenuAction(si.shortLabel?.toString() ?: si.id) {
                                shortcutsFor = null
                                if (entry != null) app.appRepo.launchShortcut(entry, si.id)
                            }
                        } + MenuAction(L.s(R.string.cancel)) { shortcutsFor = null },
                        onDismiss = { shortcutsFor = null }
                    )
                }

                drawerMenuKey?.let { key ->
                    val entry = app.appRepo.entryFor(key)
                    if (entry != null) {
                        ActionSheet(
                            title = entry.label,
                            actions = listOf(
                                MenuAction(L.s(R.string.add_to_home)) {
                                    drawerMenuKey = null
                                    val item = entry.toItem()
                                    val page = app.workspace.state.value.currentPage
                                    val grid = app.settings.get().homeGrid
                                    if (app.workspace.addToPage(page, item, grid) == null) {
                                        app.workspace.addPage()
                                        app.workspace.addToPage(page + 1, item, grid)
                                    }
                                },
                                MenuAction(L.s(R.string.app_info)) { drawerMenuKey = null; app.appRepo.appInfo(entry) },
                                MenuAction(L.s(R.string.hide_app)) {
                                    drawerMenuKey = null
                                    app.settings.set { s -> s.copy(hiddenApps = s.hiddenApps + entry.key) }
                                },
                                MenuAction(L.s(R.string.uninstall), destructive = true) {
                                    drawerMenuKey = null
                                    app.appRepo.uninstall(entry)
                                },
                                MenuAction(L.s(R.string.cancel)) { drawerMenuKey = null }
                            ),
                            onDismiss = { drawerMenuKey = null }
                        )
                    }
                }

                resizeTarget?.let { item ->
                    ResizeDialog(
                        item = item,
                        columns = settings.homeColumns,
                        rows = settings.homeRows,
                        onApply = { w, h ->
                            app.workspace.updateWidgetSpan(item.id, w, h)
                            resizeTarget = null
                        },
                        onDismiss = { resizeTarget = null }
                    )
                }
            }
        }
    }
}
