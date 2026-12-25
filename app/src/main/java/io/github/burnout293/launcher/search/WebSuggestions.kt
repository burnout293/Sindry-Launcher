package io.github.burnout293.launcher.search

import android.util.Log
import io.github.burnout293.launcher.data.Engine
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.Charset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

object WebSuggestions {
    fun address(engine: Engine, query: String): String = engine.search + URLEncoder.encode(query, "UTF-8")

    suspend fun of(engine: Engine, query: String): List<String> = withContext(Dispatchers.IO) {
        val url = URL((engine.suggest ?: return@withContext emptyList()) + URLEncoder.encode(query, "UTF-8"))
        val connection = url.openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 3_000
            connection.readTimeout = 3_000
            if (connection.responseCode != 200) return@withContext emptyList()
            val charset = connection.contentType?.substringAfter("charset=", "")?.trim()?.takeIf { it.isNotEmpty() && Charset.isSupported(it) } ?: "UTF-8"
            parse(connection.inputStream.use { it.readBytes() }.toString(Charset.forName(charset)))
        } catch (e: IOException) {
            Log.i("WebSuggestions", "No suggestions: ${e.message}")
            emptyList()
        } finally {
            connection.disconnect()
        }
    }

    /** The format all engines share: ["query", ["first", "second", …], …]. */
    fun parse(text: String): List<String> = try {
        val root = Json.parseToJsonElement(text) as? JsonArray
        (root?.getOrNull(1) as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }?.take(4).orEmpty()
    } catch (_: SerializationException) {
        emptyList()
    }
}
