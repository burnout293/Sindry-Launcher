package io.github.burnout293.launcher.home

import io.github.burnout293.launcher.data.HomeItem
import io.github.burnout293.launcher.data.HomeLayout
import io.github.burnout293.launcher.data.HomePlan
import io.github.burnout293.launcher.data.ItemKind
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Where an item goes: its centre in dp, inside [page]. Dock items stay put when pages change. */
data class Slot(val item: HomeItem, val x: Float, val y: Float, val page: Int = 0, val docked: Boolean = false)

data class Placement(val slots: List<Slot>, val pages: Int)

object Homes {
    const val DOCK_SIZE = 5
    private val COLUMNS = floatArrayOf(.122f, .311f, .5f, .689f, .878f)
    private const val GRID_COLUMNS = 4

    /** [width] and [height] in dp, without the navigation buttons. */
    fun place(layout: HomeLayout, plan: HomePlan, width: Float, height: Float): Placement = when (layout) {
        HomeLayout.FRAME -> Placement(plan.items.map { Slot(it, it.x * width, it.y * height) }, 1)
        HomeLayout.ARC -> arc(plan, width, height)
        HomeLayout.FLOWER -> flower(plan, width, height)
        HomeLayout.GRID -> grid(plan, width, height, firstRow = height * .31f)
        HomeLayout.MINIMAL -> minimal(plan, width, height)
        HomeLayout.NO_DRAWER -> grid(plan, width, height, firstRow = 88f)
    }

    private fun apps(plan: HomePlan) = plan.items.filter { it.kind == ItemKind.APP || it.kind == ItemKind.GROUP }

    private fun clock(plan: HomePlan, x: Float, y: Float): List<Slot> =
        plan.items.firstOrNull { it.kind == ItemKind.CLOCK }?.let { listOf(Slot(it, x, y)) }.orEmpty()

    private fun ring(items: List<HomeItem>, cx: Float, cy: Float, radius: Float, from: Float, to: Float): List<Slot> {
        val whole = to - from >= 360f
        val steps = if (whole) items.size else items.size - 1
        return items.mapIndexed { i, item ->
            val angle = (from + if (steps > 0) (to - from) * i / steps else (to - from) / 2) * PI.toFloat() / 180
            Slot(item, cx + radius * cos(angle), cy - radius * sin(angle))
        }
    }

    private fun arc(plan: HomePlan, width: Float, height: Float): Placement {
        val list = apps(plan)
        val cx = width / 2
        val cy = height - 44f
        // On wide screens the arcs stay within reach of the thumb.
        val unit = min(width, 480f)
        val slots = list.take(1).map { Slot(it, cx, cy) } +
            ring(list.drop(1).take(4), cx, cy, unit * .235f, 172f, 8f) +
            ring(list.drop(5).take(7), cx, cy, unit * .42f, 174f, 6f)
        return Placement(slots + clock(plan, cx, height * .185f), 1)
    }

    private fun flower(plan: HomePlan, width: Float, height: Float): Placement {
        val list = apps(plan)
        val cx = width / 2
        val cy = height * .62f
        val unit = min(min(width, 480f), height * .62f)
        val slots = list.take(1).map { Slot(it, cx, cy) } +
            ring(list.drop(1).take(6), cx, cy, unit * .215f, 90f, 450f) +
            ring(list.drop(7).take(12), cx, cy, unit * .405f, 90f, 450f)
        return Placement(slots + clock(plan, cx, height * .185f), 1)
    }

    private fun minimal(plan: HomePlan, width: Float, height: Float): Placement {
        val step = min(54f, height * .066f)
        val room = floor((height * .97f - height * .44f) / step).toInt()
        val slots = apps(plan).take(room).mapIndexed { i, item -> Slot(item, 28f, height * .44f + i * step) }
        return Placement(slots + clock(plan, 28f, height * .2f), 1)
    }

    private fun grid(plan: HomePlan, width: Float, height: Float, firstRow: Float): Placement {
        val list = apps(plan)
        val bottom = height - 128f // Dock and page dots.
        val clock = plan.items.any { it.kind == ItemKind.CLOCK }
        val top = 88f
        val rowsFull = max(1, floor((bottom - top) / 96f).toInt() + 1)
        val rowsFirst = if (clock) max(1, floor((bottom - firstRow) / 96f).toInt() + 1) else rowsFull
        val slots = ArrayList<Slot>()
        var page = 0
        var index = 0
        while (index < list.size) {
            val first = page == 0 && clock
            val rows = if (first) rowsFirst else rowsFull
            val start = if (first) firstRow else top
            val step = if (rows > 1) min(118f, (bottom - start) / (rows - 1)) else 0f
            list.drop(index).take(rows * GRID_COLUMNS).forEachIndexed { i, item ->
                slots += Slot(item, width * (.14f + (i % GRID_COLUMNS) * .24f), start + (i / GRID_COLUMNS) * step, page)
            }
            index += rows * GRID_COLUMNS
            page++
        }
        val dock = plan.dock.take(DOCK_SIZE)
        dock.forEachIndexed { i, key ->
            val inner = width - 24f
            slots += Slot(HomeItem(ItemKind.APP, key), 12f + inner * (i + .5f) / dock.size, height - 41f, docked = true)
        }
        if (clock) slots += clock(plan, width / 2, height * .15f)
        return Placement(slots, max(1, page))
    }

