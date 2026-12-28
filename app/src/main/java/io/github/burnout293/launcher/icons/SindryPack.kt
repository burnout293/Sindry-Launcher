package io.github.burnout293.launcher.icons

import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.content.edit
import androidx.core.net.toUri
import io.github.burnout293.launcher.data.IconLook
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlinx.serialization.json.JsonObject

/**
 * What Sindry Icon Pack decides on this phone, for the apps its lists do not know: docs/LAUNCHER.md of its repository.
 * Everything works without it. While it does not answer, what it said last stands.
 */
class SindryPack(private val context: Context, private val wait: Long = 4_000) {
    /** [icons]: "package/activity" to a drawing of the pack. [outlines]: it may draw the apps that have none. */
    data class Choices(val icons: Map<String, String> = emptyMap(), val outlines: Boolean = false)

    private val notes by lazy { context.getSharedPreferences("sindry_icons", Context.MODE_PRIVATE) }
    /** What it answers about the style. [look] is null when nobody chose one there. [taken]: it is the one just given. */
    class Style(val look: IconLook?, val revision: Long, val more: JsonObject, val taken: Boolean)

    @Volatile private var kept: Choices? = null

    /** The last time, it took too long to answer. */
    @Volatile var silent = false
        private set

    /** Whether it keeps the style of the icons, since the last [refresh]; null as long as it did not say. */
    @Volatile var keepsStyle: Boolean? = null
        private set
    private var watching = false

    /** Its last answer. Reads a small file the first time: not on the main thread. */
    val known: Choices
        get() = kept ?: (if (trusted()) read() else Choices()).also { kept = it }

    /** Asks again. True when something changed. Waits for the answer: not on the main thread. */
    fun refresh(): Boolean {
        silent = false
        val before = known
        if (!trusted()) {
            keepsStyle = false
            keep(Choices())
        } else {
            val hello = ask("hello") ?: return known != before
            keepsStyle = hello.getInt("contract") == CONTRACT && "style" in hello.getStringArray("methods").orEmpty()
            val answer = if (hello.getInt("contract") == CONTRACT) ask("choices") ?: return false else null
            val components = answer?.getStringArray("components").orEmpty()
            val drawables = answer?.getStringArray("drawables").orEmpty()
            keep(Choices(if (components.size == drawables.size) components.zip(drawables).toMap() else emptyMap(), answer?.getBoolean("outlines") == true))
        }
        return known != before
    }

    /** A provisional drawing of an app, as a PNG. Once the pack was too long to answer, it is left alone until [refresh]. */
    fun outline(component: String): ByteArray? = if (silent || !trusted()) null else ask("outline", component)?.getByteArray("png")

    /** The style that it keeps; null when it did not answer. */
    fun style(): Style? = ask("style")?.let { read(it, false) }

    /** Gives it a style, that starts from [revision]. When another one came first, that one is the answer. */
    fun setStyle(text: String, revision: Long): Style? = call("setStyle", text, Bundle().apply { putLong("revision", revision) })?.let { read(it, it.getBoolean("ok")) }

    private fun read(answer: Bundle, taken: Boolean): Style? {
        val text = answer.getString("style") ?: return Style(null, 0, JsonObject(emptyMap()), taken)
        return IconLook.read(text)?.let { (look, more) -> Style(look, answer.getLong("revision"), more, taken) }
    }

    /** Calls [onChange] on the main thread when the choices change, and [onStyle] when the style does. Android only lets an app watch a provider that is there. */
    fun watch(onChange: () -> Unit, onStyle: () -> Unit) {
        if (watching || !trusted()) return
        watching = true
        for ((uri, tell) in listOf(ICONS to onChange, STYLE to onStyle)) {
            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(self: Boolean) = tell()
            }
            runCatching { context.contentResolver.registerContentObserver(uri, false, observer) }
        }
    }

    /** There, and signed like this app: another one could take its name. */
    private fun trusted(): Boolean {
        val packages = context.packageManager
        return packages.resolveContentProvider(AUTHORITY, 0)?.packageName == PACKAGE &&
            packages.checkSignatures(context.packageName, PACKAGE) == PackageManager.SIGNATURE_MATCH
    }

    private fun ask(method: String, arg: String? = null): Bundle? = call(method, arg)?.takeIf { it.getBoolean("ok") }

    private fun call(method: String, arg: String?, extras: Bundle? = null): Bundle? {
        val asked = FutureTask {
            // Unstable: the launcher must survive if the pack stops in the middle.
            context.contentResolver.acquireUnstableContentProviderClient(AUTHORITY)?.use { it.call(method, arg, extras) }
        }
        // On its own thread, left behind when the pack takes too long.
        Thread(asked, "icons-$method").apply { isDaemon = true }.start()
        return try {
            asked.get(wait, TimeUnit.MILLISECONDS)
        } catch (_: TimeoutException) {
            silent = true
            null
        } catch (_: java.util.concurrent.ExecutionException) {
            null
        }
    }

    private fun read() = Choices(notes.getStringSet("icons", null).orEmpty().associate { it.substringBefore('\t') to it.substringAfter('\t') }, notes.getBoolean("outlines", false))

    private fun keep(choices: Choices) {
        if (choices == kept) return
        kept = choices
        notes.edit {
            putStringSet("icons", choices.icons.mapTo(HashSet()) { "${it.key}\t${it.value}" })
            putBoolean("outlines", choices.outlines)
        }
    }

    companion object {
        const val PACKAGE = "io.github.burnout293.iconpack"
        const val AUTHORITY = "$PACKAGE.launcher"
        const val CONTRACT = 1
        const val GITHUB = "https://github.com/burnout293/Sindry-Icon-Pack/releases/latest"
        val ICONS = "content://$AUTHORITY/icons".toUri()
        val STYLE = "content://$AUTHORITY/style".toUri()
    }
}
