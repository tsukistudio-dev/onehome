package com.tsuki.onehome.ui.home

import com.tsuki.onehome.R

import com.tsuki.onehome.core.L

import android.annotation.SuppressLint
import android.appwidget.AppWidgetHostView
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.text.TextPaint
import android.text.TextUtils
import android.util.AttributeSet
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Scroller
import android.widget.TextView
import com.tsuki.onehome.core.Cell
import com.tsuki.onehome.core.GridConfig
import com.tsuki.onehome.core.HomeItem
import com.tsuki.onehome.core.ItemType
import com.tsuki.onehome.core.Settings
import com.tsuki.onehome.core.Workspace
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/**
 * The home screen surface: paged icon grid, dock, real widgets, and drag and drop.
 *
 * It is a custom ViewGroup on purpose. AppWidgetHostView is a View and needs to
 * keep its own touch handling for scrollable widgets, and a cell grid with live
 * re-layout during a drag is far easier to get right with explicit measurement
 * than with a declarative list. Compose draws every other surface of the app.
 *
 * Touch model, one owner:
 *  - a tap launches an app or opens a folder
 *  - a long press picks the item up (drag), or opens the context menu if you
 *    release without moving
 *  - a long press on empty space enters edit mode
 *  - a horizontal swipe scrolls pages, on an icon too
 *  - a down inside a widget is left alone so the widget stays interactive
 */
