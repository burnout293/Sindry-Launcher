package io.github.burnout293.launcher.news

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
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
 * What Sindry News will have to provide is described in docs/SINDRY-NEWS.md.
 */
class NewsRepository(private val context: Context, private val scope: CoroutineScope) {
    private val cache = File(context.cacheDir, "news.json")
    private val format = ListSerializer(Article.serializer())
    private val json = Json { ignoreUnknownKeys = true }
    private var readAt = 0L

    private val _state = MutableStateFlow(NewsState())
    val state: StateFlow<NewsState> = _state.asStateFlow()

    init {
        scope.launch(Dispatchers.IO) {
            val old = try {
                if (cache.exists()) json.decodeFromString(format, cache.readText()) else emptyList()
            } catch (_: Exception) {
                emptyList() // Only a cache: it will be written again.
            }
            _state.update { if (it.articles.isEmpty()) it.copy(articles = old) else it }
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
            val chosen = withContext(Dispatchers.IO) { fromSindryNews() }
            val articles = chosen ?: standard()
            if (articles.isEmpty()) {
                _state.update { it.copy(loading = false, failed = true) }
            } else {
                readAt = now
                _state.value = NewsState(articles, fromSindryNews = chosen != null)
                withContext(Dispatchers.IO) {
                    try {
                        cache.writeText(json.encodeToString(format, articles))
                    } catch (e: IOException) {
                        Log.w(TAG, "News not cached", e)
                    }
                }
            }
        }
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

    /** Null when Sindry News is absent or does not answer. */
    private fun fromSindryNews(): List<Article>? = try {
        context.contentResolver.query(Uri.parse("content://$SINDRY_NEWS.feed/articles"), null, null, null, null)?.use { rows ->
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
        const val SINDRY_NEWS = "io.github.burnout293.news"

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
