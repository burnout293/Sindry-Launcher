package io.github.burnout293.launcher.ui

import android.animation.ValueAnimator
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.os.PowerManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.burnout293.launcher.apps.AppEntry
import io.github.burnout293.launcher.data.Direction
import io.github.burnout293.launcher.data.Fill
import io.github.burnout293.launcher.data.IconShape
import io.github.burnout293.launcher.data.IconStyle
import io.github.burnout293.launcher.data.Ink
import io.github.burnout293.launcher.icons.IconPaint
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

/** Where the slow movements of the icons are. Read while drawing: nothing else is done again as they go. */
@Stable
class IconMotion {
    /** For how long it has been moving, in milliseconds; 0 at rest. */
    var time by mutableLongStateOf(0)

    /** Strength of the halo. */
    val breath: Float get() = .575f + .425f * cos(time % BREATH * 2 * PI.toFloat() / BREATH)

    /** Of the gradient, in degrees. */
    val turn: Float get() = time % TURN * 360f / TURN

    companion object {
        private const val BREATH = 4_400
        private const val TURN = 6_000

        /** 30 images a second are enough for something this slow. */
        private const val STEP = 33L

        /** Everywhere but on the home. */
        val STILL = IconMotion()

        suspend fun run(motion: IconMotion) {
            while (true) {
                delay(STEP)
                motion.time += STEP
            }
        }
    }
}

val LocalIconMotion = staticCompositionLocalOf { IconMotion.STILL }

/** Moves only while [seen], and when neither the power saver nor the accessibility settings ask for calm. */
@Composable
fun rememberIconMotion(style: IconStyle, seen: Boolean): IconMotion {
    val motion = remember { IconMotion() }
    val moves = style.breathes || style.flows
    val runs = seen && moves && mayMove(moves)
    LaunchedEffect(runs) { if (runs) IconMotion.run(motion) else motion.time = 0 }
    return motion
}

/** The launcher is in front, the screen is on, and Android does not ask for less movement. */
@Composable
private fun mayMove(wanted: Boolean): Boolean {
    val context = LocalContext.current
    var may by remember { mutableStateOf(false) }
    LifecycleResumeEffect(wanted) {
        if (!wanted) return@LifecycleResumeEffect onPauseOrDispose {}
        fun look() {
            may = !context.getSystemService(PowerManager::class.java).isPowerSaveMode && ValueAnimator.areAnimatorsEnabled()
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = look()
        }
        context.registerReceiver(receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
        look()
        onPauseOrDispose {
            context.unregisterReceiver(receiver)
            may = false
        }
    }
    return may
}

/** A small jump when [touches] says that a finger is there, if the user wants it. */
@Composable
fun Modifier.bounce(touches: InteractionSource): Modifier {
    if (!LocalConfig.current.iconStyle.bounce) return this
    val scale = remember { Animatable(1f) }
    LaunchedEffect(touches) {
        touches.interactions.collect {
            if (it is PressInteraction.Press) {
                scale.snapTo(1f)
                scale.animateTo(1f, keyframes {
                    durationMillis = 380
                    .8f at 110 using LinearOutSlowInEasing
                    1.14f at 250 using LinearOutSlowInEasing
                })
            }
        }
    }
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

private val DROP = IconPaint.corners(IconShape.DROP).let { (a, b, c, d) -> RoundedCornerShape(topStartPercent = a, topEndPercent = b, bottomEndPercent = c, bottomStartPercent = d) }

private val IconShape.outline: Shape?
    get() = when (this) {
        IconShape.NONE -> null
        IconShape.ROUND -> CircleShape
        IconShape.SQUIRCLE -> RoundedCornerShape(30)
        IconShape.DROP -> DROP
    }

/** Side of the box of an icon as it always was; the size that the user chose applies to it. */
const val ICON_BOX = 52f

/** The icon of an app, with its shape, its badge and the marks of its swipes. [most]: how much larger than usual its place allows. */
@Composable
fun AppIcon(entry: AppEntry, modifier: Modifier = Modifier, marks: Set<Direction> = emptySet(), badge: Boolean = true, most: Float = 1f) {
    val icons = LocalApp.current.icons
    val config = LocalConfig.current
    val style = config.iconStyle
    val version by icons.version.collectAsState()
    val art by produceState(icons.cached(entry, config), version, icons.cacheKey(entry, config)) {
        value = icons.load(entry, config)
    }
    val scale = minOf(style.size / 100f, most)
    val shape = config.shape.outline
    val alpha = style.opacity / 100f
    Box(modifier.size(ICON_BOX.dp * scale), contentAlignment = Alignment.Center) {
        val motion = LocalIconMotion.current
        val picture = art
        val behind = shape.takeIf { picture?.covers != true }
        val side = (if (behind == null) 46.dp else 35.dp) * scale
        if (picture?.halo != null) Image(picture.halo, null, Modifier.requiredSize(side * IconPaint.HALO).graphicsLayer { this.alpha = alpha * if (style.breathes) motion.breath else 1f })
        if (behind != null) Backdrop(behind, style, picture?.color, motion, 50.dp * scale)
        if (picture != null) {
            // Added light needs a surface of its own: under it is the wallpaper.
            Box(if (picture.added && picture.mask != null) Modifier.size(side).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen; this.alpha = alpha } else Modifier) {
                val own = if (picture.added && picture.mask != null) 1f else alpha
                Image(picture.icon, null, Modifier.size(side), alpha = own)
                if (picture.mask != null) Moving(picture.mask, style, picture.added, own, motion, side)
            }
        }
        if (marks.isNotEmpty() && config.swipeMarks) SwipeMarks(marks, scale)
        if (badge) Badge(LocalBadges.current[entry.pkg] ?: 0, Modifier.align(Alignment.TopEnd))
    }
}

/** What is behind an icon. [color]: the one of the icon, once it is known. */
@Composable
private fun Backdrop(shape: Shape, style: IconStyle, color: Int?, motion: IconMotion, side: Dp) {
    val alpha = style.opacity / 100f
    val place = Modifier.size(side)
    when (style.fill) {
        Fill.DARK -> Box(place.background(Color(0x990E1420).run { copy(alpha = this.alpha * alpha) }, shape))
        Fill.GLASS -> Box(place.background(Color.White.copy(alpha = .2f * alpha), shape).border(1.dp, Color.White.copy(alpha = .28f * alpha), shape))
        Fill.SOLID, Fill.LINE -> if (color != null) Box(
            place.drawBehind {
                val first = Color(color)
                val brush = Brush.linearGradient(
                    listOf(first, if (style.ink == Ink.GRADIENT) Color(style.second) else first), turned(IconPaint.FROM, size.width, motion, style), turned(IconPaint.TO, size.width, motion, style),
                )
                if (style.fill == Fill.SOLID) return@drawBehind drawOutline(shape.createOutline(size, layoutDirection, this), brush, alpha)
                val thick = 1.5.dp.toPx()
                inset(thick / 2) { drawOutline(shape.createOutline(size, layoutDirection, this), brush, alpha, Stroke(thick)) }
            },
        )
    }
}

/** A point of the diagonal, at [part] of it, once the gradient has turned. */
private fun turned(part: Float, size: Float, motion: IconMotion, style: IconStyle): Offset {
    val from = (part - .5f) * size
    val angle = if (style.flows) motion.turn * PI.toFloat() / 180 else 0f
    return Offset(size / 2 + from * cos(angle) - from * sin(angle), size / 2 + from * sin(angle) + from * cos(angle))
}

/** The turning gradient, where [mask] lets it through. */
@Composable
private fun Moving(mask: ImageBitmap, style: IconStyle, added: Boolean, alpha: Float, motion: IconMotion, side: Dp) {
    val bitmap = remember(mask) { mask.asAndroidBitmap() }
    val paint = remember(added) { Paint(Paint.FILTER_BITMAP_FLAG).apply { if (added) xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD) } }
    val shader = remember(style.color, style.second) { LinearGradient(IconPaint.FROM, IconPaint.FROM, IconPaint.TO, IconPaint.TO, style.color, style.second, Shader.TileMode.CLAMP) }
    val turn = remember { Matrix() }
    Canvas(Modifier.size(side)) {
        turn.setScale(size.width, size.height)
        turn.postRotate(motion.turn, size.width / 2, size.height / 2)
        shader.setLocalMatrix(turn)
        paint.shader = shader
        paint.alpha = (alpha * 255).toInt()
        drawIntoCanvas { it.nativeCanvas.drawBitmap(bitmap, null, RectF(0f, 0f, size.width, size.height), paint) }
    }
}

