package io.github.burnout293.launcher.icons

import android.util.AtomicFile
import android.util.Log
import androidx.core.util.writeBytes
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.CRC32

/**
 * What was learnt from the packs, kept from one start to the next: their lists take seconds to read on a slow phone,
 * and the provisional drawings are asked from another app. Everything here can be lost: it is learnt again.
 */
class PackNotes(private val folder: File) {
    private val outlines = File(folder, "outlines")

    private fun file(pkg: String) = AtomicFile(File(folder, "$pkg.tsv"))

    /** Null when there is none, or when it is damaged. */
    fun filter(pkg: String): PackFilter? = try {
        val text = file(pkg).readFully().decodeToString()
        val body = text.substringAfter('\n')
        if (text.substringBefore('\n') != seal(body)) null else {
            val lines = body.lineSequence().filter { it.isNotEmpty() }.map { it.split('\t') }.toList()
            fun pairs(kind: String) = lines.filter { it[0] == kind }.associate { it[1] to it[2] }
            PackFilter(pairs("i"), pairs("d"), lines.filter { it[0] == "a" }.mapTo(HashSet()) { it[1] }, lines.first { it[0] == "t" }[1].toLong(), pkg == SindryPack.PACKAGE)
        }
    } catch (_: FileNotFoundException) {
        null
    } catch (e: Exception) {
        Log.w("PackNotes", "Notes of $pkg not readable", e)
        null
    }

    fun keep(pkg: String, filter: PackFilter) = quietly {
        val body = buildString {
            append("t\t").append(filter.stamp).append('\n')
            filter.apps.forEach { append("a\t").append(it).append('\n') }
            filter.icons.forEach { (key, name) -> append("i\t").append(key).append('\t').append(name).append('\n') }
            filter.days.forEach { (key, name) -> append("d\t").append(key).append('\t').append(name).append('\n') }
        }
        folder.mkdirs()
        file(pkg).writeBytes("${seal(body)}\n$body".encodeToByteArray())
    }

    /** Forgets the packs that are not [there] any more. */
    fun tidy(there: (String) -> Boolean) {
        folder.listFiles().orEmpty().filter { it.isFile && !there(it.name.substringBefore(".tsv")) }.forEach { it.delete() }
        if (!there(SindryPack.PACKAGE)) forgetOutlines()
    }

    /** The version comes first: a file written another way is not read. */
    private fun seal(body: String) = "1 " + CRC32().apply { update(body.encodeToByteArray()) }.value

    /* Provisional drawings. [app] and [pack] say which version of each they were made with. */

    // The package stays readable, to forget its drawings when it changes.
    private fun outline(component: String, app: String, pack: Long): File {
        val sum = MessageDigest.getInstance("SHA-256").digest("$component|$app|$pack".encodeToByteArray()).take(8).joinToString("") { "%02x".format(it) }
        return File(outlines, "${component.substringBefore('/')}@$sum.png")
    }

    fun outlineOf(component: String, app: String, pack: Long): ByteArray? = try {
        outline(component, app, pack).takeIf { it.exists() }?.readBytes()
    } catch (_: IOException) {
        null
    }

    fun keepOutline(component: String, app: String, pack: Long, png: ByteArray) = quietly {
        outlines.mkdirs()
        AtomicFile(outline(component, app, pack)).writeBytes(png)
    }

    /** Those of one app, or all of them. */
    fun forgetOutlines(pkg: String? = null) = outlines.listFiles().orEmpty().filter { pkg == null || it.name.startsWith("$pkg@") }.forEach { it.delete() }

    private fun quietly(write: () -> Unit) = try {
        write()
    } catch (e: IOException) {
        Log.w("PackNotes", "Notes not kept", e)
        Unit
    }
}
