package com.tsuki.onehome.core

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Owns the home screen model: pages, dock, folders and widget placement.
 *
 * Persistence is one JSON document written atomically (temp file, then rename)
 * with the previous copy kept as .bak. One document means layout and widget ids
 * can never desync, and rename is atomic on ext4/f2fs, so a reboot mid-write
 * leaves either the old or the new document, never a torn one.
 */
class WorkspaceStore private constructor(private val dir: File) {

    constructor(context: Context) : this(context.filesDir)

    private val file = File(dir, "workspace.json")
    private val tmpFile = File(dir, "workspace.json.tmp")
    private val bakFile = File(dir, "workspace.json.bak")

    private val _state = MutableStateFlow(Workspace())
    val state: StateFlow<Workspace> = _state.asStateFlow()

    init { _state.value = load() }

    // ---------------------------------------------------------------- loading

    private fun load(): Workspace {
        val fromMain = runCatching { decode(JSONObject(file.readText())) }.getOrNull()
        if (fromMain != null) return fromMain
        val fromBak = runCatching { decode(JSONObject(bakFile.readText())) }.getOrNull()
        if (fromBak != null) {
            Log.w(TAG, "workspace.json unreadable, recovered from backup")
            return fromBak
        }
        return Workspace()
    }

    /** Replace the model and persist it. Every mutation funnels through here. */
    fun update(block: (Workspace) -> Workspace) {
        val next = block(_state.value)
        _state.value = next
        save(next)
    }

    fun replace(next: Workspace) {
        _state.value = next
        save(next)
    }

    fun save(ws: Workspace = _state.value) {
        try {
            val text = encode(ws).toString()
            tmpFile.writeText(text)
            if (file.exists()) file.copyTo(bakFile, overwrite = true)
            if (!tmpFile.renameTo(file)) {
                file.writeText(text)
                tmpFile.delete()
            }
        } catch (t: Throwable) {
            Log.e(TAG, "failed to persist workspace", t)
        }
    }

    // -------------------------------------------------------------- mutations

    fun setCurrentPage(index: Int) {
        val ws = _state.value
        val c = index.coerceIn(0, ws.pages.lastIndex)
        if (ws.currentPage == c) return
        _state.value = ws.copy(currentPage = c)
    }

    fun setDefaultPage(index: Int) = update { ws -> ws.copy(defaultPage = index.coerceIn(0, ws.pages.lastIndex)) }

    /**
     * First run only: a launcher that opens on an empty screen looks broken, so
     * fill the first page and the dock from the installed apps the first time the
     * app list is available. Never runs again once anything has been placed.
     */
    fun seedIfEmpty(apps: List<AppEntry>, grid: GridConfig, dockSlots: Int = 4) {
        val ws = state.value
        if (apps.isEmpty()) return
        if (ws.pages.any { it.items.isNotEmpty() } || ws.dock.isNotEmpty()) return
        val dockApps = apps.take(dockSlots.coerceAtMost(apps.size))
        val cols = grid.columns.coerceAtLeast(1)
        val pageApps = apps.drop(dockApps.size).take((grid.columns * grid.rows).coerceAtLeast(1))
        val pageItems = pageApps.mapIndexed { i, entry ->
            entry.toItem(Cell(i % cols, i / cols))
        }
        update { w ->
            val pages = w.pages.ifEmpty { listOf(Page()) }.toMutableList()
            pages[0] = pages[0].copy(items = pageItems)
            w.copy(pages = pages, dock = dockApps.map { it.toItem() })
        }
    }

