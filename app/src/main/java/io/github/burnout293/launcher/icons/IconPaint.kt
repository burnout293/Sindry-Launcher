package io.github.burnout293.launcher.icons

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import io.github.burnout293.launcher.data.Colored
import io.github.burnout293.launcher.data.Fill
import io.github.burnout293.launcher.data.IconShape
import io.github.burnout293.launcher.data.IconStyle
import io.github.burnout293.launcher.data.Ink
import kotlin.math.roundToInt

/** An icon ready to be put on the screen. What moves by itself is apart, so that nothing is drawn again while it does. */
class IconArt(
    val icon: ImageBitmap,
    /** Light around the icon, on a square [IconPaint.HALO] times as large. */
    val halo: ImageBitmap? = null,
    /** Where the turning gradient shows. */
    val mask: ImageBitmap? = null,
    /** The gradient is added to [icon], which holds the light parts; otherwise it is laid over it. */
    val added: Boolean = false,
    /** Of what is behind the icon, when it has a colour. */
    val color: Int = Color.WHITE,
    /** The icon had colours of its own. */
    val colored: Boolean = false,
    /** It covers the whole shape behind it. */
    val covers: Boolean = false,
)

/** Gives icons the style that the user chose. [color] and [second] are the ones for this icon. */
class IconPaint(private val style: IconStyle, private val shape: IconShape, private val color: Int, private val second: Int) {
    private val gradient = style.ink == Ink.GRADIENT
    private val solid = style.fill == Fill.SOLID && shape != IconShape.NONE

    fun paint(picture: Bitmap): IconArt {
        val size = picture.width
        val white = isWhite(picture)
        val painted = style.ink != Ink.AS_IS
        val tinted = !white && painted && (style.colored == Colored.TINT || style.colored == Colored.OUTLINE)
        // One colour, where the icon is.
        val flat = if (white) painted || solid else painted && style.colored == Colored.FLAT
        val moves = style.flows && (tinted || flat && !solid)

        val under = createBitmap(size, size)
        val canvas = Canvas(under)
        // On a solid shape it would only blur the dark lines.
        if (style.shadow && !(solid && flat)) canvas.drawShadow(picture)
        if (style.relief) canvas.drawRelief(picture)
        var mask: Bitmap? = null
        when {
            flat && moves -> mask = picture.extractAlpha()
            flat -> canvas.drawBitmap(flat(picture), 0f, 0f, null)
            tinted && moves -> {
                val (light, part) = tintParts(picture)
                canvas.drawBitmap(light, 0f, 0f, null)
                mask = part
            }
            tinted -> canvas.drawBitmap(tint(picture), 0f, 0f, null)
            else -> canvas.drawBitmap(picture, 0f, 0f, null)
        }
        val halo = if (style.halo) halo(picture, if (solid || painted) color else if (white) Color.WHITE else legible(dominant(picture)), solid && !tinted) else null
        return IconArt(under.asImageBitmap(), halo?.asImageBitmap(), mask?.asImageBitmap(), added = tinted, color, colored = !white, covers = tinted && solid)
    }

    private fun shader(size: Float) = LinearGradient(size * FROM, size * FROM, size * TO, size * TO, color, second, Shader.TileMode.CLAMP)

