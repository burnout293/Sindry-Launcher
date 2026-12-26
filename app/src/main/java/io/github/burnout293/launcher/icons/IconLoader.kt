package io.github.burnout293.launcher.icons

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import io.github.burnout293.launcher.apps.AppEntry
import io.github.burnout293.launcher.apps.AppRepository
import io.github.burnout293.launcher.data.Config
import io.github.burnout293.launcher.data.ConfigStore
import io.github.burnout293.launcher.data.Uncovered
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Draws the icon of each app: from the pack, or made white, grey, or left as it is. */
class IconLoader(private val context: Context, apps: AppRepository, private val store: ConfigStore, scope: CoroutineScope) {
    private val size = (SIZE_DP * context.resources.displayMetrics.density).roundToInt()
    private val cache = object : LruCache<String, ImageBitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }
    private val packs = HashMap<String, IconPack?>()
    private val packLock = Mutex()

    private val _version = MutableStateFlow(0)

    /** Grows when icons already shown must be drawn again. */
    val version: StateFlow<Int> = _version.asStateFlow()

    init {
        scope.launch {
            apps.changed.collect { pkg ->
                cache.snapshot().keys.filter { it.startsWith("$pkg/") }.forEach(cache::remove)
                // Any other app waits for its new entry: the old one points to a file already deleted.
                val isPack = packLock.withLock { (pkg in packs).also { packs.remove(pkg) } }
                if (isPack) {
                    cache.evictAll()
                    _version.update { it + 1 }
                }
            }
        }
        // Drawn ahead of time, so that the drawer opens complete.
        scope.launch(Dispatchers.Default) {
            apps.apps.collect { list -> list?.forEach { load(it, store.config.value) } }
        }
    }

    private fun recipe(app: AppEntry, config: Config): String = config.iconOverrides[app.key] ?: "${config.iconPack}|${config.uncovered}"

    private fun cacheKey(app: AppEntry, config: Config) = "${app.key}|${app.source}|${recipe(app, config)}"

    fun cached(app: AppEntry, config: Config): ImageBitmap? = cache.get(cacheKey(app, config))

    suspend fun load(app: AppEntry, config: Config): ImageBitmap = cached(app, config) ?: withContext(Dispatchers.Default) {
        shadowed(draw(app, config)).asImageBitmap().also { cache.put(cacheKey(app, config), it) }
    }

    suspend fun pack(pkg: String): IconPack? = packLock.withLock {
        if (pkg !in packs) packs[pkg] = withContext(Dispatchers.IO) { IconPacks.load(context, pkg) }
        packs[pkg]
    }

    /** An icon of a pack, for the picker. */
    suspend fun preview(pack: IconPack, name: String): ImageBitmap? = withContext(Dispatchers.Default) {
        val key = "preview:${pack.pkg}/$name"
        cache.get(key) ?: pack.drawable(name)?.let { plainBitmap(it, size).asImageBitmap() }?.also { cache.put(key, it) }
    }

    private suspend fun draw(app: AppEntry, config: Config): Bitmap {
        val chosen = config.iconOverrides[app.key]
        val fromPack = when {
            chosen == null -> config.iconPack.takeIf { it.isNotEmpty() }?.let { pack(it) }?.let { pack ->
                pack.nameFor(app.pkg, app.component.className)?.let(pack::drawable)
            }
            chosen.startsWith("pack:") -> chosen.removePrefix("pack:").let { pack(it.substringBefore('/'))?.drawable(it.substringAfter('/')) }
            else -> null
        }
        chosen?.let(Drawing::parse)?.let { return drawingBitmap(it) }
        if (fromPack != null) return plainBitmap(fromPack, size)
        val original = app.info.getIcon(context.resources.displayMetrics.densityDpi * 2) ?: context.packageManager.defaultActivityIcon
        return when (chosen ?: config.uncovered.name) {
            "original", Uncovered.ORIGINAL.name -> badged(plainBitmap(original, size, INSET), app)
            "gray", Uncovered.GRAY.name -> grayBitmap(original)
            else -> whiteBitmap(original) ?: grayBitmap(original)
        }
    }

    /** A soft shadow, so that white line icons stay readable on a bright wallpaper. */
    private fun shadowed(icon: Bitmap): Bitmap {
        val bitmap = createBitmap(size, size)
        val canvas = Canvas(bitmap)
        val offset = IntArray(2)
        val shade = icon.extractAlpha(Paint().apply { maskFilter = BlurMaskFilter(size * .045f, BlurMaskFilter.Blur.NORMAL) }, offset)
        canvas.drawBitmap(shade, offset[0].toFloat(), offset[1] + size * .012f, Paint().apply { color = Color.argb(120, 0, 0, 0) })
        canvas.drawBitmap(icon, 0f, 0f, null)
        return bitmap
    }

    private fun badged(bitmap: Bitmap, app: AppEntry): Bitmap {
        // Marks the apps of a work profile, as Android does.
        val drawable = android.graphics.drawable.BitmapDrawable(context.resources, bitmap)
        return plainBitmap(context.packageManager.getUserBadgedIcon(drawable, app.user), size)
    }

    private fun plainBitmap(drawable: Drawable, size: Int, inset: Float = 0f): Bitmap {
        val bitmap = createBitmap(size, size)
        val margin = (size * inset).roundToInt()
        drawable.setBounds(margin, margin, size - margin, size - margin)
        drawable.draw(Canvas(bitmap))
        return bitmap
    }

    private fun grayBitmap(drawable: Drawable): Bitmap {
        val color = plainBitmap(drawable, size, INSET)
        val bitmap = createBitmap(size, size)
        val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) }) }
        Canvas(bitmap).drawBitmap(color, 0f, 0f, paint)
        return bitmap
    }

    private fun drawingBitmap(drawing: Drawing): Bitmap {
        val bitmap = createBitmap(size, size)
        val margin = size * (1 - DRAWING) / 2
        Canvas(bitmap).apply { translate(margin, margin) }.also { drawing.draw(it, size * DRAWING, Color.WHITE) }
        return bitmap
    }

    /** The one-colour drawing that apps provide since Android 13, enlarged to the size of the pack's icons. */
    private fun whiteBitmap(drawable: Drawable): Bitmap? {
        if (Build.VERSION.SDK_INT < 33 || drawable !is AdaptiveIconDrawable) return null
        val mark = drawable.monochrome ?: return null
        val probe = plainBitmap(mark, PROBE)
        val pixels = IntArray(PROBE * PROBE).also { probe.getPixels(it, 0, PROBE, 0, 0, PROBE, PROBE) }
        val box = Rect(PROBE, PROBE, 0, 0)
        for (i in pixels.indices) if (Color.alpha(pixels[i]) > 24) {
            box.left = min(box.left, i % PROBE)
            box.right = max(box.right, i % PROBE + 1)
            box.top = min(box.top, i / PROBE)
            box.bottom = max(box.bottom, i / PROBE + 1)
        }
        if (box.isEmpty) return null
        val scale = size * GLYPH / max(box.width(), box.height()).toFloat()
        val whole = (PROBE * scale).roundToInt()
        val left = (size / 2f - box.exactCenterX() * scale).roundToInt()
        val top = (size / 2f - box.exactCenterY() * scale).roundToInt()
        val bitmap = createBitmap(size, size)
        mark.mutate().colorFilter = PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN)
        mark.setBounds(left, top, left + whole, top + whole)
        mark.draw(Canvas(bitmap))
        return bitmap
    }

    private companion object {
        const val SIZE_DP = 46
        const val PROBE = 108
        const val GLYPH = 0.72f

        /** Icons of the library have a small margin of their own: they end up as large as the white ones. */
        const val DRAWING = 0.86f
        const val INSET = 0.07f
    }
}
