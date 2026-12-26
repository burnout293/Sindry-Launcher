package io.github.burnout293.launcher.news

import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

data class NewsState(
    val articles: List<Article> = emptyList(),
    val loading: Boolean = false,
    val failed: Boolean = false,
    /** True when Sindry News supplies the articles. */
    val fromSindryNews: Boolean = false,
)

/**
 * The page on the left. The launcher only displays articles: choosing themes and sources is the
 * job of Sindry News. Until it is installed, a fixed mix of French media is used.
 *
 * What Sindry News provides is described in docs/SINDRY-NEWS.md.
 */
class NewsRepository(private val context: Context, private val scope: CoroutineScope) {
    private val cache = File(context.cacheDir, "news.json")
    private val format = ListSerializer(Article.serializer())
    private val json = Json { ignoreUnknownKeys = true }
    private val link = NewsLink(context)
    private var readAt = 0L
    private var watching = false
    private var again = false

    /** Whether the page is on the screen: changes then show at once, and otherwise wait for it. */
    var visible = false
        set(value) {
            field = value
            if (value) refresh()
        }

    private val _options = MutableStateFlow<NewsOptions?>(null)

    /** What Sindry News lets us change; null without it, or with a version that offers nothing. */
    val options: StateFlow<NewsOptions?> = _options.asStateFlow()

    /** The choices or the articles of Sindry News changed. */
    private val changes = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            reread()
        }
    }

    private val _state = MutableStateFlow(NewsState())
    val state: StateFlow<NewsState> = _state.asStateFlow()

    init {
        scope.launch(Dispatchers.IO) {
            val old = try {
                if (cache.exists()) json.decodeFromString(format, cache.readText()) else emptyList()
            } catch (_: Exception) {
                emptyList() // Only a cache: it will be written again.
            }
            // Sindry News may already have answered, even with nothing: its choice stays.
            _state.update { if (it.articles.isEmpty() && !it.fromSindryNews) it.copy(articles = old) else it }
        }
    }

    val isSindryNewsInstalled: Boolean
        get() = try {
            context.packageManager.getPackageInfo(SINDRY_NEWS, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }

    /** Called when the page appears; [force] when the user asks. */
    fun refresh(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (_state.value.loading || (!force && now - readAt < FRESH_MS && _state.value.articles.isNotEmpty())) return
        _state.update { it.copy(loading = true, failed = false) }
        scope.launch {
            if (force && _options.value?.contains(NewsOptions.REFRESH) == true) scope.within(PATIENCE_MS) { link.ask(NewsOptions.REFRESH, null) }
            val chosen = scope.answerWithin(PATIENCE_MS) { fromSindryNews() }
            if (chosen != null) watch()
            _options.value = if (isSindryNewsInstalled) scope.within(OPTIONS_MS) { link.options() } else null
            val articles = chosen ?: standard()
            if (chosen == null && articles.isEmpty()) {
                _state.update { it.copy(loading = false, failed = true) }
            } else {
                readAt = now
                _state.value = NewsState(articles, fromSindryNews = chosen != null)
                // An empty answer is kept too, or hidden articles would come back at the next start.
                withContext(Dispatchers.IO) {
                    try {
                        cache.writeText(json.encodeToString(format, articles))
                    } catch (e: IOException) {
                        Log.w(TAG, "News not cached", e)
                    }
                }
            }
            if (again) {
                again = false
                reread()
            }
        }
    }

    private fun reread() {
        readAt = 0L
        if (_state.value.loading) again = true else if (visible) refresh()
    }

    /** Asks Sindry News for a change; the articles follow. */
    suspend fun ask(method: String, arg: String? = null, extras: Bundle? = null): NewsAnswer {
        val answer = scope.within(OPTIONS_MS) { link.ask(method, arg, extras) } ?: NewsAnswer(false)
        if (answer.ok && method != NewsOptions.TAGS) reread()
        return answer
    }

    private suspend fun standard(): List<Article> = coroutineScope {
        Rss.mix(STANDARD.map { (source, url) -> async(Dispatchers.IO) { read(source, url) } }.awaitAll())
    }

    private fun read(source: String, address: String): List<Article> {
        val connection = URL(address).openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = 8_000
            connection.readTimeout = 10_000
            connection.setRequestProperty("Accept", "application/rss+xml, application/xml, text/xml")
            if (connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode}")
            connection.inputStream.use { Rss.parse(it, source) }.take(25)
        } catch (e: IOException) {
            Log.w(TAG, "$source: ${e.message}")
            emptyList()
        } finally {
            connection.disconnect()
        }
    }

    private fun watch() {
        if (watching) return
        try {
            context.contentResolver.registerContentObserver(FEED, true, changes)
            watching = true
        } catch (e: SecurityException) {
            Log.w(TAG, "Sindry News cannot be watched", e) // Uninstalled in the meantime, for example.
        }
    }

    /** Null when Sindry News is absent or does not answer. */
    private fun fromSindryNews(): List<Article>? = try {
        context.contentResolver.query(FEED, null, null, null, null)?.use { rows ->
            fun column(name: String) = rows.getColumnIndexOrThrow(name)
            val list = ArrayList<Article>()
            while (rows.moveToNext()) {
                list += Article(
                    title = rows.getString(column("title")), source = rows.getString(column("source")), link = rows.getString(column("link")),
                    time = rows.getLong(column("time")), image = rows.getString(column("image")), theme = rows.getString(column("theme")),
                )
            }
            list
        }
    } catch (e: RuntimeException) {
        Log.w(TAG, "Sindry News did not answer", e)
        null
    }

    companion object {
        private const val TAG = "News"
        private const val FRESH_MS = 15 * 60_000L

        /** Sindry News may take 15 seconds the first time. */
        private const val PATIENCE_MS = 20_000L
        const val SINDRY_NEWS = "io.github.burnout293.news"
        private val FEED: Uri = Uri.parse("content://$SINDRY_NEWS.feed/articles")
        private const val OPTIONS_MS = 5_000L

        /** Where to download Sindry News. Empty until it exists: the invitation then stays hidden. */
        const val SINDRY_NEWS_PAGE = ""

        private val STANDARD = listOf(
            "Franceinfo" to "https://www.francetvinfo.fr/titres.rss",
            "Le Monde" to "https://www.lemonde.fr/rss/une.xml",
            "France 24" to "https://www.france24.com/fr/rss",
            "Le Figaro" to "https://www.lefigaro.fr/rss/figaro_actualites.xml",
        )
    }
}

/** What [read] gives, or null when it takes too long. A question to another app cannot be interrupted, so it is left behind, not waited for. */
internal suspend fun <T> CoroutineScope.within(limit: Long, read: () -> T?): T? {
    val answer = async(Dispatchers.IO) { read() }
    return withTimeoutOrNull(limit) { answer.await() }
}

/** The articles [read] gives, without a link twice (the page needs them to be unique), or null when there is no answer in time. An empty answer is one: everything may be hidden. */
internal suspend fun CoroutineScope.answerWithin(limit: Long, read: () -> List<Article>?): List<Article>? =
    within(limit, read)?.distinctBy { it.link }
