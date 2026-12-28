package io.github.burnout293.launcher.icons

import android.util.AtomicFile
import android.util.Log
import androidx.core.util.writeText
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/** The main colour of each app, kept from one start to the next: finding it means drawing its own icon. Can be lost. */
class AppColors(file: File) {
    private val file = AtomicFile(file)
    private val known by lazy {
        val lines = try {
            this.file.readFully().decodeToString().lines()
        } catch (_: IOException) {
            emptyList()
        }
        ConcurrentHashMap(lines.mapNotNull { line -> line.substringAfterLast('\t', "").toIntOrNull()?.let { line.substringBeforeLast('\t') to it } }.toMap())
    }

    @Volatile private var changed = false

    fun of(app: String, find: () -> Int): Int = known[app] ?: find().also {
        // The source of an app changes when it is updated: its old colour goes.
        val name = app.substringBefore('|') + '|'
        known.keys.removeAll { old -> old.startsWith(name) }
        known[app] = it
        changed = true
    }

    /** Writes what was found since the last time. */
    fun keep() {
        if (!changed) return
        changed = false
        try {
            file.writeText(known.entries.joinToString("\n") { "${it.key}\t${it.value}" })
        } catch (e: IOException) {
            Log.w("AppColors", "Colours not kept", e)
        }
    }
}
