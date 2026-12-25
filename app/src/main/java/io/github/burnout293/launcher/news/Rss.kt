package io.github.burnout293.launcher.news

import java.io.InputStream
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.xml.parsers.SAXParserFactory
import kotlinx.serialization.Serializable
import org.xml.sax.Attributes
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler

@Serializable
data class Article(
    val title: String,
    val source: String,
    val link: String,
    val time: Long,
    val image: String? = null,
    /** Theme given by Sindry News; the standard feed has none. */
    val theme: String? = null,
)

/** Reads RSS and Atom, which news sites write in many ways. */
object Rss {
    fun parse(stream: InputStream, source: String): List<Article> {
        val handler = Handler(source)
        try {
            SAXParserFactory.newInstance().newSAXParser().parse(stream, handler)
        } catch (_: SAXException) {
            // Cut or slightly broken feeds are common: keep what was read before the fault.
        }
        return handler.articles
    }

    private class Handler(private val source: String) : DefaultHandler() {
        val articles = ArrayList<Article>()
        private val text = StringBuilder()
        private var inside = false
        private var title = ""
        private var link = ""
        private var date = ""
        private var image: String? = null
        private var imageWidth = -1

        override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes) {
            text.setLength(0)
            when (qName) {
                "item", "entry" -> {
                    inside = true
                    title = ""; link = ""; date = ""; image = null; imageWidth = -1
                }
                "link" -> if (inside && link.isEmpty() && (attributes.getValue("rel") ?: "alternate") == "alternate") link = attributes.getValue("href").orEmpty()
                "enclosure", "media:content", "media:thumbnail" -> if (inside) picture(attributes)
            }
        }

        private fun picture(attributes: Attributes) {
            val url = attributes.getValue("url")?.takeIf { it.startsWith("http") } ?: return
            val type = attributes.getValue("type") ?: attributes.getValue("medium") ?: "image"
            if (!type.startsWith("image")) return
            // Several sizes are often listed: take the largest, within reason for a phone.
            val width = attributes.getValue("width")?.toIntOrNull() ?: 0
            if (image == null || width in (imageWidth + 1)..1400) {
                image = url
                imageWidth = width
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            text.appendRange(ch, start, start + length)
        }

        override fun endElement(uri: String?, localName: String?, qName: String) {
            if (!inside) return
            val value = text.toString().trim()
            when (qName) {
                "title" -> if (title.isEmpty()) title = unescape(value)
                "link" -> if (link.isEmpty()) link = value
                "pubDate", "published", "dc:date" -> date = value
                "updated" -> if (date.isEmpty()) date = value
                "description", "content:encoded" -> if (image == null) image = IMG.find(value)?.groupValues?.get(1)
                "item", "entry" -> {
                    inside = false
                    val time = time(date)
                    if (title.isNotEmpty() && link.startsWith("http") && time != null) {
                        articles += Article(title, source, link, time, image?.replace("http://", "https://"))
                    }
                }
            }
        }
    }

    private val IMG = Regex("""<img[^>]+src=["'](https?://[^"']+)["']""")
    private val FORMATS = listOf("EEE, d MMM yyyy HH:mm:ss Z", "EEE, d MMM yyyy HH:mm:ss z", "EEE, d MMM yyyy HH:mm Z", "yyyy-MM-dd'T'HH:mm:ssXXX", "yyyy-MM-dd'T'HH:mm:ss.SSSXXX")

    fun time(text: String): Long? {
        for (format in FORMATS) {
            try {
                val reader = SimpleDateFormat(format, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
                val date: Date = reader.parse(text) ?: continue
                return date.time
            } catch (_: ParseException) {
                continue
            }
        }
        return null
    }

    private fun unescape(text: String): String = text
        .replace("&nbsp;", " ").replace("&#039;", "'").replace("&#39;", "'").replace("&quot;", "\"").replace("&rsquo;", "’")
        .replace("&laquo;", "«").replace("&raquo;", "»").replace("&eacute;", "é").replace("&amp;", "&")
        .replace(Regex("<[^>]+>"), "").replace(Regex("\\s+"), " ").trim()

    /** Most recent first, without the same story twice, and never more than two in a row from one source. */
    fun mix(lists: List<List<Article>>, limit: Int = 60): List<Article> {
        val rest = lists.flatten().distinctBy { it.link }.distinctBy { it.title.lowercase() }.sortedByDescending { it.time }.toMutableList()
        val mixed = ArrayList<Article>()
        while (rest.isNotEmpty() && mixed.size < limit) {
            val last = mixed.takeLast(2).map { it.source }
            val busy = last.size == 2 && last[0] == last[1]
            val at = if (busy) rest.indexOfFirst { it.source != last[0] }.coerceAtLeast(0) else 0
            mixed += rest.removeAt(at)
        }
        return mixed
    }
}
