package com.tsuki.onehome.core

import java.util.UUID

enum class ItemType { APP, FOLDER, WIDGET, SHORTCUT }

const val NO_CELL = -1

/** Grid position of a workspace item. spanX/spanY are >= 1 for widgets. */
data class Cell(val x: Int, val y: Int, val spanX: Int = 1, val spanY: Int = 1) {
    val isPlaced: Boolean get() = x >= 0 && y >= 0
    fun covers(): List<Pair<Int, Int>> {
        val out = ArrayList<Pair<Int, Int>>(spanX * spanY)
        for (dx in 0 until spanX) for (dy in 0 until spanY) out.add((x + dx) to (y + dy))
        return out
    }
    companion object { val EMPTY = Cell(NO_CELL, NO_CELL) }
}

/** One app inside a folder. Kept flat so it survives package updates. */
data class FolderApp(
    val pkg: String,
    val cls: String,
    val userSerial: Int = 0,
    val label: String = ""
) {
    val key: String get() = "$pkg/$cls/$userSerial"
    companion object {
        fun of(item: HomeItem) = FolderApp(item.pkg, item.cls, item.userSerial, item.label)
    }
}

/**
 * A single thing on the home screen or dock: an app, a folder, a widget or a
 * pinned app shortcut. One flat type keeps persistence and drag logic simple;
 * fields that do not apply to a type stay at their defaults.
 */
data class HomeItem(
    val id: String = UUID.randomUUID().toString(),
    val type: ItemType,
    val cell: Cell = Cell.EMPTY,
    val pkg: String = "",
    val cls: String = "",
    val userSerial: Int = 0,
    val label: String = "",
    val shortcutId: String = "",
    val folderName: String = "",
    val folderApps: List<FolderApp> = emptyList(),
    val folderColor: Int = 0,
    val appWidgetId: Int = -1,
    val provider: String = "",
    val minSpanX: Int = 1,
    val minSpanY: Int = 1,
    val resizeMode: Int = 0
) {
    val appKey: String get() = "$pkg/$cls/$userSerial"
    val isWidget: Boolean get() = type == ItemType.WIDGET
    val isFolder: Boolean get() = type == ItemType.FOLDER

    fun withCell(c: Cell) = copy(cell = c)
    fun withSpan(w: Int, h: Int) = copy(cell = cell.copy(spanX = w, spanY = h))

    companion object {
        fun app(pkg: String, cls: String, userSerial: Int, label: String, cell: Cell = Cell.EMPTY) =
            HomeItem(type = ItemType.APP, pkg = pkg, cls = cls, userSerial = userSerial, label = label, cell = cell)

        fun shortcut(pkg: String, cls: String, userSerial: Int, label: String, shortcutId: String, cell: Cell = Cell.EMPTY) =
            HomeItem(type = ItemType.SHORTCUT, pkg = pkg, cls = cls, userSerial = userSerial, label = label,
                shortcutId = shortcutId, cell = cell)

        fun folder(name: String, apps: List<FolderApp>, cell: Cell) =
            HomeItem(type = ItemType.FOLDER, folderName = name, folderApps = apps, cell = cell)

        fun widget(appWidgetId: Int, provider: String, cell: Cell, spanX: Int, spanY: Int,
                   minSpanX: Int, minSpanY: Int, resizeMode: Int) =
            HomeItem(type = ItemType.WIDGET, appWidgetId = appWidgetId, provider = provider,
                cell = Cell(cell.x, cell.y, spanX, spanY), minSpanX = minSpanX, minSpanY = minSpanY,
                resizeMode = resizeMode)
    }
}

data class Page(val id: String = UUID.randomUUID().toString(), val items: List<HomeItem> = emptyList())

data class Workspace(
    val pages: List<Page> = listOf(Page()),
    val dock: List<HomeItem> = emptyList(),
    val defaultPage: Int = 0,
    val currentPage: Int = 0
) {
    val pageCount: Int get() = pages.size
    fun page(i: Int): Page = pages[i.coerceIn(0, pages.lastIndex)]
    fun itemById(id: String): HomeItem? {
        for (p in pages) p.items.firstOrNull { it.id == id }?.let { return it }
        return dock.firstOrNull { it.id == id }
    }
    fun pageIndexOf(id: String): Int = pages.indexOfFirst { p -> p.items.any { it.id == id } }
    fun isInDock(id: String): Boolean = dock.any { it.id == id }
}

/** Grid size for one surface (home screen or app drawer). */
data class GridConfig(val columns: Int, val rows: Int) {
    companion object {
        val HOME_DEFAULT = GridConfig(4, 6)
        val DRAWER_DEFAULT = GridConfig(4, 6)
        fun clamp(c: Int) = c.coerceIn(2, 8)
    }
}
