package io.github.burnout293.launcher.icons

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.PathParser

/**
 * A one-colour icon of the library, from its text "draw:<set>:<name>;<paths>".
 *
 * The configuration keeps the whole text, not only the name: a chosen icon shows at once, without
 * reading the library, and stays the same whatever later versions of the library contain.
 */
class Drawing private constructor(private val view: Float, private val margin: Float, private val parts: List<Part>) {
    private class Part(val stroke: Boolean, val path: Path)

    /** Fills a square of [size] pixels whose corner is the origin of [canvas]. */
    fun draw(canvas: Canvas, size: Float, color: Int) {
        val scale = size / (view + 2 * margin)
        val saved = canvas.save()
        canvas.scale(scale, scale)
        canvas.translate(margin, margin)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            strokeWidth = STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        parts.forEach {
            paint.style = if (it.stroke) Paint.Style.STROKE else Paint.Style.FILL
            canvas.drawPath(it.path, paint)
        }
        canvas.restoreToCount(saved)
    }

    companion object {
        const val PREFIX = "draw:"

        /** The thickness of the icons of the launcher, on 24. */
        private const val STROKE = 1.5f

        /** Null when [text] is not a drawing, or is damaged: it may come from a backup. */
        fun parse(text: String): Drawing? {
            if (!text.startsWith(PREFIX)) return null
            val head = text.substringBefore(';')
            val body = text.substringAfter(';', "")
            if (body.isEmpty()) return null
            val parts = try {
                body.split('|').map { part ->
                    val path = PathParser().parsePathString(part.drop(1)).toPath().asAndroidPath()
                    path.fillType = if (part[0] == 'E') Path.FillType.EVEN_ODD else Path.FillType.WINDING
                    Part(part[0] == 'S', path)
                }
            } catch (_: RuntimeException) {
                return null
            }
            return when (head.removePrefix(PREFIX).substringBefore(':')) {
                "ph" -> Drawing(256f, 0f, parts)
                // Logos touch the edges of their square, the other icons do not.
                "simple-icons" -> Drawing(24f, 2.2f, parts)
                else -> Drawing(24f, 0f, parts)
            }
        }
    }
}
