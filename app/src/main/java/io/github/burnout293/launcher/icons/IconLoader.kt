package io.github.burnout293.launcher.icons

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import androidx.core.graphics.drawable.toDrawable
import io.github.burnout293.launcher.apps.AppEntry
import io.github.burnout293.launcher.apps.AppRepository
import io.github.burnout293.launcher.data.Config
import io.github.burnout293.launcher.data.ConfigStore
import io.github.burnout293.launcher.data.Uncovered
import java.io.File
import java.lang.ref.SoftReference
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Draws the icon of each app: from the pack, or made white, grey, or left as it is.
 * Nothing long starts before the home is [shown], and Sindry Icon Pack is only asked once every icon was drawn a first time.
 */
class IconLoader(private val context: Context, private val apps: AppRepository, private val store: ConfigStore, private val scope: CoroutineScope, private val shown: Deferred<Unit>) {
    private val size = (SIZE_DP * context.resources.displayMetrics.density).roundToInt()
    private val cache = object : LruCache<String, ImageBitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }
    // Apart: looking through thousands of drawings must not push the icons of the home out.
    private val previews = object : LruCache<String, ImageBitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }
    private val packs = HashMap<String, IconPack?>()
    private val filters = HashMap<String, PackFilter?>()
    private val notes = PackNotes(File(context.noBackupFilesDir, "packs"))

    /** Every icon was drawn once: what waited may start. */
    private val ready = CompletableDeferred<Unit>()
    private val packLock = Mutex()
    private val filterLock = Mutex()
    private val catalogues = HashMap<String, SoftReference<PackCatalogue>>()
    private val catalogueLock = Mutex()

    // Sindry Icon Pack can draw the apps it does not know. The icon of the app is shown first, then replaced.
    private val sindry = SindryPack(context)
    private val waiting = Channel<Pair<AppEntry, Config>>(Channel.UNLIMITED)
    private val pending: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val refused = ConcurrentHashMap<String, Pair<AppEntry, Config>>()
    private var retries = 0
    private val outlined: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val follows get() = store.config.value.iconPack == SindryPack.PACKAGE

    /** The home is always shown in the end; if not seen, nothing must wait for it forever. */
    private suspend fun patiently(wait: suspend () -> Unit) = withTimeoutOrNull(60_000) { wait() }

    private fun installed(pkg: String) = runCatching { context.packageManager.getPackageInfo(pkg, 0) }.isSuccess

    /** The day of the month, and the icons shown that follow it with the day they were drawn for. */
    internal var today: () -> Int = { LocalDate.now().dayOfMonth }
    private val dated = ConcurrentHashMap<String, Int>()

    private val _version = MutableStateFlow(0)

    /** Grows when icons already shown must be drawn again. */
    val version: StateFlow<Int> = _version.asStateFlow()

    init {
        scope.launch {
            apps.changed.collect { pkg ->
                cache.snapshot().keys.filter { it.startsWith("$pkg/") }.forEach(cache::remove)
                // Any other app waits for its new entry: the old one points to a file already deleted.
                val isPack = packLock.withLock { (pkg in packs).also { packs.remove(pkg) } }
                if (isPack) filterLock.withLock { filters.remove(pkg) }
                withContext(Dispatchers.IO) {
                    notes.forgetOutlines(pkg.takeIf { it != SindryPack.PACKAGE })
                    if (isPack) notes.tidy(::installed)
                }
                catalogueLock.withLock { catalogues.remove(pkg) }
                if (isPack) forget()
                if (pkg == SindryPack.PACKAGE && follows && ready.isCompleted) askPack()
            }
        }
        scope.launch {
            ready.await()
            refreshFilter()
            launch(Dispatchers.IO) { for ((app, config) in waiting) outline(app, config) }
            store.config.map { it.iconPack }.distinctUntilChanged().collect { retries = 0; if (it == SindryPack.PACKAGE) askPack() }
        }
        // Drawn ahead of time, so that the drawer opens complete.
        scope.launch(Dispatchers.Default) {
            patiently { shown.await() }
            apps.apps.filterNotNull().collect { list ->
                list.forEach { load(it, store.config.value) }
                ready.complete(Unit)
            }
        }
    }

    /** The date may have changed: only the icons that show another day are drawn again. */
    fun checkDay() {
        val day = today()
        val old = dated.filterValues { it != day }.keys
        if (old.isEmpty()) return
        for (key in old) {
            dated.remove(key)
            cache.remove(key)
        }
        _version.update { it + 1 }
    }

    /** Every icon must be drawn again. */
    private fun forget() {
        cache.evictAll()
        previews.evictAll()
        pending.clear()
        refused.clear()
        outlined.clear()
        _version.update { it + 1 }
    }

    /** Asks Sindry Icon Pack for what was decided there, without making the home wait. [told]: it said that something changed. */
    private fun askPack(told: Boolean = false) {
        scope.launch {
            val changed = withContext(Dispatchers.IO) {
                sindry.watch {
                    retries = 0
                    askPack(told = true)
                }
                sindry.refresh().also { if (told) notes.forgetOutlines() }
            }
            if (changed || told) forget()
            if (sindry.silent) return@launch askLater()
            // Those it had no time to draw.
            refused.values.toList().also { refused.clear() }.forEach { if (pending.add(cacheKey(it.first, it.second))) waiting.trySend(it) }
        }
    }

    /** It took too long: perhaps the phone was busy. A few more tries, then not before the next change. */
    private fun askLater() {
        if (retries++ >= 3) return
        scope.launch {
            delay(60_000)
            if (follows) askPack()
        }
    }

    private fun outline(app: AppEntry, config: Config) {
        val key = cacheKey(app, config)
        if (key !in pending) return
        val png = sindry.outline(component(app))
        val picture = png?.let(::decoded)
        // Forgotten in the meantime: what comes is too old.
        if (!pending.remove(key)) return
        if (picture == null) {
            refused[key] = app to config
            if (sindry.silent && pending.isEmpty()) scope.launch { askLater() }
        } else {
            packs[SindryPack.PACKAGE]?.let { notes.keepOutline(component(app), version(app), it.stamp, png) }
            cache.put(key, shadowed(picture).asImageBitmap())
            outlined += key
        }
        // Not one by one: each time, all the icons on the screen look at what they have.
        if (pending.isEmpty() || pending.size % 8 == 0) _version.update { it + 1 }
    }

    private fun component(app: AppEntry) = "${app.pkg}/${app.component.className}"

    /** The apps of the phone itself keep their place when Android is updated. */
    private fun version(app: AppEntry) = "${app.source}|${Build.TIME}"

    private fun decoded(png: ByteArray): Bitmap? = BitmapFactory.decodeByteArray(png, 0, png.size)?.let { plainBitmap(it.toDrawable(context.resources), size) }

    /** Whether the icon shown is the provisional drawing of Sindry Icon Pack. */
    fun isOutline(app: AppEntry, config: Config) = cacheKey(app, config) in outlined

    private fun recipe(app: AppEntry, config: Config): String = config.iconOverrides[app.key] ?: "${config.iconPack}|${config.uncovered}"

    private fun cacheKey(app: AppEntry, config: Config) = "${app.key}|${app.source}|${recipe(app, config)}"

    fun cached(app: AppEntry, config: Config): ImageBitmap? = cache.get(cacheKey(app, config))

    suspend fun load(app: AppEntry, config: Config): ImageBitmap = cached(app, config) ?: withContext(Dispatchers.Default) {
        val key = cacheKey(app, config)
        val day = today()
        val (picture, mayImprove, followsDay, provisional) = draw(app, config, day)
        val icon = shadowed(picture).asImageBitmap()
        if (provisional) outlined += key else outlined -= key
        cache.put(key, icon)
        if (followsDay) {
            dated[key] = day
            // Midnight passed while it was drawn.
            if (day != today()) checkDay()
        }
        if (mayImprove && !refused.containsKey(key) && sindry.known.outlines && pending.add(key)) waiting.trySend(app to config)
        icon
    }

    suspend fun pack(pkg: String): IconPack? = packLock.withLock {
        packs[pkg] ?: if (pkg in packs) null else withContext(Dispatchers.IO) { IconPacks.open(context, pkg) }.also { packs[pkg] = it }
    }

    /**
     * What [pack] has for the apps of the phone, sure to know about [app]. While the home is being drawn, what was noted
     * the last time is enough, even if the pack or the apps changed since: [refreshFilter] comes next.
     */
    private suspend fun filter(pack: IconPack, app: String): PackFilter? = filterLock.withLock {
        val known = filters[pack.pkg] ?: withContext(Dispatchers.IO) { notes.filter(pack.pkg) }?.also { filters[pack.pkg] = it }
        when {
            known != null && ((known.stamp == pack.stamp && app in known.apps) || !ready.isCompleted) -> known
            known == null && pack.pkg in filters -> null
            else -> {
                patiently { shown.await() }
                learn(pack, known?.apps.orEmpty() + app)
            }
        }
    }

    private suspend fun learn(pack: IconPack, more: Set<String> = emptySet()): PackFilter? = withContext(Dispatchers.IO) {
        IconPacks.filter(pack, apps.apps.value.orEmpty().mapTo(HashSet()) { it.pkg } + more)?.also { notes.keep(pack.pkg, it) }
    }.also { filters[pack.pkg] = it }

    /** The pack or the apps may have changed while the launcher was not running. */
    private suspend fun refreshFilter() {
        val pack = store.config.value.iconPack.takeIf { it.isNotEmpty() }?.let { pack(it) }
        withContext(Dispatchers.IO) { notes.tidy(::installed) }
        val changed = pack != null && filterLock.withLock {
            val known = filters[pack.pkg]
            val there = apps.apps.value.orEmpty().mapTo(HashSet()) { it.pkg }
            if (known == null || (known.stamp == pack.stamp && known.apps.containsAll(there))) return@withLock false
            if (pack.pkg == SindryPack.PACKAGE && known.stamp != pack.stamp) withContext(Dispatchers.IO) { notes.forgetOutlines() }
            val now = learn(pack)
            // The drawings themselves may be new as well.
            now == null || now.stamp != known.stamp || now.icons.any { known.icons[it.key] != it.value } || now.days.any { known.days[it.key] != it.value }
        }
        if (changed) forget()
    }

    /** What the pack lets the user choose, read once and kept while there is room. */
    suspend fun catalogue(pkg: String): PackCatalogue? = catalogueLock.withLock {
        catalogues[pkg]?.get() ?: withContext(Dispatchers.IO) { IconPacks.catalogue(context, pkg) }?.also { catalogues[pkg] = SoftReference(it) }
    }

    /** An icon of a pack, for the picker. */
    suspend fun preview(pack: IconPack, name: String): ImageBitmap? = withContext(Dispatchers.Default) {
        val key = "${pack.pkg}/$name"
        previews.get(key) ?: pack.drawable(name)?.let { plainBitmap(it, size).asImageBitmap() }?.also { previews.put(key, it) }
    }

    /** [mayImprove]: Sindry Icon Pack may still have something better, it is asked afterwards. [followsDay]: another one tomorrow. */
    private data class Drawn(val picture: Bitmap, val mayImprove: Boolean = false, val followsDay: Boolean = false, val provisional: Boolean = false)

    private suspend fun draw(app: AppEntry, config: Config, day: Int): Drawn {
        var chosen = config.iconOverrides[app.key]
        chosen?.let(Drawing::parse)?.let { return Drawn(drawingBitmap(it)) }
        if (chosen?.startsWith("pack:") == true) {
            chosen.removePrefix("pack:").let { pack(it.substringBefore('/'))?.drawable(it.substringAfter('/')) }?.let { return Drawn(plainBitmap(it, size)) }
            // The pack left, or renamed its drawing: back to the usual icon.
            chosen = null
        }
        val pack = if (chosen == null && config.iconPack.isNotEmpty()) pack(config.iconPack) else null
        val filter = pack?.let { filter(it, app.pkg) }
        val followsDay = filter?.followsDay(app.pkg, app.component.className) == true
        val isSindry = pack?.pkg == SindryPack.PACKAGE
        if (pack != null) filter?.namesFor(app.pkg, app.component.className, day, if (isSindry) sindry.known.icons else emptyMap())?.firstNotNullOfOrNull(pack::drawable)?.let { return Drawn(plainBitmap(it, size), followsDay = followsDay) }
        if (isSindry && config.uncovered == Uncovered.WHITE && sindry.known.outlines) {
            notes.outlineOf(component(app), version(app), pack.stamp)?.let(::decoded)?.let { return Drawn(it, followsDay = followsDay, provisional = true) }
        }
        return Drawn(without(app, chosen ?: config.uncovered.name), isSindry && config.uncovered == Uncovered.WHITE, followsDay)
    }

    /** The app's own icon, in the way the user wants. */
    private fun without(app: AppEntry, way: String): Bitmap {
        val original = app.info.getIcon(context.resources.displayMetrics.densityDpi * 2) ?: context.packageManager.defaultActivityIcon
        return when (way) {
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