/** Small arrows on the sides where a swipe does something. */
@Composable
private fun SwipeMarks(marks: Set<Direction>, scale: Float) = Canvas(Modifier.size((ICON_BOX * scale + 8).dp)) {
    val half = size.width / 2
    val wing = 2.6.dp.toPx()
    marks.forEach { mark ->
        val (dx, dy) = when (mark) {
            Direction.UP -> 0f to -1f
            Direction.DOWN -> 0f to 1f
            Direction.LEFT -> -1f to 0f
            Direction.RIGHT -> 1f to 0f
        }
        val tip = Offset(half + dx * (half - 1.dp.toPx()), half + dy * (half - 1.dp.toPx()))
        for (side in intArrayOf(-1, 1)) {
            drawLine(
                Color.White.copy(alpha = .8f), tip, Offset(tip.x - dx * wing + dy * side * wing, tip.y - dy * wing + dx * side * wing),
                strokeWidth = 1.3.dp.toPx(), cap = StrokeCap.Round,
            )
        }
    }
}

/** What is inside a group or a folder, in small. */
@Composable
fun FourIcons(apps: List<AppEntry>) = Column {
    apps.chunked(2).forEach { row ->
        Row {
            row.forEach {
                Box(Modifier.size(22.dp), Alignment.Center) {
                    // As large as the others whatever their size: there is no room to spare.
                    AppIcon(it, Modifier.requiredSize(ICON_BOX.dp).graphicsLayer { scaleX = .42f; scaleY = .42f }, badge = false)
                }
            }
        }
    }
}

/** A group or a folder, [scale] times as large as usual. */
@Composable
fun BoxOfIcons(apps: List<AppEntry>, scale: Float) = Box(Modifier.size(ICON_BOX.dp * scale), Alignment.Center) {
    Box(
        Modifier.requiredSize(ICON_BOX.dp).then(if (scale == 1f) Modifier else Modifier.graphicsLayer { scaleX = scale; scaleY = scale })
            .background(Color.White.copy(alpha = .2f), RoundedCornerShape(15.dp)),
        Alignment.Center,
    ) { FourIcons(apps) }
}