    private fun flat(picture: Bitmap): Bitmap {
        val size = picture.width
        val bitmap = createBitmap(size, size)
        val canvas = Canvas(bitmap)
        canvas.drawBitmap(picture, 0f, 0f, null)
        val paint = Paint().apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            if (solid) this.color = over(this@IconPaint.color, if (gradient) second else this@IconPaint.color)
            else if (gradient) shader = shader(size.toFloat()) else this.color = this@IconPaint.color
        }
        canvas.drawPaint(paint)
        return bitmap
    }

    private fun Canvas.drawRelief(picture: Bitmap) {
        val alpha = picture.extractAlpha()
        val unit = picture.width / 48f
        drawBitmap(alpha, .9f * unit, unit, Paint().apply { color = Color.argb(140, 0, 0, 0) })
        drawBitmap(alpha, -.6f * unit, -.7f * unit, Paint().apply { color = Color.argb(128, 255, 255, 255) })
    }

    /** Drawn half as large as it shows: it is only a blur. */
    private fun halo(picture: Bitmap, color: Int, fromShape: Boolean): Bitmap {
        val icon = picture.width / 2f
        val side = (icon * HALO).roundToInt()
        val shapeAlone = createBitmap(side, side)
        val at = (side - icon) / 2f
        Canvas(shapeAlone).run {
            // The light comes from the coloured shape when there is one.
            if (fromShape) drawPath(outline(shape, side / 2f, icon * SHAPE / 2), Paint(Paint.ANTI_ALIAS_FLAG))
            else drawBitmap(picture, Matrix().apply { setScale(.5f, .5f); postTranslate(at, at) }, Paint(Paint.FILTER_BITMAP_FLAG))
        }
        val halo = createBitmap(side, side)
        val canvas = Canvas(halo)
        val paint = Paint().apply { if (gradient) shader = shader(side.toFloat()) else this.color = color }
        val glow = style.glow * icon / 46f
        for ((radius, times) in listOf(1.1f to 2, .35f to 1)) {
            val offset = IntArray(2)
            val blur = shapeAlone.extractAlpha(Paint().apply { maskFilter = BlurMaskFilter(radius * glow, BlurMaskFilter.Blur.NORMAL) }, offset)
            repeat(times) { canvas.drawBitmap(blur, offset[0].toFloat(), offset[1].toFloat(), paint) }
        }
        return halo
    }

    /**
     * The colour in the place of those of [picture]. Its light and dark are read on a scale that goes from a dark tone
     * of the colour, through the colour, to a light tone: nothing is left of the hues it had.
     */
    private fun tint(picture: Bitmap): Bitmap = eachPixel(picture) { alpha, light, x, y ->
        val step = (light * 255).roundToInt()
        val base = colorAt(x, y, picture.width)
        fun channel(value: Int) = (value * PART[step] + 255 * PALE[step]).roundToInt().coerceIn(0, 255)
        Color.argb(alpha, channel(Color.red(base)), channel(Color.green(base)), channel(Color.blue(base)))
    }

    /** The same for a colour that will move: the light parts, and how much of the colour comes over each point. */
    private fun tintParts(picture: Bitmap): Pair<Bitmap, Bitmap> {
        val light = eachPixel(picture) { alpha, value, _, _ -> (PALE[(value * 255).roundToInt()] * 255).roundToInt().let { Color.argb(alpha, it, it, it) } }
        val part = eachPixel(picture) { alpha, value, _, _ -> Color.argb((alpha * PART[(value * 255).roundToInt()]).roundToInt(), 0, 0, 0) }
        return light to part.extractAlpha()
    }

    private fun colorAt(x: Int, y: Int, size: Int): Int {
        if (!gradient) return color
        val along = (((x + y) / 2f / size - FROM) / (TO - FROM)).coerceIn(0f, 1f)
        fun mix(a: Int, b: Int) = (a + (b - a) * along).roundToInt()
        return Color.rgb(mix(Color.red(color), Color.red(second)), mix(Color.green(color), Color.green(second)), mix(Color.blue(color), Color.blue(second)))
    }

    private inline fun eachPixel(picture: Bitmap, change: (alpha: Int, light: Float, x: Int, y: Int) -> Int): Bitmap {
        val size = picture.width
        val pixels = IntArray(size * size).also { picture.getPixels(it, 0, size, 0, 0, size, size) }
        val levels = Levels.of(pixels)
        for (i in pixels.indices) {
            val alpha = pixels[i] ushr 24
            if (alpha != 0) pixels[i] = change(alpha, levels.at(light(pixels[i])), i % size, i / size)
        }
        return createBitmap(size, size).also { it.setPixels(pixels, 0, size, 0, 0, size, size) }
    }

    /** How light each grey of an icon becomes, so that a dark icon is not left black, nor a pale one white. */
    class Levels(private val low: Float, private val middle: Float, private val high: Float) {
        private val target = .36f + .22f * middle
        private val down = if (middle > low) minOf(target / (middle - low), STEEP) else 0f
        private val up = if (high > middle) minOf((1 - target) / (high - middle), STEEP) else 0f

        fun at(light: Float): Float = (target + (light - middle) * if (light < middle) down else up).coerceIn(0f, 1f)

        companion object {
            /** Contrasts are never stretched more than this: noise would show. */
            private const val STEEP = 1.7f

            fun of(pixels: IntArray): Levels {
                val counts = IntArray(256)
                var all = 0
                for (pixel in pixels) if (pixel ushr 24 > 127) {
                    counts[(light(pixel) * 255).roundToInt()]++
                    all++
                }
                if (all == 0) return Levels(0f, .5f, 1f)
                fun below(share: Float): Float {
                    var seen = 0
                    for (i in counts.indices) {
                        seen += counts[i]
                        if (seen >= all * share) return i / 255f
                    }
                    return 1f
                }
                return Levels(below(.02f), below(.5f), below(.98f))
            }
        }
    }

    companion object {
        /** Size of the square of the halo, for an icon of 1. */
        const val HALO = 1.9f

        /** Size of the shape compared to the icon on it: 50 for 35. */
        private const val SHAPE = 50f / 35

        // Ends of the gradient, on the diagonal.
        const val FROM = 4f / 48
        const val TO = 44f / 48

        // From dark to light: how much of the colour, and how much white.
        private val PART = scale(.28f, .72f, .75f, .1f)
        private val PALE = scale(0f, 0f, .25f, .9f)

        private fun scale(vararg steps: Float) = FloatArray(256) {
            val at = it / 255f * (steps.size - 1)
            val step = at.toInt().coerceAtMost(steps.size - 2)
            steps[step] + (steps[step + 1] - steps[step]) * (at - step)
        }

        /** Red counts for more than the eye says: red icons are not dark ones. */
        private fun light(pixel: Int) = (Color.red(pixel) * .42f + Color.green(pixel) * .46f + Color.blue(pixel) * .12f) / 255f

        /** How bright a colour looks. */
        fun bright(color: Int) = (Color.red(color) * .3f + Color.green(color) * .59f + Color.blue(color) * .11f) / 255f

        /** What can be read over a shape that goes from [color] to [second]. */
        fun over(color: Int, second: Int = color) = if ((bright(color) + bright(second)) / 2 > .55f) 0xFF141A24.toInt() else Color.WHITE

        /** A soft shadow, so that white line icons stay readable on a bright wallpaper. */
        fun Canvas.drawShadow(icon: Bitmap) {
            val size = icon.width
            val offset = IntArray(2)
            val shade = icon.extractAlpha(Paint().apply { maskFilter = BlurMaskFilter(size * .045f, BlurMaskFilter.Blur.NORMAL) }, offset)
            drawBitmap(shade, offset[0].toFloat(), offset[1] + size * .012f, Paint().apply { color = Color.argb(120, 0, 0, 0) })
        }

        /** Line icons are white and nothing else. */
        fun isWhite(picture: Bitmap): Boolean {
            val size = picture.width
            val row = IntArray(size)
            for (y in 0 until size) {
                picture.getPixels(row, 0, size, 0, y, size, 1)
                // Where it is hardly there, a pixel does not keep its exact colour.
                for (pixel in row) if (pixel ushr 24 > 96 && (Color.red(pixel) < 235 || Color.green(pixel) < 235 || Color.blue(pixel) < 235)) return false
            }
            return true
        }

        /** The colour that says most about [picture]: the strongest hue, or its grey when it has none. */
        fun dominant(picture: Bitmap): Int {
            val size = picture.width
            val pixels = IntArray(size * size).also { picture.getPixels(it, 0, size, 0, 0, size, size) }
            val weights = FloatArray(HUES)
            val sums = Array(HUES) { FloatArray(3) }
            val hsv = FloatArray(3)
            var grey = 0f
            var all = 0
            for (pixel in pixels) {
                if (pixel ushr 24 < 128) continue
                Color.colorToHSV(pixel, hsv)
                all++
                grey += hsv[2]
                val weight = hsv[1] * hsv[2]
                if (weight < .12f) continue
                val hue = (hsv[0] / 360 * HUES).toInt().coerceIn(0, HUES - 1)
                weights[hue] += weight
                sums[hue][0] += Color.red(pixel) * weight
                sums[hue][1] += Color.green(pixel) * weight
                sums[hue][2] += Color.blue(pixel) * weight
            }
            val best = weights.indices.maxBy { weights[it] }
            if (all == 0 || weights[best] < all * .02f) return (if (all == 0) 200 else (grey / all * 255).roundToInt()).let { Color.rgb(it, it, it) }
            return sums[best].map { (it / weights[best]).roundToInt().coerceIn(0, 255) }.let { (r, g, b) -> Color.rgb(r, g, b) }
        }

        private const val HUES = 18

        /** [color] with white added until it can be read on a dark background; its hue does not change. */
        fun legible(color: Int): Int {
            val now = bright(color)
            if (now >= READABLE) return color
            val white = (READABLE - now) / (1 - now)
            fun lighter(value: Int) = (value + (255 - value) * white).roundToInt()
            return Color.rgb(lighter(Color.red(color)), lighter(Color.green(color)), lighter(Color.blue(color)))
        }

        private const val READABLE = .56f

        /** The colours for icons over a wallpaper whose main ones are [colors]: light over a dark picture, dark over a [light] one. */
        fun over(colors: List<Int>, light: Boolean): List<Int> = colors.map { color ->
            val hsv = FloatArray(3).also { Color.colorToHSV(color, it) }
            // A grey picture gives grey icons, not a hue made up from nothing.
            val strength = if (hsv[1] * hsv[2] < .04f) 0f else (hsv[1] * 1.6f).coerceIn(.25f, 1f)
            Color.HSVToColor(if (light) floatArrayOf(hsv[0], strength * .85f, .42f) else floatArrayOf(hsv[0], strength * .42f, 1f))
        }

        /** The corners of each shape, in percent of its side: top left, top right, bottom right, bottom left. */
        fun corners(shape: IconShape): IntArray = when (shape) {
            IconShape.NONE -> intArrayOf(0, 0, 0, 0)
            IconShape.ROUND -> intArrayOf(50, 50, 50, 50)
            IconShape.SQUIRCLE -> intArrayOf(30, 30, 30, 30)
            IconShape.DROP -> intArrayOf(50, 50, 50, 18)
        }

        private fun outline(shape: IconShape, middle: Float, half: Float) = Path().apply {
            val radii = corners(shape).flatMap { listOf(it * half / 50, it * half / 50) }.toFloatArray()
            addRoundRect(middle - half, middle - half, middle + half, middle + half, radii, Path.Direction.CW)
        }
    }
}
