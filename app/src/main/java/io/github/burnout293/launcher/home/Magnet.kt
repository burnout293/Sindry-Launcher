package io.github.burnout293.launcher.home

import androidx.compose.ui.geometry.Offset
import io.github.burnout293.launcher.data.HomeItem
import io.github.burnout293.launcher.data.ItemKind
import kotlin.math.abs

/** Lines icons up on the free layout: same column, same row, same gap. Lengths in dp. */
object Magnet {
    /** From one icon to the next, along the column or the row. */
    data class Gap(val from: Float, val to: Float)

    /** Where the dragged item goes, and what it lines up with. */
    data class Pull(
        val at: Offset,
        val guideX: Float? = null,
        val guideY: Float? = null,
        val columnGaps: List<Gap> = emptyList(),
        val rowGaps: List<Gap> = emptyList(),
    ) {
        /** True when this lines up with something that [before] did not. */
        fun catches(before: Pull?): Boolean =
            guideX != null && guideX != before?.guideX || guideY != null && guideY != before?.guideY ||
                columnGaps.isNotEmpty() && columnGaps != before?.columnGaps || rowGaps.isNotEmpty() && rowGaps != before?.rowGaps
    }

    private const val REACH = 8f

    /** Two icons this far apart or less are on the same line. */
    private const val SAME = 3f
    private const val TOO_CLOSE = 52f

    /** The gap offered when no other icons show one. */
    private const val STEP = 76f

    /** [lines] are the centres to line up with; [icons], none for a widget, also set the gaps. */
    fun pull(at: Offset, lines: List<Offset>, icons: List<Offset>, width: Float, height: Float): Pull {
        val lineX = nearest(at.x, lines.map { it.x } + width / 2)
        val lineY = nearest(at.y, lines.map { it.y } + height / 2)
        val spotY = lineX?.let { x -> nearest(at.y, spots(icons.filter { abs(it.x - x) < SAME }.map { it.y }, gaps(icons, { it.x }, { it.y }))) }
        val spotX = lineY?.let { y -> nearest(at.x, spots(icons.filter { abs(it.y - y) < SAME }.map { it.x }, gaps(icons, { it.y }, { it.x }))) }
        val x = nearest(at.x, listOfNotNull(lineX, spotX)) ?: at.x
        val y = nearest(at.y, listOfNotNull(lineY, spotY)) ?: at.y
        val onColumn = lineX != null && abs(x - lineX) < .5f
        val onRow = lineY != null && abs(y - lineY) < .5f
        return Pull(
            Offset(x, y),
            lineX.takeIf { onColumn },
            lineY.takeIf { onRow },
            if (onColumn && spotY != null && abs(y - spotY) < .5f) equalGaps(icons.filter { abs(it.x - x) < SAME }.map { it.y }, y) else emptyList(),
            if (onRow && spotX != null && abs(x - spotX) < .5f) equalGaps(icons.filter { abs(it.y - y) < SAME }.map { it.x }, x) else emptyList(),
        )
    }

    private fun nearest(at: Float, candidates: List<Float>): Float? = candidates.minByOrNull { abs(it - at) }?.takeIf { abs(it - at) < REACH }

    /** The gaps in use between neighbours, on every line. [line] says which line a point is on, [along] where. */
    private fun gaps(icons: List<Offset>, line: (Offset) -> Float, along: (Offset) -> Float): List<Float> =
        clusters(icons, SAME, line).flatMap { group -> steps(group.map(along).sorted()) }

    private fun steps(sorted: List<Float>): List<Float> = sorted.zipWithNext { a, b -> b - a }.filter { it in TOO_CLOSE..160f }

    /** Places on a line that repeat a gap, or that are half-way between two icons. */
    private fun spots(line: List<Float>, gaps: List<Float>): List<Float> {
        if (line.isEmpty()) return emptyList()
        val sorted = line.sorted()
        val steps = steps(sorted).ifEmpty { gaps }.ifEmpty { listOf(STEP) }
        val repeated = sorted.flatMap { at -> steps.flatMap { listOf(at - it, at + it) } }
        val halfway = sorted.zipWithNext { a, b -> (a + b) / 2 }
        return (repeated + halfway).filter { spot -> sorted.none { abs(it - spot) < TOO_CLOSE } }
    }

    /** The gap next to [at], and all those of the same line that are the same. */
    private fun equalGaps(line: List<Float>, at: Float): List<Gap> {
        val all = (line + at).sorted().zipWithNext(::Gap)
        val beside = all.filter { it.from == at || it.to == at }.minOfOrNull { it.to - it.from } ?: return emptyList()
        return all.filter { abs(it.to - it.from - beside) < 1f }
    }

    private fun <T> clusters(list: List<T>, tolerance: Float, by: (T) -> Float): List<List<T>> {
        val groups = ArrayList<MutableList<T>>()
        for (one in list.sortedBy(by)) {
            val last = groups.lastOrNull()
            if (last != null && by(one) - by(last.last()) <= tolerance) last += one else groups += mutableListOf(one)
        }
        return groups
    }

    private class Spot(val item: HomeItem, var x: Float, var y: Float)

    /**
     * Straightens the columns and the rows of three icons or more, and gives each the same gap
     * throughout. Both ends stay where they are. A gap about twice as large as the others was left
     * on purpose: it separates two groups.
     */
    fun even(items: List<HomeItem>, width: Float, height: Float): List<HomeItem> {
        val spots = items.filter { it.kind == ItemKind.APP || it.kind == ItemKind.GROUP }.map { Spot(it, it.x * width, it.y * height) }
        val columns = clusters(spots, 12f) { it.x }.flatMap { runs(it) { s -> s.y } }
        val rows = clusters(spots, 12f) { it.y }.flatMap { runs(it) { s -> s.x } }
        // Straight first: the ends no longer move when the gaps are shared out.
        columns.forEach { run -> middle(run.map { it.x }).let { x -> run.forEach { it.x = x } } }
        rows.forEach { run -> middle(run.map { it.y }).let { y -> run.forEach { it.y = y } } }
        columns.forEach { run -> share(run.map { it.y }).forEachIndexed { i, y -> run[i].y = y } }
        rows.forEach { run -> share(run.map { it.x }).forEachIndexed { i, x -> run[i].x = x } }
        val moved = spots.filter { abs(it.x - it.item.x * width) > .5f || abs(it.y - it.item.y * height) > .5f }.associateBy { it.item.id }
        return items.map { item -> moved[item.id]?.let { item.copy(x = it.x / width, y = it.y / height) } ?: item }
    }

    private fun runs(line: List<Spot>, along: (Spot) -> Float): List<List<Spot>> {
        if (line.size < 3) return emptyList()
        val sorted = line.sortedBy(along)
        val usual = middle(sorted.zipWithNext { a, b -> along(b) - along(a) })
        val runs = ArrayList<MutableList<Spot>>()
        for (spot in sorted) {
            val last = runs.lastOrNull()
            if (last != null && along(spot) - along(last.last()) <= usual * 1.9f) last += spot else runs += mutableListOf(spot)
        }
        return runs.filter { run -> run.size >= 3 && (along(run.last()) - along(run.first())) / (run.size - 1) >= TOO_CLOSE }
    }

    private fun middle(values: List<Float>): Float = values.sorted()[(values.size - 1) / 2]

    private fun share(line: List<Float>): List<Float> = line.indices.map { line.first() + (line.last() - line.first()) * it / (line.size - 1) }
}
