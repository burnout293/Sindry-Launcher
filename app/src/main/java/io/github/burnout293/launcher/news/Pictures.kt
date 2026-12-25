package io.github.burnout293.launcher.news

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** Pictures of the articles, kept in memory and in the cache folder. */
class Pictures(context: Context) {
    private val folder = File(context.cacheDir, "pictures").apply { mkdirs() }
    private val memory = object : LruCache<String, ImageBitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }
    private val gate = Semaphore(4)

    /** [edge] is the size wanted, in pixels: the same picture can be a thumbnail and a headline. */
    fun cached(url: String, edge: Int): ImageBitmap? = memory.get("$edge $url")

    suspend fun load(url: String, edge: Int): ImageBitmap? = cached(url, edge) ?: withContext(Dispatchers.IO) {
        gate.withPermit {
            val file = File(folder, MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).take(16).joinToString("") { "%02x".format(it) })
            if (!file.exists() && !download(url, file)) return@withPermit null
            file.setLastModified(System.currentTimeMillis())
            decode(file, edge)?.also { memory.put("$edge $url", it) }
        }
    }

    private fun download(url: String, target: File): Boolean {
        prune()
        var part: File? = null
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000
                readTimeout = 10_000
            }
            if (connection.responseCode != 200 || connection.contentLengthLong > MAX_BYTES) return false
            // Its own temporary file: two articles may ask for the same picture at once.
            part = File.createTempFile("picture", ".part", folder)
            connection.inputStream.use { input -> part.outputStream().use { input.copyTo(it) } }
            part.renameTo(target)
        } catch (_: IOException) {
            false
        } finally {
            part?.delete() // Nothing left to delete once renamed.
            connection?.disconnect()
        }
    }

    private fun prune() {
        val files = folder.listFiles().orEmpty()
        if (files.size > 200) files.sortedBy { it.lastModified() }.take(80).forEach { it.delete() }
    }

    private fun decode(file: File, edge: Int): ImageBitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= edge) sample *= 2
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
    }

    private companion object {
        const val MAX_BYTES = 8L * 1024 * 1024
    }
}