class WorkspaceView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    // callbacks
    var onLaunchItem: ((HomeItem) -> Unit)? = null
    var onOpenFolder: ((HomeItem) -> Unit)? = null
    var onItemMenu: ((HomeItem) -> Unit)? = null
    var onEditModeChanged: ((Boolean) -> Unit)? = null
    var onPageChanged: ((Int) -> Unit)? = null
    var onAddWidgetRequest: ((Int) -> Unit)? = null
    var onEmptyTap: (() -> Unit)? = null

    // model
    private var workspace: Workspace = Workspace()
    private var settings: Settings = Settings()
    private var iconProvider: ((HomeItem, Int) -> Bitmap?)? = null
    private var widgetViewFactory: ((HomeItem) -> View?)? = null
    private var badgeProvider: ((String) -> Int)? = null

    private val paged = PagedView(context)
    private val dock = CellLayout(context)
    private val density = resources.displayMetrics.density
    private val handler = Handler(Looper.getMainLooper())

    private var editing = false
    var currentPage: Int = 0
        private set

    private val iconSizePx get() = (settings.iconSizeDp * density).toInt()
    private val labelSizePx get() = settings.labelSizeSp * resources.displayMetrics.scaledDensity
    private val dockSlots = 5

    // drag state
    private var dragItem: HomeItem? = null
    var onResizeItem: ((HomeItem, Int, Int, Int, Int) -> Unit)? = null
    private var resizeItem: HomeItem? = null
    private var resizeStart = Cell(0, 0)
    private var resizeCorner = -1
    private var resizeDx = 0f
    private var resizeDy = 0f
    private var resizeCell: Cell? = null
    private val handleHitPx = 24f * resources.displayMetrics.density
    private val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 2f * resources.displayMetrics.density
        color = 0xFF4C9CFF.toInt()
    }
    private val ghostPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x1F4C9CFF }
    private val handleFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
    private val handleStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 2f * resources.displayMetrics.density
        color = 0xFF4C9CFF.toInt()
    }
    private var dragView: View? = null
    private var dragOffsetX = 0f
    private var dragOffsetY = 0f
    private var dropTarget: Cell? = null
    private var dropDockSlot = -1
    private var overRemove = false
    private var dragActive = false

    // gesture state
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var scrollStarted = false
    private var longPressFired = false
    private var downItem: HomeItem? = null
    private var downWidget = false

    private val longPressRunnable = Runnable { fireLongPress() }
    private val touchSlop = 12f * density

    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        isSubpixelText = true
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val indicatorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4C9CFF"); alpha = 60
    }
    private val removePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E5484D") }
    private val removeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textSize = 14f * density
    }
    private val removeRect = RectF()

    init {
        clipChildren = false
        clipToPadding = false
        paged.clipChildren = false
        addView(paged, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(dock, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    // ------------------------------------------------------------------ setup

    fun setProviders(
        icons: (HomeItem, Int) -> Bitmap?,
        widgets: (HomeItem) -> View?,
        badges: (String) -> Int
    ) {
        iconProvider = icons
        widgetViewFactory = widgets
        badgeProvider = badges
    }

    fun render(ws: Workspace, s: Settings, page: Int = ws.currentPage) {
        workspace = ws
        settings = s
        currentPage = page.coerceIn(0, ws.pages.lastIndex)
        rebuild()
    }

    fun setEditMode(value: Boolean) {
        if (editing == value) return
        editing = value
        rebuild()
        onEditModeChanged?.invoke(value)
    }

    fun isEditing(): Boolean = editing

    fun goToPage(index: Int, animate: Boolean = true) {
        currentPage = index.coerceIn(0, workspace.pages.lastIndex)
        paged.setPage(currentPage, animate)
        onPageChanged?.invoke(currentPage)
        invalidate()
    }

    fun nextPage() = goToPage(currentPage + 1)
    fun previousPage() = goToPage(currentPage - 1)

    private fun rebuild() {
        paged.removeAllViews()
        paged.pages.clear()
        val grid = settings.homeGrid
        for ((pageIndex, page) in workspace.pages.withIndex()) {
            val cell = CellLayout(context)
            cell.configure(grid.columns, grid.rows)
            for (item in page.items) {
                val v = viewFor(item)
                cell.addView(v, CellLayout.LayoutParams(item.cell))
            }
            paged.addPage(cell)
            if (pageIndex == currentPage) paged.pendingPage = pageIndex
        }
        if (paged.pages.isEmpty()) {
            val cell = CellLayout(context)
            cell.configure(grid.columns, grid.rows)
            paged.addPage(cell)
        }

        dock.removeAllViews()
        dock.configure(dockSlots, 1)
        for (item in workspace.dock) {
            dock.addView(viewFor(item), CellLayout.LayoutParams(item.cell))
        }
        dock.visibility = if (editing) View.GONE else View.VISIBLE

        currentPage = currentPage.coerceIn(0, paged.pages.lastIndex)
        paged.setPage(currentPage, false)
        requestLayout()
        invalidate()
    }

    private fun viewFor(item: HomeItem): View = if (item.isWidget) {
        val w = widgetViewFactory?.invoke(item)
        if (w != null) {
            w.setTag(item.id)
            w
        } else {
            // honest placeholder: the widget could not be created
            TextView(context).apply {
                text = L.s(R.string.widget_unavailable)
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                textSize = 11f
                setBackgroundColor(Color.parseColor("#33FFFFFF"))
                setTag(item.id)
            }
        }
    } else {
        ItemView(context).apply {
            this.item = item
            this.icon = iconProvider?.invoke(item, iconSizePx)
            this.label = labelFor(item)
            this.showLabel = settings.showLabels
            this.labelSizePx = labelSizePx
            this.badgeCount = badgeProvider?.invoke(item.pkg) ?: 0
            this.editingMode = editing
            setTag(item.id)
        }
    }

    private fun labelFor(item: HomeItem): String = when {
        item.isFolder -> item.folderName
        else -> item.label
    }

    // -------------------------------------------------------------- measuring

    private val indicatorHeightPx get() = (18f * density).toInt()
    private val dockGapPx get() = (10f * density).toInt()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        val availW = width - paddingLeft - paddingRight
        val dockRowH = (settings.iconSizeDp + 22) * density
        val pagedH = (height - paddingTop - paddingBottom - dockRowH - indicatorHeightPx - dockGapPx).toInt()
            .coerceAtLeast(100)

        paged.measure(
            MeasureSpec.makeMeasureSpec(availW, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(pagedH, MeasureSpec.EXACTLY)
        )
        dock.measure(
            MeasureSpec.makeMeasureSpec(availW, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(dockRowH.toInt(), MeasureSpec.EXACTLY)
        )
        setMeasuredDimension(width, height)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val left = paddingLeft
        val top = paddingTop
        val availW = r - l - paddingLeft - paddingRight
        val pagedH = paged.measuredHeight
        paged.layout(left, top, left + availW, top + pagedH)
        val dockTop = top + pagedH + indicatorHeightPx + dockGapPx
        dock.layout(left, dockTop, left + availW, dockTop + dock.measuredHeight)
    }

    private fun drawResizeOverlay(canvas: Canvas) {
        if (!editing) return
        val page = currentPageLayout() ?: return
        val (ox, oy) = pageOrigin()
        val corner = 8f * density
        for (item in resizableWidgets()) {
            val r = page.rectFor(item.cell) ?: continue
            val rect = RectF(r.left + ox, r.top + oy, r.right + ox, r.bottom + oy)
            rect.inset(-corner, -corner)
            canvas.drawRoundRect(rect, corner, corner, framePaint)
            for ((_, c) in cornersOf(item, page)) {
                canvas.drawCircle(c.first, c.second, 6f * density, handleFill)
                canvas.drawCircle(c.first, c.second, 6f * density, handleStroke)
            }
        }
        val preview = resizeCell ?: return
        if (resizeItem == null) return
        val rect = page.rectFor(preview) ?: return
        rect.offset(ox, oy)
        canvas.drawRoundRect(rect, 16f * density, 16f * density, ghostPaint)
        canvas.drawRoundRect(rect, 16f * density, 16f * density, framePaint)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        drawResizeOverlay(canvas)
        if (!settings.showPageIndicators) return
        val count = paged.pages.size
        if (count <= 1) return
        val cy = (paged.bottom + indicatorHeightPx * 0.4f)
        val r = 3.2f * density
        val gap = 12f * density
        val totalW = (count - 1) * gap
        var x = width / 2f - totalW / 2f
        for (i in 0 until count) {
            indicatorPaint.alpha = if (i == currentPage) 255 else 110
            canvas.drawCircle(x, cy, if (i == currentPage) r * 1.15f else r * 0.85f, indicatorPaint)
            x += gap
        }
        if (dragActive) {
            removeRect.set(
                width / 2f - 90f * density, paddingTop + 6f * density,
                width / 2f + 90f * density, paddingTop + 44f * density
            )
            canvas.drawRoundRect(removeRect, 22f * density, 22f * density, removePaint)
            canvas.drawText(L.s(R.string.remove), removeRect.centerX(),
                removeRect.centerY() + 5f * density, removeTextPaint)
        }
        if (dropTarget != null && dragItem?.isWidget == true) {
            val page = paged.pages.getOrNull(currentPage) ?: return
            val cell = dropTarget ?: return
            val rect = page.rectFor(cell)
            if (rect != null) {
                rect.offset(page.left.toFloat(), page.top.toFloat())
                canvas.drawRoundRect(rect, 16f * density, 16f * density, highlightPaint)
            }
        }
    }

    // ------------------------------------------------------------------ touch

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x; downY = ev.y; lastX = ev.x
                resizeHandleAt(ev.x, ev.y)?.let { hit ->
                    resizeItem = hit.first
                    resizeStart = hit.first.cell
                    resizeCorner = hit.second
                    resizeDx = 0f
                    resizeDy = 0f
                    resizeCell = hit.first.cell
                    return true
                }
                scrollStarted = false
                longPressFired = false
                downWidget = isPointInWidget(ev.x, ev.y)
                if (downWidget && !editing) return false
                downItem = itemAt(ev.x, ev.y)
                handler.removeCallbacks(longPressRunnable)
                handler.postDelayed(longPressRunnable, LONG_PRESS_MS)
                return false
            }
            MotionEvent.ACTION_MOVE -> {
                if (downWidget && !editing) return false
                val dx = ev.x - downX
                val dy = ev.y - downY
                if (!longPressFired && !dragActive && abs(dx) > touchSlop && abs(dx) > abs(dy)) {
                    handler.removeCallbacks(longPressRunnable)
                    scrollStarted = true
                    return true
                }
                if (dragActive) return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> handler.removeCallbacks(longPressRunnable)
        }
        return false
    }

    private fun currentPageLayout(): CellLayout? = paged.pages.getOrNull(currentPage)

    private fun pageOrigin(): Pair<Float, Float> {
        val p = currentPageLayout() ?: return 0f to 0f
        return (paged.left + p.left).toFloat() to (paged.top + p.top).toFloat()
    }

    /** Corner handles for one widget, in view coordinates: 0 tl, 1 tr, 2 bl, 3 br. */
    private fun cornersOf(item: HomeItem, page: CellLayout): List<Pair<Int, Pair<Float, Float>>> {
        val r = page.rectFor(item.cell) ?: return emptyList()
        val (ox, oy) = pageOrigin()
        return listOf(
            0 to (r.left + ox to r.top + oy),
            1 to (r.right + ox to r.top + oy),
            2 to (r.left + ox to r.bottom + oy),
            3 to (r.right + ox to r.bottom + oy)
        )
    }

    private fun resizableWidgets(): List<HomeItem> {
        if (!editing) return emptyList()
        val page = currentPageLayout() ?: return emptyList()
        val out = ArrayList<HomeItem>()
        for (i in 0 until page.childCount) {
            val tag = page.getChildAt(i).tag as? String ?: continue
            val item = workspace.itemById(tag) ?: continue
            // RESIZE_NONE is 0: a widget that cannot resize gets no handles at all
            if (item.isWidget && item.resizeMode != 0) out.add(item)
        }
        return out
    }

    private fun resizeHandleAt(x: Float, y: Float): Pair<HomeItem, Int>? {
        val page = currentPageLayout() ?: return null
        for (item in resizableWidgets()) {
            for ((corner, c) in cornersOf(item, page)) {
                if (hypot(x - c.first, y - c.second) <= handleHitPx) return item to corner
            }
        }
        return null
    }

    private fun updateResizePreview() {
        val start = resizeStart
        val page = currentPageLayout() ?: return
        val (cw, ch) = page.cellSize()
        val (gx, gy) = page.gaps()
        val dxc = Math.round(resizeDx / (cw + gx).toFloat())
        val dyc = Math.round(resizeDy / (ch + gy).toFloat())
        var x = start.x
        var y = start.y
        var w = start.spanX
        var h = start.spanY
        when (resizeCorner) {
            0 -> { x += dxc; w -= dxc; y += dyc; h -= dyc }
            1 -> { w += dxc; y += dyc; h -= dyc }
            2 -> { x += dxc; w -= dxc; h += dyc }
            else -> { w += dxc; h += dyc }
        }
        val minW = (resizeItem?.minSpanX ?: 1).coerceAtLeast(1)
        val minH = (resizeItem?.minSpanY ?: 1).coerceAtLeast(1)
        if (w < minW) {
            if (resizeCorner == 0 || resizeCorner == 2) x = start.x + (start.spanX - minW)
            w = minW
        }
        if (h < minH) {
            if (resizeCorner == 0 || resizeCorner == 1) y = start.y + (start.spanY - minH)
            h = minH
        }
        x = x.coerceAtLeast(0)
        y = y.coerceAtLeast(0)
        w = w.coerceAtMost(settings.homeColumns - x).coerceAtLeast(1)
        h = h.coerceAtMost(settings.homeRows - y).coerceAtLeast(1)
        resizeCell = Cell(x, y, w, h)
        invalidate()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x; downY = ev.y; lastX = ev.x
                if (downItem == null) downItem = itemAt(ev.x, ev.y)
                handler.removeCallbacks(longPressRunnable)
                handler.postDelayed(longPressRunnable, LONG_PRESS_MS)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (resizeItem != null) {
                    resizeDx = ev.x - downX
                    resizeDy = ev.y - downY
                    updateResizePreview()
                    return true
                }
                if (dragActive) {
                    moveDrag(ev.x, ev.y)
                    return true
                }
                if (scrollStarted) {
                    val dx = lastX - ev.x
                    paged.scrollByOffset(dx.toInt())
                    lastX = ev.x
                    return true
                }
                val dist = hypot(ev.x - downX, ev.y - downY)
                if (dist > touchSlop && !longPressFired) handler.removeCallbacks(longPressRunnable)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacks(longPressRunnable)
                val target = resizeCell
                val widget = resizeItem
                if (widget != null) {
                    if (ev.actionMasked == MotionEvent.ACTION_UP && target != null && target != resizeStart) {
                        onResizeItem?.invoke(widget, target.x, target.y, target.spanX, target.spanY)
                    }
                    resizeItem = null
                    resizeCell = null
                    resizeCorner = -1
                    invalidate()
                    return true
                }
                if (dragActive) {
                    finishDrag(ev.actionMasked == MotionEvent.ACTION_UP)
                    return true
                }
                if (scrollStarted) {
                    paged.settle()
                    currentPage = paged.currentPage
                    onPageChanged?.invoke(currentPage)
                    invalidate()
                    return true
                }
                if (!longPressFired) {
                    val dist = hypot(ev.x - downX, ev.y - downY)
                    val dy = ev.y - downY
                    val dx = ev.x - downX
                    when {
                        dist <= touchSlop -> handleTapWithDouble(ev.x, ev.y)
                        abs(dy) > 90f * density && abs(dy) > abs(dx) * 1.4f ->
                            if (dy < 0) onSwipeUp?.invoke() else onSwipeDown?.invoke()
                    }
                }
                downItem = null
                return true
            }
        }
        return super.onTouchEvent(ev)
    }

    private fun handleTapWithDouble(x: Float, y: Float) {
        val now = System.currentTimeMillis()
        val near = hypot(x - lastTapX, y - lastTapY) < 60f * density
        if (now - lastTapAt < 320L && near && onDoubleTap != null) {
            lastTapAt = 0L
            onDoubleTap?.invoke()
            return
        }
        lastTapAt = now
        lastTapX = x
        lastTapY = y
        handleTap(x, y)
    }

    private fun handleTap(x: Float, y: Float) {
        if (editing) return
        val item = itemAt(x, y) ?: run { onEmptyTap?.invoke(); return }
        when {
            item.isFolder -> onOpenFolder?.invoke(item)
            else -> onLaunchItem?.invoke(item)
        }
    }

    private fun fireLongPress() {
        longPressFired = true
        if (downWidget && !editing) return
        val item = downItem
        if (item == null) {
            setEditMode(true)
        } else if (editing || !settings.lockLayout) {
            beginDrag(item)
        } else {
            onItemMenu?.invoke(item)
        }
    }

    // ------------------------------------------------------------------- drag

    private fun beginDrag(item: HomeItem) {
        val page = paged.pages.getOrNull(currentPage)
        val cellView = page?.findViewWithTag<View>(item.id) ?: dock.findViewWithTag(item.id)
        if (cellView == null) {
            onItemMenu?.invoke(item)
            return
        }
        dragItem = item
        dragActive = true
        dragView = cellView
        val loc = IntArray(2)
        cellView.getLocationInWindow(loc)
        val selfLoc = IntArray(2)
        getLocationInWindow(selfLoc)
        dragOffsetX = downX - (loc[0] - selfLoc[0])
        dragOffsetY = downY - (loc[1] - selfLoc[1])
        (cellView.parent as? ViewGroup)?.removeView(cellView)
        addView(cellView, LayoutParams(cellView.width.coerceAtLeast(1), cellView.height.coerceAtLeast(1)))
        cellView.translationX = downX - dragOffsetX
        cellView.translationY = downY - dragOffsetY
        cellView.scaleX = 1.08f
        cellView.scaleY = 1.08f
        cellView.alpha = 0.92f
        cellView.elevation = 20f * density
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        invalidate()
    }

    private fun moveDrag(x: Float, y: Float) {
        val v = dragView ?: return
        v.translationX = x - dragOffsetX
        v.translationY = y - dragOffsetY
        overRemove = y < paddingTop + 52f * density
        if (overRemove) {
            dropTarget = null; dropDockSlot = -1
        } else {
            val page = paged.pages.getOrNull(currentPage)
            val localX = x - (page?.left ?: 0) - paged.left
            val localY = y - (page?.top ?: 0) - paged.top
            dropTarget = page?.cellAt(localX, localY)
            dropDockSlot = if (isPointInDock(x, y)) dock.slotAt(x - dock.left, y - dock.top) else -1
            if (dropDockSlot >= 0) dropTarget = null
        }
        invalidate()
    }

    private fun finishDrag(dropped: Boolean) {
        val item = dragItem
        val v = dragView
        removeView(v)
        v?.alpha = 1f
        v?.scaleX = 1f
        v?.scaleY = 1f
        v?.elevation = 0f
        dragItem = null
        dragView = null
        dragActive = false
        val target = dropTarget
        val dockSlot = dropDockSlot
        val remove = overRemove
        dropTarget = null
        dropDockSlot = -1
        overRemove = false
        rebuild()
        if (!dropped || item == null) return
        when {
            remove -> onDropRemove?.invoke(item)
            dockSlot >= 0 -> onDropDock?.invoke(item, dockSlot)
            target != null -> onDropCell?.invoke(item, currentPage, target)
            else -> Unit
        }
    }

    var onDoubleTap: (() -> Unit)? = null
    var onSwipeUp: (() -> Unit)? = null
    var onSwipeDown: (() -> Unit)? = null
    var onPinchIn: (() -> Unit)? = null

    private var lastTapAt = 0L
    private var lastTapX = 0f
    private var lastTapY = 0f

    var onDropRemove: ((HomeItem) -> Unit)? = null
    var onDropDock: ((HomeItem, Int) -> Unit)? = null
    var onDropCell: ((HomeItem, Int, Cell) -> Unit)? = null

    // -------------------------------------------------------------- hit tests

    private fun isPointInDock(x: Float, y: Float): Boolean =
        y >= dock.top && y <= dock.bottom && dock.visibility == View.VISIBLE

    private fun isPointInWidget(x: Float, y: Float): Boolean {
        val page = paged.pages.getOrNull(currentPage) ?: return false
        for (i in 0 until page.childCount) {
            val child = page.getChildAt(i)
            val item = workspace.itemById(child.tag as? String ?: "") ?: continue
            if (!item.isWidget) continue
            if (x >= child.left && x <= child.right && y >= child.top && y <= child.bottom) return true
        }
        return false
    }

    private fun itemAt(x: Float, y: Float): HomeItem? {
        if (isPointInDock(x, y)) {
            val slot = dock.slotAt(x - dock.left, y - dock.top)
            if (slot >= 0) return workspace.dock.firstOrNull { it.cell.x == slot }
            return null
        }
        val page = paged.pages.getOrNull(currentPage) ?: return null
        val lx = x - paged.left - page.left
        val ly = y - paged.top - page.top
        val cell = page.cellAt(lx, ly) ?: return null
        return workspace.pages.getOrNull(currentPage)?.items?.firstOrNull { item ->
            item.cell.covers().any { it == (cell.x to cell.y) }
        }
    }

    companion object { private const val LONG_PRESS_MS = 420L }
}

