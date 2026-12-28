package io.github.burnout293.launcher.home

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.dp
import io.github.burnout293.launcher.data.Direction
import io.github.burnout293.launcher.data.HomeItem
import io.github.burnout293.launcher.data.ItemKind
import kotlin.math.abs

/** What lies under the finger. */
sealed interface Hit {
    data class Item(val item: HomeItem, val docked: Boolean) : Hit

    /** A side of a widget, to change its size. */
    data class Side(val item: HomeItem, val side: Direction) : Hit
}

/** What the home screen does with the gestures recognised below. */
interface HomeTouch {
    val editing: Boolean
    fun hit(at: Offset): Hit?

    /** A finger is there; nobody knows yet what for. */
    fun touched(hit: Hit?) = Unit
    fun hasSwipe(hit: Hit?, direction: Direction): Boolean
    fun widgetScrolls(hit: Hit?): Boolean
    val opensDrawer: Boolean

    fun tap(hit: Hit?, at: Offset, time: Long)

    /** The finger stayed in place. True if this can be moved: it is then lifted. */
    fun lift(hit: Hit): Boolean

    /** Held, then released without moving; or held where there is nothing to lift. */
    fun menu(hit: Hit?)
    fun swiping(hit: Hit.Item, direction: Direction?)
    fun swiped(hit: Hit.Item, direction: Direction?)
    fun pages(dx: Float)
    fun pagesEnd(velocity: Float)
    fun drawer(dy: Float)
    fun drawerEnd(velocity: Float)
    fun vertical(up: Boolean, fingers: Int)
    fun move(hit: Hit, by: Offset, at: Offset)
    fun moveEnd(hit: Hit)

    /** Always called when the finger leaves, even if Android took the gesture away. */
    fun done()
}

private enum class Mode { WAIT, LIFTED, HELD, ICON, PAGES, DRAWER, VERTICAL, TWO, MOVE, IGNORE }

/**
 * One finger, one decision: the first 8 dp or so say what the gesture is, and it stays so
 * until the finger leaves. An icon that has an action in this direction comes before the pages.
 * A finger that stays in place lifts what is under it: moving then drags it, releasing opens its menu.
 *
 * Events are read before the children see them, so that a swipe can start on a widget.
 */
suspend fun PointerInputScope.homeGestures(touch: HomeTouch) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    val hit = touch.hit(down.position)
    touch.touched(hit)
    val onWidget = (hit as? Hit.Item)?.item?.kind == ItemKind.WIDGET
    val tracker = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
    val deadline = down.uptimeMillis + viewConfiguration.longPressTimeoutMillis
    var mode = Mode.WAIT
    var time = down.uptimeMillis
    var direction: Direction? = null
    var starts = emptyMap<PointerId, Offset>()
    var twoDy = 0f
    if (touch.editing) down.consume()

    try {
        while (true) {
            val event = if (mode == Mode.WAIT) {
                withTimeoutOrNull((deadline - time).coerceAtLeast(1)) { awaitPointerEvent(PointerEventPass.Initial) }
            } else {
                awaitPointerEvent(PointerEventPass.Initial)
            }
            if (event == null) {
                mode = if (hit != null && touch.lift(hit)) Mode.LIFTED else Mode.HELD
                if (mode == Mode.HELD && !touch.editing) touch.menu(hit)
                continue
            }
            time = event.changes.maxOf { it.uptimeMillis }
            val pressed = event.changes.filter { it.pressed }

            if (mode == Mode.WAIT && pressed.size >= 2 && !touch.editing) {
                mode = Mode.TWO
                starts = pressed.associate { it.id to it.position }
            }
            if (mode == Mode.TWO) {
                val moves = pressed.mapNotNull { change -> starts[change.id]?.let { change.position.y - it.y } }
                if (moves.isNotEmpty()) twoDy = moves.average().toFloat()
                event.changes.forEach { it.consume() }
                if (pressed.isEmpty()) {
                    if (abs(twoDy) > 48.dp.toPx()) touch.vertical(up = twoDy < 0, fingers = 2)
                    return@awaitEachGesture
                }
                continue
            }

            val change = event.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
            val moved = change.position - down.position
            tracker.addPosition(change.uptimeMillis, change.position)
            val sideways = abs(moved.x) > abs(moved.y)
            val towards = if (sideways) (if (moved.x < 0) Direction.LEFT else Direction.RIGHT) else (if (moved.y < 0) Direction.UP else Direction.DOWN)

            if (mode == Mode.WAIT && moved.getDistance() > viewConfiguration.touchSlop) {
                mode = when {
                    touch.editing -> if (hit != null) Mode.MOVE else if (sideways) Mode.PAGES else Mode.IGNORE
                    hit is Hit.Item && touch.hasSwipe(hit, towards) -> Mode.ICON
                    onWidget && !sideways && touch.widgetScrolls(hit) -> return@awaitEachGesture
                    sideways -> Mode.PAGES
                    towards == Direction.UP && touch.opensDrawer -> Mode.DRAWER
                    else -> Mode.VERTICAL
                }
            }
            if (mode == Mode.LIFTED && moved.getDistance() > viewConfiguration.touchSlop) mode = Mode.MOVE
            if (mode != Mode.WAIT || touch.editing) event.changes.forEach { it.consume() }

            val step = change.position - change.previousPosition
            when (mode) {
                Mode.ICON -> {
                    direction = towards.takeIf { moved.getDistance() > 26.dp.toPx() }
                    touch.swiping(hit as Hit.Item, direction)
                }
                Mode.PAGES -> touch.pages(step.x)
                Mode.DRAWER -> touch.drawer(step.y)
                Mode.MOVE -> touch.move(hit!!, moved, change.position)
                else -> Unit
            }

            if (!change.pressed) {
                val velocity = tracker.calculateVelocity()
                when (mode) {
                    // A widget handles its own taps.
                    Mode.WAIT -> if (!onWidget || touch.editing) touch.tap(hit, down.position, change.uptimeMillis)
                    Mode.LIFTED -> if (!touch.editing) touch.menu(hit)
                    Mode.ICON -> touch.swiped(hit as Hit.Item, direction)
                    Mode.PAGES -> touch.pagesEnd(velocity.x)
                    Mode.DRAWER -> touch.drawerEnd(velocity.y)
                    Mode.VERTICAL -> if (abs(moved.y) > 48.dp.toPx() && !sideways) touch.vertical(up = moved.y < 0, fingers = 1)
                    Mode.MOVE -> touch.moveEnd(hit!!)
                    else -> Unit
                }
                return@awaitEachGesture
            }
        }
    } finally {
        touch.done()
    }
}
