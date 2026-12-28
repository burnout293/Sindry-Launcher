package io.github.burnout293.launcher.data

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

val ConfigJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    allowStructuredMapKeys = true
}

/** The whole configuration, in one JSON file. */
class ConfigStore(context: Context, scope: CoroutineScope) {
    private val file = AtomicFile(File(context.filesDir, "launcher.json"))
    private val _config = MutableStateFlow(load())
    val config: StateFlow<Config> = _config.asStateFlow()

    /** Last apps opened, most recent first: the search shows a few, the drawer can be sorted by them. Not part of the backup. */
    private val recentsFile = File(context.filesDir, "recents.txt")
    private val _recents = MutableStateFlow(if (recentsFile.exists()) recentsFile.readLines() else emptyList())
    val recents: StateFlow<List<String>> = _recents.asStateFlow()

    init {
        scope.launch(Dispatchers.IO) {
            _config.drop(1).collectLatest {
                delay(250)
                withContext(NonCancellable) { save() }
            }
        }
        scope.launch(Dispatchers.IO) {
            _recents.drop(1).collectLatest { list ->
                delay(500)
                try {
                    recentsFile.writeText(list.joinToString("\n"))
                } catch (e: IOException) {
                    Log.w(TAG, "Recent apps not saved", e)
                }
            }
        }
    }

    fun edit(change: (Config) -> Config) = _config.update(change)

    fun opened(app: String) = _recents.update { (listOf(app) + (it - app)).take(300) }

    fun export(): String = ConfigJson.encodeToString(Config.serializer(), _config.value.portable())

    /** False when [text] is not a backup of this launcher; nothing changes then. */
    fun restore(text: String): Boolean {
        val config = try {
            // Any JSON object would pass: a backup of the launcher always has its homes.
            if ((ConfigJson.parseToJsonElement(text) as? JsonObject)?.get("homes") == null) return false
            ConfigJson.decodeFromString(Config.serializer(), text)
        } catch (_: IllegalArgumentException) {
            return false
        }
        _config.value = config.portable().copy(welcomed = true, iconStyle = config.iconStyle.sane(), myStyles = config.myStyles.map { it.copy(style = it.style.sane()) })
        return true
    }

    private fun load(): Config = try {
        if (file.baseFile.exists()) ConfigJson.decodeFromString(file.readFully().decodeToString()) else Config()
    } catch (e: Exception) {
        Log.w(TAG, "Unreadable configuration, starting afresh", e)
        // Kept aside: a launcher must start, but the user's work must not vanish.
        file.baseFile.copyTo(File(file.baseFile.path + ".unreadable"), overwrite = true)
        Config()
    }

    /** Writes at once what is there now. Edits are written by themselves, a moment later. */
    @Synchronized
    fun save() {
        val stream = file.startWrite()
        try {
            stream.write(ConfigJson.encodeToString(Config.serializer(), _config.value).encodeToByteArray())
            file.finishWrite(stream)
        } catch (e: IOException) {
            Log.e(TAG, "Configuration not saved", e)
            file.failWrite(stream)
        }
    }

    private companion object {
        const val TAG = "ConfigStore"
    }
}
