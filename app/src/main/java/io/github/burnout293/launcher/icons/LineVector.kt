package io.github.burnout293.launcher.icons

import android.content.res.Resources
import android.content.res.XmlResourceParser
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.Log
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.PathParser
import java.io.IOException
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException

/** An icon made of lines, read from its resource: Android draws those, but does not let one choose their thickness. */
class LineVector private constructor(private val view: Float, private val parts: List<Part>) {
    private class Part(val path: Path, val width: Float, val filled: Boolean)

    /** Fills a square of [size] pixels. Lines that were [usual] thick become [stroke] thick, and the others follow. */
    fun draw(canvas: Canvas, size: Float, stroke: Float, usual: Float) {
        val saved = canvas.save()
        canvas.scale(size / view, size / view)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        for (part in parts) {
            // Dots grow with the lines, but never vanish.
            paint.strokeWidth = if (part.filled) maxOf(0f, stroke - usual) else part.width * stroke / usual
            paint.style = if (!part.filled) Paint.Style.STROKE else if (paint.strokeWidth > 0) Paint.Style.FILL_AND_STROKE else Paint.Style.FILL
            canvas.drawPath(part.path, paint)
        }
        canvas.restoreToCount(saved)
    }

    companion object {
        private const val ANDROID = "http://schemas.android.com/apk/res/android"

        /** Null when the drawing holds anything but lines and dots of this [color]: it is then left to Android. */
        fun read(resources: Resources, id: Int, color: Int = Color.WHITE): LineVector? = try {
            resources.getXml(id).use { read(it, color) }
        } catch (_: Resources.NotFoundException) {
            null
        } catch (e: IOException) {
            null.also { Log.w("LineVector", "Drawing not readable", e) }
        } catch (e: XmlPullParserException) {
            null.also { Log.w("LineVector", "Drawing not readable", e) }
        } catch (e: IllegalArgumentException) {
            null.also { Log.w("LineVector", "Drawing not readable", e) }
        }

        private fun read(parser: XmlResourceParser, color: Int): LineVector? {
            var view = 0f
            val parts = ArrayList<Part>()
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType != XmlPullParser.START_TAG) continue
                when (parser.name) {
                    "vector" -> {
                        view = parser.getAttributeFloatValue(ANDROID, "viewportWidth", 0f)
                        if (view != parser.getAttributeFloatValue(ANDROID, "viewportHeight", -1f)) return null
                    }
                    "path" -> {
                        val path = PathParser().parsePathString(parser.getAttributeValue(ANDROID, "pathData") ?: return null).toPath().asAndroidPath()
                        val width = parser.getAttributeFloatValue(ANDROID, "strokeWidth", 0f)
                        val filled = parser.getAttributeValue(ANDROID, "fillColor") != null
                        if (filled == width > 0 || parser.getAttributeIntValue(ANDROID, if (filled) "fillColor" else "strokeColor", 0) != color) return null
                        parts += Part(path, width, filled)
                    }
                    else -> return null
                }
            }
            return if (view > 0 && parts.isNotEmpty()) LineVector(view, parts) else null
        }
    }
}
