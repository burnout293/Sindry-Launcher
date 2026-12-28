package io.github.burnout293.launcher.home

import android.graphics.Rect
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import io.github.burnout293.launcher.LauncherApp
import io.github.burnout293.launcher.Runner
import io.github.burnout293.launcher.data.Action
import io.github.burnout293.launcher.data.Config
import io.github.burnout293.launcher.data.Direction
import io.github.burnout293.launcher.data.HomeGesture
import io.github.burnout293.launcher.data.HomeItem
import io.github.burnout293.launcher.data.HomeLayout
import io.github.burnout293.launcher.data.HomePlan
import io.github.burnout293.launcher.data.ItemKind
import io.github.burnout293.launcher.ui.Sheet
import io.github.burnout293.launcher.ui.Shell
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Turns the gestures of the home screen into actions. Lengths are in dp, except where touch positions come in. */
class HomeController(
    private val app: LauncherApp,
    private val shell: Shell,
    private val runner: Runner,
    private val density: Float,
    private val buzz: () -> Unit,
    private val tick: () -> Unit,
) : HomeTouch {
    data class Drag(val id: String, val at: Offset)
    data class Resize(val id: String, val at: Offset, val size: Offset)
    enum class Edge { TOP, BOTTOM }

    private var config = Config()
    private var plan = HomePlan()
    private var slots = emptyList<Slot>()
    var width = 1f
        private set
    private var height = 1f

    /** Measured size of each item. */
    val sizes = HashMap<String, Offset>()

    /** How large each icon is, compared to the usual size. */
    private var scales = emptyMap<String, Float>()

    fun scale(id: String) = scales[id] ?: 1f

    /** What touches each item, for the icons that answer to it. */
    private val touches = HashMap<String, MutableInteractionSource>()

    fun touches(id: String): MutableInteractionSource = touches.getOrPut(id) { MutableInteractionSource() }

    override fun touched(hit: Hit?) {
        if (hit is Hit.Item && !editing) touches[hit.item.id]?.tryEmit(PressInteraction.Press(Offset.Zero))
    }

    var drag by mutableStateOf<Drag?>(null)
        private set
    var resize by mutableStateOf<Resize?>(null)
        private set
    /** The item under a finger that stayed in place, until it leaves. */
    var lifted by mutableStateOf<String?>(null)
        private set
    var pull by mutableStateOf<Magnet.Pull?>(null)
        private set

    /** The edge that has become a bin, while the finger is in it. */
    var bin by mutableStateOf<Edge?>(null)
        private set

    /** What the icons were before the gaps were evened out, as long as one can go back. */
    var uneven by mutableStateOf<List<HomeItem>?>(null)
        private set

    private var dragFrom = Offset.Zero
    private var lastTap = 0L
    private var lastTapAt = Offset.Zero
    private var lastFlip = 0L

    fun update(config: Config, plan: HomePlan, placement: Placement, scales: Map<String, Float>, width: Float, height: Float) {
        this.scales = scales
        this.config = config
        this.plan = plan
        slots = placement.slots
        this.width = width
        this.height = height
    }

    val free: Boolean get() = config.layout == HomeLayout.FRAME

    /** Without a drawer, an app that left the home screen could not be found any more. */
    private fun canRemove(item: HomeItem) = when (item.kind) {
        ItemKind.APP -> config.layout != HomeLayout.NO_DRAWER
        ItemKind.CLOCK -> free
        ItemKind.GROUP, ItemKind.WIDGET -> true
    }

    override val editing: Boolean get() = shell.editing
    override val opensDrawer: Boolean get() = config.gesture(HomeGesture.UP) == Action.DRAWER && config.layout != HomeLayout.NO_DRAWER

    /** Position of the finger in the space of the home pages, laid side by side. */
    private fun onPages(at: Offset) = Offset(at.x / density + (shell.x.value - 1f) * width, at.y / density)

    private fun centre(slot: Slot) = Offset(slot.page * width + slot.x, slot.y)

    override fun hit(at: Offset): Hit? {
        val screen = Offset(at.x / density, at.y / density)
        val pages = onPages(at)
        // Last drawn, first touched: small icons lie over large widgets.
        val ordered = slots.sortedBy { if (it.item.kind == ItemKind.WIDGET) 1 else if (it.item.kind == ItemKind.CLOCK) 2 else 0 }
        for (slot in ordered) {
            val finger = if (slot.docked) screen else pages
            val c = centre(slot)
            val dx = finger.x - c.x
            val dy = finger.y - c.y
            val size = sizes[slot.item.id] ?: Offset(64f, 56f)
            val inside = when (slot.item.kind) {
                ItemKind.APP, ItemKind.GROUP -> if (config.layout == HomeLayout.MINIMAL) dx in -12f..size.x + 12f && abs(dy) < size.y / 2 else touches(slot.item, dx, dy, size.y)
                ItemKind.CLOCK -> if (config.layout == HomeLayout.MINIMAL) dx in 0f..size.x && abs(dy) < size.y / 2 else abs(dx) < size.x / 2 && abs(dy) < size.y / 2
                ItemKind.WIDGET -> {
                    if (editing) side(slot.item, dx, dy)?.let { return Hit.Side(slot.item, it) }
                    abs(dx) < slot.item.w / 2 && abs(dy) < slot.item.h / 2
                }
            }
            if (inside) return Hit.Item(slot.item, slot.docked)
        }
        return null
    }

    /** Around an icon and over its name. Never less than 64 dp across, however small the icons are. */
    private fun touches(item: HomeItem, dx: Float, dy: Float, height: Float): Boolean {
        val scale = scale(item.id)
        val half = IconFit.extent(item.kind, config.shape) / 2 * scale + 1
        return abs(dx) < maxOf(37f, half) && dy in -maxOf(32f, half)..(height - 2 - 26 * scale).coerceIn(32f, maxOf(58f, half + 32))
    }

    /** The handles are in the middle of each side, and easier to catch from outside the widget. */
    private fun side(item: HomeItem, dx: Float, dy: Float): Direction? {
        val fromSide = item.w / 2 - abs(dx)
        val fromEnd = item.h / 2 - abs(dy)
        val alongSide = abs(dy) < 30f && fromSide in -28f..min(20f, item.w / 5)
        val alongEnd = abs(dx) < 30f && fromEnd in -28f..min(20f, item.h / 5)
        return when {
            alongSide && (!alongEnd || abs(fromSide) < abs(fromEnd)) -> if (dx < 0) Direction.LEFT else Direction.RIGHT
            alongEnd -> if (dy < 0) Direction.UP else Direction.DOWN
            else -> null
        }
    }

    override fun hasSwipe(hit: Hit?, direction: Direction): Boolean =
        (hit as? Hit.Item)?.item?.takeIf { it.kind == ItemKind.APP }?.let { config.swipes[it.ref]?.containsKey(direction) } == true

    override fun widgetScrolls(hit: Hit?): Boolean =
        (hit as? Hit.Item)?.item?.takeIf { it.kind == ItemKind.WIDGET }?.ref?.toIntOrNull()?.let(app.widgets::scrolls) == true

    private fun bounds(item: HomeItem): Rect? {
        val slot = slots.firstOrNull { it.item.id == item.id } ?: return null
        val x = if (slot.docked) slot.x else centre(slot).x - (shell.x.value - 1f) * width
        val half = 26 * scale(item.id)
        return Rect(((x - half) * density).roundToInt(), ((slot.y - half) * density).roundToInt(), ((x + half) * density).roundToInt(), ((slot.y + half) * density).roundToInt())
    }

    fun activate(item: HomeItem) = when (item.kind) {
        ItemKind.APP -> runner.openKey(item.ref, bounds(item))
        ItemKind.GROUP -> shell.show(Sheet.Group(item.ref))
        ItemKind.CLOCK -> runner.openClock()
        ItemKind.WIDGET -> Unit
    }

    fun menu(item: HomeItem) = when (item.kind) {
        ItemKind.APP -> shell.show(Sheet.App(item.ref))
        ItemKind.GROUP -> shell.show(Sheet.Categories)
        ItemKind.CLOCK -> shell.show(Sheet.HomeMenu)
        // The handles that change its size.
        ItemKind.WIDGET -> shell.editing = true
    }

    override fun tap(hit: Hit?, at: Offset, time: Long) {
        if (editing) {
            if (hit == null) shell.editing = false
            return
        }
        if (hit is Hit.Item) return activate(hit.item)
        val doubled = time - lastTap < 320 && (at - lastTapAt).getDistance() < 60 * density
        val action = config.gesture(HomeGesture.DOUBLE_TAP)
        app.wallpaper.tapped(runner.window, at.x.toInt(), at.y.toInt(), ownDoubleTap = action != Action.NONE)
        if (doubled) {
            lastTap = 0
            runner.run(action)
        } else {
            lastTap = time
            lastTapAt = at
        }
    }

    override fun lift(hit: Hit): Boolean {
        val item = (hit as? Hit.Item)?.item
        if (item?.kind == ItemKind.CLOCK && !free) return false
        buzz()
        lifted = item?.id
        return true
    }

    override fun menu(hit: Hit?) {
        if (lifted == null) buzz()
        if (hit is Hit.Item) menu(hit.item) else shell.show(Sheet.HomeMenu)
    }

    override fun swiping(hit: Hit.Item, direction: Direction?) {
        val box = bounds(hit.item) ?: return
        if (shell.radial?.direction != direction && direction != null && hasSwipe(hit, direction)) buzz()
        shell.radial = Shell.Radial(hit.item.ref, box.exactCenterX(), box.exactCenterY(), direction)
    }

    override fun swiped(hit: Hit.Item, direction: Direction?) {
        config.swipes[hit.item.ref]?.get(direction ?: return)?.let { runner.run(it, bounds(hit.item)) }
    }

    override fun pages(dx: Float) = shell.dragPages(dx / density / width)
    override fun pagesEnd(velocity: Float) = shell.endPages(velocity / density / width)
    override fun drawer(dy: Float) = shell.dragDrawer(-dy / density / (height * .62f))
    override fun drawerEnd(velocity: Float) = shell.endDrawer(-velocity / density / height)

    override fun vertical(up: Boolean, fingers: Int) {
        val gesture = when {
            fingers == 2 -> if (up) HomeGesture.TWO_UP else HomeGesture.TWO_DOWN
            else -> if (up) HomeGesture.UP else HomeGesture.DOWN
        }
        runner.run(config.gesture(gesture))
    }

    override fun move(hit: Hit, by: Offset, at: Offset) {
        val moved = Offset(by.x / density, by.y / density)
        val item = when (hit) {
            is Hit.Side -> return stretch(hit, moved)
            is Hit.Item -> hit.item
        }
        if (drag == null) {
            val slot = slots.firstOrNull { it.item.id == item.id } ?: return
            dragFrom = if (slot.docked) Offset(slot.x + (shell.x.value - 1f) * width, slot.y) else centre(slot)
            if (lifted == null) buzz()
            uneven = null
        }
        var x = dragFrom.x + moved.x
        var y = dragFrom.y + moved.y
        val edge = if (canRemove(item)) edge(at.y / density) else null
        if (edge != bin && edge != null) buzz()
        bin = edge
        if (bin != null) {
            pull = null
            if (!free) x = onPages(at).x
        } else if (free) {
            val others = slots.filter { it.item.id != item.id }
            val icon = item.kind == ItemKind.APP || item.kind == ItemKind.GROUP
            val icons = if (icon) others.filter { it.item.kind == ItemKind.APP || it.item.kind == ItemKind.GROUP } else emptyList()
            val next = Magnet.pull(Offset(x, y), others.map { Offset(it.x, it.y) }, icons.map { Offset(it.x, it.y) }, width, height)
            if (next.catches(pull)) tick()
            pull = next
            x = next.at.x.coerceIn(30f, width - 30f)
            y = next.at.y.coerceIn(44f, height - 30f)
        } else {
            flipNearEdge(at.x / density)
            // The page may have turned under the finger.
            x = onPages(at).x
        }
        drag = Drag(item.id, Offset(x, y))
    }

    /** An edge turns into a bin when the finger reaches it, and stays one until the finger leaves the whole band. */
    private fun edge(y: Float): Edge? = when {
        y < if (bin == Edge.TOP) BIN_TOP else 40f -> Edge.TOP
        y > height - if (bin == Edge.BOTTOM) BIN_BOTTOM else 24f -> Edge.BOTTOM
        else -> null
    }

    /** The side under the finger follows it, the opposite one stays. */
    private fun stretch(hit: Hit.Side, moved: Offset) {
        val item = hit.item
        val left = item.x * width - item.w / 2
        val top = item.y * height - item.h / 2
        val right = left + item.w
        val bottom = top + item.h
        val (w, h) = when (hit.side) {
            Direction.LEFT -> (item.w - moved.x).coerceIn(MIN_WIDTH, max(MIN_WIDTH, right - 4f)) to item.h
            Direction.RIGHT -> (item.w + moved.x).coerceIn(MIN_WIDTH, max(MIN_WIDTH, width - 4f - left)) to item.h
            Direction.UP -> item.w to (item.h - moved.y).coerceIn(MIN_HEIGHT, max(MIN_HEIGHT, bottom - 30f))
            Direction.DOWN -> item.w to (item.h + moved.y).coerceIn(MIN_HEIGHT, max(MIN_HEIGHT, height - 20f - top))
        }
        val at = Offset(if (hit.side == Direction.LEFT) right - w / 2 else left + w / 2, if (hit.side == Direction.UP) bottom - h / 2 else top + h / 2)
        resize = Resize(item.id, at, Offset(w, h))
    }

    private fun flipNearEdge(x: Float) {
        val now = System.currentTimeMillis()
        val turn = if (x < 22f) -1 else if (x > width - 22f) 1 else return
        val page = shell.x.targetValue.roundToInt() + turn
        if (now - lastFlip < 800 || page !in 1..shell.homePages) return
        lastFlip = now
        shell.go(page)
    }

    override fun moveEnd(hit: Hit) {
        resize?.let { r ->
            resize = null
            return edit { items -> items.map { if (it.id == r.id) it.copy(x = r.at.x / width, y = r.at.y / height, w = r.size.x, h = r.size.y) else it } }
        }
        val dropped = drag ?: return
        val item = (hit as Hit.Item).item
        when {
            bin != null -> {
                if (item.kind == ItemKind.WIDGET) item.ref.toIntOrNull()?.let(app.widgets::forget)
                app.store.edit { c -> c.withHome { HomePlan(it.items.filterNot { i -> i.id == item.id }, it.dock - if (item.kind == ItemKind.APP) setOf(item.ref) else emptySet()) } }
            }
            free -> edit { items -> items.map { if (it.id == item.id) it.copy(x = dropped.at.x / width, y = dropped.at.y / height) else it } }
            else -> reorder(item, dropped.at)
        }
    }

    /** In the ordered layouts, an icon takes the place of the one nearest to where it was dropped. */
    private fun reorder(item: HomeItem, at: Offset) {
        if (item.kind == ItemKind.CLOCK) return
        val hasDock = config.layout == HomeLayout.GRID || config.layout == HomeLayout.NO_DRAWER
        val rest = HomePlan(plan.items.filterNot { it.id == item.id }, plan.dock - setOf(item.ref))
        if (hasDock && at.y > height - 92f && item.kind == ItemKind.APP) {
            if (rest.dock.size >= Homes.DOCK_SIZE) return
            val across = at.x - (shell.x.targetValue - 1f) * width
            val index = ((across - 12f) / (width - 24f) * (rest.dock.size + 1)).toInt().coerceIn(0, rest.dock.size)
            app.store.edit { c -> c.withHome { HomePlan(rest.items, rest.dock.toMutableList().apply { add(index, item.ref) }) } }
            return
        }
        val nearest = slots.filter { !it.docked && it.item.kind != ItemKind.CLOCK }.minByOrNull { (centre(it) - at).getDistance() } ?: return
        if (nearest.item.id == item.id) return
        val target = plan.items.indexOfFirst { it.id == nearest.item.id }
        val from = plan.items.indexOfFirst { it.id == item.id }
        val next = if (from >= 0) Homes.moved(plan.items, from, target) else plan.items.toMutableList().apply { add(target, item) }
        app.store.edit { c -> c.withHome { HomePlan(next, rest.dock) } }
    }

    /** Same gap between the icons of each column and row. False if they were even already. */
    fun even(): Boolean {
        val next = Magnet.even(plan.items, width, height)
        if (next == plan.items) return false
        uneven = plan.items
        place(next)
        return true
    }

    fun undoEven() {
        uneven?.let(::place)
        uneven = null
    }

    fun forgetUneven() {
        uneven = null
    }

    private fun place(at: List<HomeItem>) {
        val byId = at.associateBy { it.id }
        edit { items -> items.map { item -> byId[item.id]?.let { item.copy(x = it.x, y = it.y) } ?: item } }
    }

    private fun edit(change: (List<HomeItem>) -> List<HomeItem>) = app.store.edit { c -> c.withHome { it.copy(items = change(it.items)) } }

    override fun done() {
        shell.radial = null
        drag = null
        resize = null
        lifted = null
        pull = null
        bin = null
    }

    companion object {
        /** Height of the bins, in dp. The status bar covers part of the top one. */
        const val BIN_TOP = 92f
        const val BIN_BOTTOM = 64f
        private const val MIN_WIDTH = 60f
        private const val MIN_HEIGHT = 48f
    }
}