    /** The first home screens, filled with the [usual] apps, then with the [others], and the [google] group if there is one to show. */
    fun firstPlan(layout: HomeLayout, usual: List<String>, others: List<String>, google: Boolean = true): HomePlan {
        fun app(key: String, x: Float = 0f, y: Float = 0f) = HomeItem(ItemKind.APP, key, x, y)
        val clock = HomeItem(ItemKind.CLOCK, x = .5f, y = .185f)
        val all = usual + (others - usual.toSet())
        return when (layout) {
            HomeLayout.FRAME -> {
                // Files, phone, camera, messages, browser: the same row as a classic dock.
                val row = listOfNotNull(usual.getOrNull(13), usual.getOrNull(0), usual.getOrNull(1), usual.getOrNull(2), usual.getOrNull(3))
                    .ifEmpty { all.take(5) }
                val sides = (all - row.toSet()).take(14)
                HomePlan(
                    listOf(clock) +
                        sides.take(7).mapIndexed { i, key -> app(key, COLUMNS[0], .19f + i * .106f) } +
                        sides.drop(7).mapIndexed { i, key -> app(key, COLUMNS[4], .19f + i * .106f) } +
                        row.mapIndexed { i, key -> app(key, COLUMNS[i], .94f) },
                )
            }
            HomeLayout.ARC -> HomePlan(listOf(clock) + all.take(12).map(::app))
            HomeLayout.FLOWER -> HomePlan(listOf(clock) + all.take(19).map(::app))
            HomeLayout.GRID -> HomePlan(listOf(clock) + all.drop(4).take(if (google) 11 else 12).map(::app) + if (google) listOf(HomeItem(ItemKind.GROUP, "google")) else emptyList(), all.take(4))
            HomeLayout.MINIMAL -> HomePlan(listOf(clock) + all.take(7).map(::app))
            HomeLayout.NO_DRAWER -> HomePlan(emptyList(), all.take(4))
        }
    }

    /** What the home screen shows of its [plan]: the [apps] that are there and not [hidden]. */
    fun shown(layout: HomeLayout, plan: HomePlan, apps: Collection<String>, hidden: Set<String>): HomePlan {
        val visible = apps.filterTo(LinkedHashSet()) { it !in hidden }
        val kept = HomePlan(plan.items.filter { it.kind != ItemKind.APP || it.ref in visible }, plan.dock.filter { it in visible })
        return if (layout == HomeLayout.NO_DRAWER) complete(kept, visible.toList()) else kept
    }

    /** Without a drawer every app must be on a page: the ones not placed yet come last. */
    fun complete(plan: HomePlan, visible: List<String>): HomePlan {
        val known = visible.toSet()
        val dock = plan.dock.filter { it in known }
        val kept = plan.items.filter { it.kind == ItemKind.GROUP || (it.kind == ItemKind.APP && it.ref in known && it.ref !in dock) }
        val placed = kept.mapTo(HashSet()) { it.ref } + dock
        return HomePlan(kept + visible.filterNot { it in placed }.map { HomeItem(ItemKind.APP, it) }, dock)
    }

    /** A free spot for a new icon in the free layout, looking from the bottom up. */
    fun freeSpot(plan: HomePlan): Pair<Float, Float> {
        val taken = plan.items.filter { it.kind != ItemKind.CLOCK }
        for (row in 7 downTo 0) for (column in COLUMNS) {
            val y = if (row == 7) .94f else .19f + row * .106f
            val free = taken.none { item ->
                val halfW = if (item.kind == ItemKind.WIDGET) item.w / 800f + .06f else .09f
                val halfH = if (item.kind == ItemKind.WIDGET) item.h / 1700f + .03f else .05f
                kotlin.math.abs(item.x - column) < halfW && kotlin.math.abs(item.y - y) < halfH
            }
            if (free && !(row <= 1 && column in .3f..<.7f)) return column to y
        }
        return .5f to .5f
    }

    /** Moves the item [from] before the one that is at [to], in the order of the list. */
    fun <T> moved(list: List<T>, from: Int, to: Int): List<T> {
        if (from !in list.indices || from == to) return list
        val next = list.toMutableList()
        val item = next.removeAt(from)
        next.add(to.coerceIn(0, next.size), item)
        return next
    }

}