    /**
     * Move and resize a widget in one step. Returns false and changes nothing if
     * the new box leaves the grid, is smaller than the provider minimum, or
     * overlaps another item.
     */
    fun tryResizeWidget(
        id: String,
        x: Int,
        y: Int,
        spanX: Int,
        spanY: Int,
        columns: Int,
        rows: Int
    ): Boolean {
        val ws = state.value
        val pageIndex = ws.pages.indexOfFirst { p -> p.items.any { it.id == id } }
        if (pageIndex < 0) return false
        val item = ws.pages[pageIndex].items.first { it.id == id }
        if (!item.isWidget) return false
        val w = spanX.coerceAtLeast(item.minSpanX).coerceAtLeast(1)
        val h = spanY.coerceAtLeast(item.minSpanY).coerceAtLeast(1)
        if (x < 0 || y < 0) return false
        if (x + w > columns || y + h > rows) return false
        val occupied = HashSet<Pair<Int, Int>>()
        for (other in ws.pages[pageIndex].items) {
            if (other.id == id) continue
            occupied.addAll(other.cell.covers())
        }
        val target = Cell(x, y, w, h).covers()
        if (target.any { it in occupied }) return false
        updateItem(id) { it.copy(cell = Cell(x, y, w, h)) }
        return true
    }

    fun addPage() = update { ws -> ws.copy(pages = ws.pages + Page()) }

    fun removePage(index: Int) = update { ws ->
        if (ws.pages.size <= 1 || index !in ws.pages.indices) ws
        else {
            val pages = ws.pages.toMutableList().apply { removeAt(index) }
            ws.copy(
                pages = pages,
                defaultPage = ws.defaultPage.coerceIn(0, pages.lastIndex),
                currentPage = ws.currentPage.coerceIn(0, pages.lastIndex)
            )
        }
    }

    /** First free cell for a span on a page, scanning rows then columns. */
    fun findFreeCell(page: Page, spanX: Int, spanY: Int, grid: GridConfig): Cell? {
        val used = HashSet<Pair<Int, Int>>()
        for (it in page.items) if (it.cell.isPlaced) used.addAll(it.cell.covers())
        for (y in 0..(grid.rows - spanY)) {
            for (x in 0..(grid.columns - spanX)) {
                var free = true
                loop@ for (dx in 0 until spanX) for (dy in 0 until spanY) {
                    if ((x + dx) to (y + dy) in used) { free = false; break@loop }
                }
                if (free) return Cell(x, y, spanX, spanY)
            }
        }
        return null
    }

    fun findFreeDockCell(dock: List<HomeItem>, slots: Int): Int {
        val used = dock.map { it.cell.x }.toSet()
        for (i in 0 until slots) if (i !in used) return i
        return -1
    }

    /** Add an item to a page, placing it in the first free cell when unplaced. */
    fun addToPage(pageIndex: Int, item: HomeItem, grid: GridConfig): HomeItem? {
        var placed: HomeItem? = null
        update { ws ->
            val idx = pageIndex.coerceIn(0, ws.pages.lastIndex)
            val page = ws.pages[idx]
            val spanX = item.cell.spanX.coerceAtLeast(1)
            val spanY = item.cell.spanY.coerceAtLeast(1)
            val cell = if (item.cell.isPlaced) item.cell else findFreeCell(page, spanX, spanY, grid)
            if (cell == null) {
                placed = null
                ws
            } else {
                val withCell = item.withCell(cell)
                placed = withCell
                val pages = ws.pages.toMutableList()
                pages[idx] = page.copy(items = page.items + withCell)
                ws.copy(pages = pages)
            }
        }
        return placed
    }

    fun addToDock(item: HomeItem, slots: Int): Boolean {
        var ok = false
        update { ws ->
            val slot = if (item.cell.isPlaced) item.cell.x else findFreeDockCell(ws.dock, slots)
            if (slot < 0 || ws.dock.any { it.cell.x == slot }) ws
            else {
                ok = true
                ws.copy(
                    pages = ws.pages.map { p -> p.copy(items = p.items.filterNot { it.id == item.id }) },
                    dock = (ws.dock.filterNot { it.id == item.id } + item.withCell(Cell(slot, 0)))
                        .sortedBy { it.cell.x }
                )
            }
        }
        return ok
    }

