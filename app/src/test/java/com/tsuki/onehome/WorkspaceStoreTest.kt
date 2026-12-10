package com.tsuki.onehome

import com.tsuki.onehome.core.Cell
import com.tsuki.onehome.core.FolderApp
import com.tsuki.onehome.core.GridConfig
import com.tsuki.onehome.core.HomeItem
import com.tsuki.onehome.core.ItemType
import com.tsuki.onehome.core.Workspace
import com.tsuki.onehome.core.WorkspaceStore
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Behaviour of the layout engine: placement, moves, folders, persistence. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class WorkspaceStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val grid = GridConfig(4, 6)

    private fun store(dir: java.io.File = tmp.newFolder()): WorkspaceStore =
        WorkspaceStore::class.java.getDeclaredConstructor(java.io.File::class.java)
            .apply { isAccessible = true }
            .newInstance(dir)

    private fun app(pkg: String, cls: String = "Main") =
        HomeItem.app(pkg, "$pkg.$cls", 0, pkg.replaceFirstChar { it.uppercase() })

    @Test
    fun `adds items into the first free cell in reading order`() {
        val s = store()
        val a = s.addToPage(0, app("a"), grid)
        val b = s.addToPage(0, app("b"), grid)
        assertEquals(Cell(0, 0), a?.cell)
        assertEquals(Cell(1, 0), b?.cell)
    }

    @Test
    fun `skips cells taken by a widget span`() {
        val s = store()
        val widget = HomeItem.widget(7, "pkg/.Provider", Cell.EMPTY, 2, 2, 1, 1, 0)
        val placedWidget = s.addToPage(0, widget, grid)
        assertEquals(Cell(0, 0, 2, 2), placedWidget?.cell)
        val next = s.addToPage(0, app("a"), grid)
        assertEquals(Cell(2, 0), next?.cell)
    }

    @Test
    fun `moves an icon to a free cell and keeps both items`() {
        val s = store()
        val a = s.addToPage(0, app("a"), grid)!!
        val b = s.addToPage(0, app("b"), grid)!!
        s.moveItem(a.id, 0, Cell(3, 5))
        val page = s.state.value.pages[0]
        assertEquals(2, page.items.size)
        assertEquals(Cell(3, 5), page.items.first { it.id == a.id }.cell)
        assertEquals(b.cell, page.items.first { it.id == b.id }.cell)
    }

    @Test
    fun `dropping an icon on another swaps them`() {
        val s = store()
        val a = s.addToPage(0, app("a"), grid)!!
        val b = s.addToPage(0, app("b"), grid)!!
        s.moveItem(a.id, 0, b.cell)
        val page = s.state.value.pages[0]
        assertEquals(b.cell, page.items.first { it.id == a.id }.cell)
        assertEquals(a.cell, page.items.first { it.id == b.id }.cell)
    }

    @Test
    fun `dock holds items and pushes a displaced item back to the page`() {
        val s = store()
        val a = s.addToPage(0, app("a"), grid)!!
        assertTrue(s.addToDock(a, 5))
        assertEquals(1, s.state.value.dock.size)
        assertEquals(0, s.state.value.pages[0].items.size)

        val b = s.addToPage(0, app("b"), grid)!!
        s.moveToDock(b.id, 0)
        assertEquals(1, s.state.value.dock.size)
        assertEquals("b", s.state.value.dock[0].pkg)
        assertEquals(1, s.state.value.pages[0].items.size)
        assertEquals("a", s.state.value.pages[0].items[0].pkg)
    }

    @Test
    fun `folder keeps its apps and survives an app removal from the folder`() {
        val s = store()
        val apps = listOf(FolderApp("a", "a.Main", 0, "A"), FolderApp("b", "b.Main", 0, "B"))
        val folder = s.createFolder(0, Cell(0, 0), apps, "Tools")!!
        assertEquals(ItemType.FOLDER, folder.type)
        assertEquals(2, s.state.value.pages[0].items[0].folderApps.size)
        s.removeAppFromFolder(folder.id, "a/a.Main/0")
        assertEquals(1, s.state.value.pages[0].items[0].folderApps.size)
    }

    @Test
    fun `prune removes uninstalled apps and folders left empty`() {
        val s = store()
        s.addToPage(0, app("a"), grid)
        s.addToPage(0, app("b"), grid)
        s.createFolder(0, Cell(2, 0), listOf(FolderApp("gone", "gone.Main", 0, "G")), "Empty")
        s.pruneMissing(setOf("a/a.Main/0"))
        val items = s.state.value.pages[0].items
        assertEquals(1, items.size)
        assertEquals("a", items[0].pkg)
    }

    @Test
    fun `layout survives a new store instance on the same directory`() {
        val dir = tmp.newFolder()
        val s1 = store(dir)
        s1.addToPage(0, app("a"), grid)
        s1.addToPage(0, app("b"), grid)
        s1.addPage()
        s1.addToPage(1, app("c"), grid)
        s1.setDefaultPage(1)
        s1.update { ws -> ws.copy(dock = listOf(app("d").withCell(Cell(0, 0)))) }

        val s2 = store(dir)
        val ws = s2.state.value
        assertEquals(2, ws.pageCount)
        assertEquals(2, ws.pages[0].items.size)
        assertEquals(1, ws.pages[1].items.size)
        assertEquals(1, ws.defaultPage)
        assertEquals(1, ws.dock.size)
    }

    @Test
    fun `widget ids round trip through json`() {
        val dir = tmp.newFolder()
        val s1 = store(dir)
        val w = HomeItem.widget(42, "com.example/.Widget", Cell.EMPTY, 2, 1, 1, 1, 3)
        s1.addToPage(0, w, grid)
        val s2 = store(dir)
        val restored = s2.state.value.pages[0].items.single()
        assertEquals(42, restored.appWidgetId)
        assertEquals("com.example/.Widget", restored.provider)
        assertEquals(2, restored.cell.spanX)
        assertEquals(3, restored.resizeMode)
    }

    @Test
    fun `corrupt main file falls back to the backup copy`() {
        val dir = tmp.newFolder()
        val s1 = store(dir)
        s1.addToPage(0, app("a"), grid)
        s1.addToPage(0, app("b"), grid) // second write creates the .bak
        java.io.File(dir, "workspace.json").writeText("{not json")
        val s2 = store(dir)
        assertTrue(s2.state.value.pages[0].items.isNotEmpty())
    }

    @Test
    fun `removing a page keeps at least one page`() {
        val s = store()
        s.removePage(0)
        assertEquals(1, s.state.value.pageCount)
        s.addPage()
        s.removePage(1)
        assertEquals(1, s.state.value.pageCount)
    }

    @Test
    fun `encode decode is lossless for a mixed layout`() {
        val s = store()
        s.addToPage(0, app("a"), grid)
        val folder = s.createFolder(0, Cell(2, 2), listOf(FolderApp("x", "x.Main", 0, "X")), "F")!!
        s.setFolderColor(folder.id, 0x33FFFFFF.toInt())
        s.addToPage(0, HomeItem.widget(9, "p/.W", Cell.EMPTY, 2, 2, 1, 1, 0), grid)
        val encoded = s.encode(s.state.value)
        val decoded = s.decode(JSONObject(encoded.toString()))
        assertEquals(s.state.value.pages[0].items.size, decoded.pages[0].items.size)
        val decodedFolder = decoded.pages[0].items.first { it.isFolder }
        assertEquals("F", decodedFolder.folderName)
        assertEquals(1, decodedFolder.folderApps.size)
        assertEquals(0x33FFFFFF, decodedFolder.folderColor)
    }

    @Test
    fun `compact re-flows icons into grid order`() {
        val s = store()
        val a = s.addToPage(0, app("a"), grid)!!
        val b = s.addToPage(0, app("b"), grid)!!
        s.moveItem(a.id, 0, Cell(3, 5))
        s.moveItem(b.id, 0, Cell(1, 4))
        s.compactPage(0, grid)
        val items = s.state.value.pages[0].items
        assertEquals(Cell(0, 0), items.first { it.id == a.id }.cell)
        assertEquals(Cell(1, 0), items.first { it.id == b.id }.cell)
    }

    @Test
    fun `app removal cleans home and dock everywhere`() {
        val s = store()
        val a = s.addToPage(0, app("a"), grid)!!
        s.addToDock(a, 5)
        s.addAppToFolder(s.createFolder(0, Cell(1, 1), emptyList(), "F")!!.id, FolderApp("a", "a.Main", 0, "A"))
        s.removeAppEverywhere("a/a.Main/0")
        val ws = s.state.value
        assertTrue(ws.dock.isEmpty())
        assertTrue(ws.pages[0].items.filterNot { it.isFolder }.isEmpty())
        // a folder that lost its last app is dropped rather than left empty
        assertTrue(ws.pages[0].items.none { it.isFolder && it.folderApps.isEmpty() })
    }

    @Test
    fun `unplaced widget on a full page is refused rather than overlapping`() {
        val s = store()
        repeat(24) { i -> s.addToPage(0, app("app$i"), grid) }
        val w = HomeItem.widget(1, "p/.W", Cell.EMPTY, 2, 2, 1, 1, 0)
        assertNull(s.addToPage(0, w, grid))
        assertEquals(24, s.state.value.pages[0].items.size)
    }

    @Test
    fun `default workspace is a single empty page`() {
        val s = store()
        assertEquals(1, s.state.value.pageCount)
        assertTrue(s.state.value.pages[0].items.isEmpty())
        assertNotNull(s.state.value.pages[0].id)
        assertFalse(Workspace().pages.isEmpty())
    }

    @Test
    fun seedIfEmpty_fills_first_page_and_dock_once() {
        val store = store()
        val apps = (0 until 30).map { i ->
            com.tsuki.onehome.core.AppEntry("com.test.app$i", "com.test.app$i.Main", 0, "App $i")
        }
        store.seedIfEmpty(apps, GridConfig(4, 6), 4)
        val ws = store.state.value
        assertEquals(4, ws.dock.size)
        assertEquals(24, ws.pages[0].items.size)
        assertEquals(0, ws.pages[0].items.first().cell.x)
        assertEquals(1, ws.pages[0].items[4].cell.y)

        // a second call must not touch an existing layout
        store.seedIfEmpty(apps.drop(10), GridConfig(4, 6), 4)
        assertEquals(4, store.state.value.dock.size)
        assertEquals(24, store.state.value.pages[0].items.size)
    }

    @Test
    fun seedIfEmpty_does_nothing_without_apps() {
        val store = store()
        store.seedIfEmpty(emptyList(), GridConfig(4, 6), 4)
        assertEquals(0, store.state.value.pages[0].items.size)
        assertEquals(0, store.state.value.dock.size)
    }
}