/** Draws one app icon plus label. Purely visual: the parent owns all touches. */
class ItemView(context: Context) : View(context) {

    var item: HomeItem? = null
    var icon: Bitmap? = null
    var label: String = ""
    var showLabel: Boolean = true
    var labelSizePx: Float = 34f
    var badgeCount: Int = 0
    var editingMode: Boolean = false

    private val density = resources.displayMetrics.density
    private val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        isSubpixelText = true
    }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#66000000") }
    private val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FF453A") }
    private val folderPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        val it0 = item ?: return
        if (it0.isFolder) {
            drawFolder(canvas)
            return
        }
        val bmp = icon
        val side = min(width, (height * 0.68f).toInt())
        val left = (width - side) / 2f
        val top = (height - side) * 0.18f
        if (bmp != null) {
            canvas.drawBitmap(bmp, null, RectF(left, top, left + side, top + side), null)
        } else {
            canvas.drawRoundRect(RectF(left, top, left + side, top + side), side * 0.24f, side * 0.24f, shadowPaint)
        }
        if (badgeCount > 0) {
            val r = 7f * density
            canvas.drawCircle(left + side - r * 0.6f, top + r * 0.6f, r, badgePaint)
        }
        if (showLabel && label.isNotEmpty()) {
            labelPaint.textSize = labelSizePx
            val maxW = width - 6f * density
            val text = TextUtils.ellipsize(label, labelPaint, maxW,
                TextUtils.TruncateAt.END).toString()
            val y = top + side + labelSizePx + 2f * density
            canvas.drawText(text, width / 2f, y, labelPaint)
        }
        if (editingMode) {
            shadowPaint.color = Color.parseColor("#33FFFFFF")
            canvas.drawRoundRect(RectF(left, top, left + side, top + side), side * 0.24f, side * 0.24f, shadowPaint)
            shadowPaint.color = Color.parseColor("#66000000")
        }
    }

    private fun drawFolder(canvas: Canvas) {
        val side = min(width, (height * 0.68f).toInt())
        val left = (width - side) / 2f
        val top = (height - side) * 0.18f
        val rect = RectF(left, top, left + side, top + side)
        folderPaint.color = if (item?.folderColor != 0) item!!.folderColor else Color.parseColor("#33FFFFFF")
        canvas.drawRoundRect(rect, side * 0.26f, side * 0.26f, folderPaint)
        // four mini icons
        val pad = side * 0.18f
        val cellSide = (side - pad * 2) / 2f
        val thumbs = folderThumbs
        for (i in 0 until 4) {
            val cx = left + pad + (i % 2) * cellSide
            val cy = top + pad + (i / 2) * cellSide
            val bmp = thumbs.getOrNull(i)
            if (bmp != null) {
                canvas.drawBitmap(bmp, null,
                    RectF(cx + 2f * density, cy + 2f * density,
                        cx + cellSide - 2f * density, cy + cellSide - 2f * density), null)
            }
        }
        if (showLabel && label.isNotEmpty()) {
            labelPaint.textSize = labelSizePx
            val text = TextUtils.ellipsize(label, labelPaint, width - 6f * density,
                TextUtils.TruncateAt.END).toString()
            canvas.drawText(text, width / 2f, top + side + labelSizePx + 2f * density, labelPaint)
        }
    }

    var folderThumbs: List<Bitmap> = emptyList()
}