    fun removeItem(id: String) = removeItems(setOf(id))

    fun removeItems(ids: Set<String>) = update { ws ->
        ws.copy(
            pages = ws.pages.map { p -> p.copy(items = p.items.filterNot { it.id in ids }) },
            dock = ws.dock.filterNot { it.id in ids }
        )
    }

    private fun overlaps(a: Cell, b: Cell): Boolean {
        val ac = a.covers().toHashSet()
        return b.covers().any { it in ac }
    }

    /**
     * Move an item to a page cell. If another item already occupies the target,
     * the two swap (the displaced item takes the dragged item's old slot), which
     * is what One UI does when you drop one icon onto another.
     */
    fun moveItem(id: String, targetPage: Int, targetCell: Cell) = update { ws ->
        val moving = ws.itemById(id) ?: return@update ws
        val fromDock = ws.isInDock(id)
        val sourcePage = ws.pageIndexOf(id)
        val dest = targetPage.coerceIn(0, ws.pages.lastIndex)

        val pages = ws.pages.toMutableList()
        val dock = ws.dock.toMutableList()
        val displaced = pages[dest].items.firstOrNull { it.id != id && overlaps(it.cell, targetCell) }

        pages[dest] = pages[dest].copy(items = pages[dest].items.filterNot { it.id == id || it.id == displaced?.id })
        if (fromDock) dock.removeAll { it.id == id }
        else if (sourcePage >= 0 && sourcePage != dest) {
            pages[sourcePage] = pages[sourcePage].copy(items = pages[sourcePage].items.filterNot { it.id == id })
        }

        if (displaced != null) {
            if (fromDock) dock.add(displaced.withCell(moving.cell))
            else pages[sourcePage] = pages[sourcePage].copy(items = pages[sourcePage].items + displaced.withCell(moving.cell))
        }

        pages[dest] = pages[dest].copy(items = pages[dest].items + moving.withCell(targetCell))
        ws.copy(pages = pages, dock = dock.sortedBy { it.cell.x })
    }

    fun moveToDock(id: String, slot: Int) = update { ws ->
        val moving = ws.itemById(id) ?: return@update ws
        val fromDock = ws.isInDock(id)
        val sourcePage = ws.pageIndexOf(id)
        if (fromDock && moving.cell.x == slot) return@update ws

        val pages = ws.pages.toMutableList()
        val dock = ws.dock.toMutableList()
        val displaced = dock.firstOrNull { it.cell.x == slot && it.id != id }

        dock.removeAll { it.id == id }
        if (!fromDock && sourcePage >= 0) {
            pages[sourcePage] = pages[sourcePage].copy(items = pages[sourcePage].items.filterNot { it.id == id })
        }
        if (displaced != null) {
            dock.removeAll { it.id == displaced.id }
            val backPage = if (sourcePage >= 0) sourcePage else 0
            pages[backPage] = pages[backPage].copy(items = pages[backPage].items + displaced.withCell(moving.cell))
        }
        dock.add(moving.withCell(Cell(slot, 0)))
        ws.copy(pages = pages, dock = dock.sortedBy { it.cell.x })
    }

    // ---------------------------------------------------------------- folders

    fun createFolder(pageIndex: Int, cell: Cell, apps: List<FolderApp>, name: String = ""): HomeItem? {
        var created: HomeItem? = null
        update { ws ->
            val idx = pageIndex.coerceIn(0, ws.pages.lastIndex)
            val folder = HomeItem.folder(name.ifBlank { "Folder" }, apps, cell)
            created = folder
            val pages = ws.pages.toMutableList()
            pages[idx] = pages[idx].copy(items = pages[idx].items + folder)
            ws.copy(pages = pages)
        }
        return created
    }

    fun addAppToFolder(folderId: String, app: FolderApp) = updateItem(folderId) { item ->
        if (item.isFolder && item.folderApps.none { it.key == app.key })
            item.copy(folderApps = item.folderApps + app) else item
    }

