package io.github.burnout293.launcher.home

import io.github.burnout293.launcher.data.HomeLayout
import io.github.burnout293.launcher.data.IconShape
import io.github.burnout293.launcher.data.ItemKind
import kotlin.math.abs
import kotlin.math.hypot

/** How much larger than usual the icons of the home can be without touching each other. */
object IconFit {
    /** What an icon covers, of the 52 dp of its box. */
    fun extent(kind: ItemKind, shape: IconShape): Float = if (kind == ItemKind.GROUP) 52f else if (shape == IconShape.NONE) 46f else 50f

    private const val GAP = 2f

    /**
     * The scale for each icon of [placement] when [wanted] is asked, by its id. Never less than what the home always did,
     * where the user put icons close together. [label]: height of the names below the icons, 0 without names.
     */
    fun scales(layout: HomeLayout, placement: Placement, width: Float, shape: IconShape, wanted: Float, label: Float = 0f): Map<String, Float> {
        val icons = placement.slots.filter { it.item.kind == ItemKind.APP || it.item.kind == ItemKind.GROUP }
        if (wanted <= 1f || layout == HomeLayout.MINIMAL) return icons.associate { it.item.id to wanted }
        val own = icons.associateWith { slot -> maxOf(1f, minOf(wanted, icons.minOfOrNull { if (it === slot) wanted else pair(slot, it, shape, label) } ?: wanted, around(slot, placement, width, shape))) }
        // Where the launcher places the icons itself, they stay alike.
        return if (layout == HomeLayout.FRAME) own.entries.associate { it.key.item.id to it.value }
        else own.entries.groupBy { it.key.docked }.values.flatMap { row -> row.minOf { it.value }.let { least -> row.map { it.key.item.id to least } } }.toMap()
    }

    private fun pair(a: Slot, b: Slot, shape: IconShape, label: Float): Float {
        if (a.docked != b.docked || a.page != b.page) return Float.MAX_VALUE
        val side = (extent(a.item.kind, shape) + extent(b.item.kind, shape)) / 2
        val dx = abs(a.x - b.x)
        val dy = abs(a.y - b.y)
        val beside = (dx - GAP) / side
        val below = if (label > 0 && !a.docked) (dy - label - 3 - GAP) / (26 + side / 2) else (dy - GAP) / side
        val discs = if (shape == IconShape.ROUND && a.item.kind == ItemKind.APP && b.item.kind == ItemKind.APP && label == 0f) (hypot(dx, dy) - GAP) / side else 0f
        return maxOf(beside, below, discs)
    }

    /** The edges of the screen, the bar of the dock, the widgets. */
    private fun around(slot: Slot, placement: Placement, width: Float, shape: IconShape): Float {
        val side = extent(slot.item.kind, shape)
        val edge = minOf(slot.x, width - slot.x) * 2 / side
        if (slot.docked) return minOf(edge, 70f / side)
        val widgets = placement.slots.filter { it.item.kind == ItemKind.WIDGET && it.page == slot.page }.minOfOrNull {
            2 * maxOf(abs(it.x - slot.x) - it.item.w / 2, abs(it.y - slot.y) - it.item.h / 2) / side
        }
        return minOf(edge, widgets ?: edge)
    }
}