/** A page of the workspace: children laid out on an exact cell grid. */
class CellLayout(context: Context) : ViewGroup(context) {

    var columns = 4
        private set
    var rows = 6
        private set

    private var cellW = 0
    private var cellH = 0
    private var gap = (4f * resources.displayMetrics.density).toInt()
    private var gapX = gap
    private var gapY = gap
    private var insetX = 0

    fun configure(columns: Int, rows: Int) {
        this.columns = columns.coerceAtLeast(1)
        this.rows = rows.coerceAtLeast(1)
        requestLayout()
    }

    class LayoutParams(val cell: Cell) : ViewGroup.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        // Proportions from the reference One UI Home resources.
        insetX = (width * 0.09f).toInt()
        gapX = (width * 0.04f).toInt()
        gapY = (height * 0.026f).toInt()
        gap = gapX
        val usableW = (width - 2 * insetX - gapX * (columns - 1)).coerceAtLeast(1)
        cellW = (usableW / columns).coerceAtLeast(1)
        cellH = ((height - gapY * (rows - 1)) / rows).coerceAtLeast(1)
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val lp = child.layoutParams as? LayoutParams ?: LayoutParams(Cell(0, 0))
            val w = cellW * lp.cell.spanX + gapX * (lp.cell.spanX - 1)
            val h = cellH * lp.cell.spanY + gapY * (lp.cell.spanY - 1)
            child.measure(
                MeasureSpec.makeMeasureSpec(w.coerceAtLeast(1), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(h.coerceAtLeast(1), MeasureSpec.EXACTLY)
            )
        }
        setMeasuredDimension(width, height)
    }

    private val rtl get() = layoutDirection == LAYOUT_DIRECTION_RTL

    /** Left edge of a cell; mirrors horizontally when the layout is right to left. */
    private fun leftOf(cellX: Int, spanX: Int): Int {
        val logical = insetX + cellX * (cellW + gapX)
        val w = cellW * spanX + gapX * (spanX - 1)
        return if (rtl) width - logical - w else logical
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val lp = child.layoutParams as? LayoutParams ?: continue
            val x = leftOf(lp.cell.x, lp.cell.spanX)
            val y = lp.cell.y * (cellH + gapY)
            child.layout(x, y, x + child.measuredWidth, y + child.measuredHeight)
        }
    }

    fun rectFor(cell: Cell): RectF? {
        if (cell.x < 0 || cell.y < 0) return null
        val x = leftOf(cell.x, cell.spanX)
        val y = cell.y * (cellH + gapY)
        return RectF(x.toFloat(), y.toFloat(),
            (x + cellW * cell.spanX + gapX * (cell.spanX - 1)).toFloat(),
            (y + cellH * cell.spanY + gapY * (cell.spanY - 1)).toFloat())
    }

    fun cellSize(): Pair<Int, Int> = cellW to cellH

    fun gaps(): Pair<Int, Int> = gapX to gapY

    fun cellAt(x: Float, y: Float): Cell? {
        if (cellW <= 0 || cellH <= 0) return null
        val lx = if (rtl) width - x - insetX else x - insetX
        val cx = (lx / (cellW + gapX)).toInt()
        val cy = (y / (cellH + gapY)).toInt()
        if (cx < 0 || cy < 0 || cx >= columns || cy >= rows) return null
        return Cell(cx, cy)
    }

    fun slotAt(x: Float, y: Float): Int {
        if (cellW <= 0) return -1
        val lx = if (rtl) width - x - insetX else x - insetX
        val cx = (lx / (cellW + gapX)).toInt()
        return if (cx in 0 until columns) cx else -1
    }
}