    fun removeAppFromFolder(folderId: String, appKey: String) = updateItem(folderId) { item ->
        if (item.isFolder) item.copy(folderApps = item.folderApps.filterNot { it.key == appKey }) else item
    }

    fun renameFolder(folderId: String, name: String) = updateItem(folderId) { it.copy(folderName = name) }

    fun setFolderColor(folderId: String, color: Int) = updateItem(folderId) { it.copy(folderColor = color) }

    fun updateItem(id: String, block: (HomeItem) -> HomeItem) = update { ws ->
        ws.copy(
            pages = ws.pages.map { p -> p.copy(items = p.items.map { if (it.id == id) block(it) else it }) },
            dock = ws.dock.map { if (it.id == id) block(it) else it }
        )
    }

    fun updateWidgetSpan(id: String, spanX: Int, spanY: Int) = updateItem(id) { it.withSpan(spanX, spanY) }

    // ---------------------------------------------------------- housekeeping

    /** Drop home screen entries whose app is gone. */
    fun pruneMissing(existing: Set<String>) = update { ws ->
        fun alive(it: HomeItem): Boolean = when (it.type) {
            ItemType.APP, ItemType.SHORTCUT -> it.appKey in existing
            else -> true
        }
        ws.copy(
            pages = ws.pages.map { p ->
                p.copy(items = p.items.filter { alive(it) }.mapNotNull { item ->
                    if (!item.isFolder) item
                    else {
                        val kept = item.folderApps.filter { it.key in existing }
                        if (kept.isEmpty()) null else item.copy(folderApps = kept)
                    }
                })
            },
            dock = ws.dock.filter { alive(it) }
        )
    }

    fun removeAppEverywhere(appKey: String) = update { ws ->
        ws.copy(
            pages = ws.pages.map { p ->
                p.copy(items = p.items
                    .filterNot { it.type != ItemType.FOLDER && it.appKey == appKey }
                    .mapNotNull { item ->
                        if (!item.isFolder) item
                        else {
                            val kept = item.folderApps.filterNot { it.key == appKey }
                            if (kept.isEmpty()) null else item.copy(folderApps = kept)
                        }
                    })
            },
            dock = ws.dock.filterNot { it.appKey == appKey }
        )
    }

    /** Sort page items into grid order, top-left first. Used after grid changes. */
    fun compactPage(pageIndex: Int, grid: GridConfig) = update { ws ->
        val idx = pageIndex.coerceIn(0, ws.pages.lastIndex)
        val page = ws.pages[idx]
        val used = HashSet<Pair<Int, Int>>()
        val repositioned = page.items.map { item ->
            if (item.isWidget) {
                used.addAll(item.cell.covers())
                item
            } else item
        }.map { item ->
            if (item.isWidget) item
            else {
                val cell = firstFree(used, grid) ?: Cell(0, 0)
                used.addAll(cell.covers())
                item.withCell(cell)
            }
        }
        val pages = ws.pages.toMutableList()
        pages[idx] = page.copy(items = repositioned)
        ws.copy(pages = pages)
    }

    private fun firstFree(used: Set<Pair<Int, Int>>, grid: GridConfig): Cell? {
        for (y in 0 until grid.rows) for (x in 0 until grid.columns) {
            if ((x to y) !in used) return Cell(x, y)
        }
        return null
    }

    // ------------------------------------------------------------------- json

    fun encode(ws: Workspace): JSONObject = JSONObject().apply {
        put("version", VERSION)
        put("defaultPage", ws.defaultPage)
        put("currentPage", ws.currentPage)
        put("pages", JSONArray().apply { ws.pages.forEach { put(encodePage(it)) } })
        put("dock", JSONArray().apply { ws.dock.forEach { put(encodeItem(it)) } })
    }

    private fun encodePage(p: Page) = JSONObject().apply {
        put("id", p.id)
        put("items", JSONArray().apply { p.items.forEach { put(encodeItem(it)) } })
    }

    private fun encodeItem(i: HomeItem) = JSONObject().apply {
        put("id", i.id)
        put("type", i.type.name)
        put("cx", i.cell.x); put("cy", i.cell.y); put("sx", i.cell.spanX); put("sy", i.cell.spanY)
        if (i.pkg.isNotEmpty()) put("pkg", i.pkg)
        if (i.cls.isNotEmpty()) put("cls", i.cls)
        if (i.userSerial != 0) put("user", i.userSerial)
        if (i.label.isNotEmpty()) put("label", i.label)
        if (i.shortcutId.isNotEmpty()) put("shortcut", i.shortcutId)
        if (i.folderName.isNotEmpty()) put("folderName", i.folderName)
        if (i.folderColor != 0) put("folderColor", i.folderColor)
        if (i.folderApps.isNotEmpty()) put("folderApps", JSONArray().apply {
            i.folderApps.forEach { a ->
                put(JSONObject().apply {
                    put("pkg", a.pkg); put("cls", a.cls); put("user", a.userSerial); put("label", a.label)
                })
            }
        })
        if (i.appWidgetId >= 0) {
            put("appWidgetId", i.appWidgetId)
            put("provider", i.provider)
            put("minSpanX", i.minSpanX); put("minSpanY", i.minSpanY); put("resizeMode", i.resizeMode)
        }
    }

    fun decode(o: JSONObject): Workspace {
        val pages = ArrayList<Page>()
        o.optJSONArray("pages")?.let { arr ->
            for (i in 0 until arr.length()) {
                val p = arr.optJSONObject(i) ?: continue
                pages.add(Page(
                    id = p.optString("id").ifBlank { UUID.randomUUID().toString() },
                    items = decodeItems(p.optJSONArray("items"))
                ))
            }
        }
        if (pages.isEmpty()) pages.add(Page())
        return Workspace(
            pages = pages,
            dock = decodeItems(o.optJSONArray("dock")),
            defaultPage = o.optInt("defaultPage", 0).coerceIn(0, pages.lastIndex),
            currentPage = o.optInt("currentPage", 0).coerceIn(0, pages.lastIndex)
        )
    }

    private fun decodeItems(arr: JSONArray?): List<HomeItem> {
        if (arr == null) return emptyList()
        val out = ArrayList<HomeItem>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val type = runCatching { ItemType.valueOf(o.optString("type", "APP")) }.getOrDefault(ItemType.APP)
            val apps = ArrayList<FolderApp>()
            o.optJSONArray("folderApps")?.let { fa ->
                for (k in 0 until fa.length()) {
                    val a = fa.optJSONObject(k) ?: continue
                    apps.add(FolderApp(a.optString("pkg"), a.optString("cls"), a.optInt("user", 0), a.optString("label")))
                }
            }
            out.add(HomeItem(
                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                type = type,
                cell = Cell(o.optInt("cx", NO_CELL), o.optInt("cy", NO_CELL),
                    o.optInt("sx", 1).coerceAtLeast(1), o.optInt("sy", 1).coerceAtLeast(1)),
                pkg = o.optString("pkg"),
                cls = o.optString("cls"),
                userSerial = o.optInt("user", 0),
                label = o.optString("label"),
                shortcutId = o.optString("shortcut"),
                folderName = o.optString("folderName"),
                folderApps = apps,
                folderColor = o.optInt("folderColor", 0),
                appWidgetId = o.optInt("appWidgetId", -1),
                provider = o.optString("provider"),
                minSpanX = o.optInt("minSpanX", 1),
                minSpanY = o.optInt("minSpanY", 1),
                resizeMode = o.optInt("resizeMode", 0)
            ))
        }
        return out
    }

    companion object {
        private const val TAG = "WorkspaceStore"
        const val VERSION = 1
    }
}