/** Horizontally paged container with snapping. */
class PagedView(context: Context) : ViewGroup(context) {

    val pages = ArrayList<CellLayout>()
    private val scroller = Scroller(context)
    var pendingPage = 0

    init {
        isChildrenDrawingOrderEnabled = false
    }

    fun addPage(page: CellLayout) {
        pages.add(page)
        addView(page)
        requestLayout()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        for (p in pages) {
            p.measure(
                MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY)
            )
        }
        setMeasuredDimension(w, h)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l
        for ((i, p) in pages.withIndex()) {
            p.layout(i * w, 0, i * w + w, b - t)
        }
        if (scrollX != currentPage * w) scrollTo(currentPage * w, 0)
    }

    val currentPage: Int
        get() = if (width == 0) 0 else ((scrollX + width / 2) / width).coerceIn(0, pages.lastIndex.coerceAtLeast(0))

    fun setPage(index: Int, animate: Boolean) {
        val target = index.coerceIn(0, pages.lastIndex.coerceAtLeast(0)) * width
        if (animate) {
            scroller.startScroll(scrollX, 0, target - scrollX, 0, 260)
            invalidate()
        } else {
            scrollTo(target, 0)
        }
    }

    fun scrollByOffset(dx: Int) {
        val max = ((pages.size - 1) * width).coerceAtLeast(0)
        scrollTo((scrollX + dx).coerceIn(0, max), 0)
    }

    fun settle() {
        setPage(currentPage, true)
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            scrollTo(scroller.currX, 0)
            postInvalidateOnAnimation()
        }
    }
}
