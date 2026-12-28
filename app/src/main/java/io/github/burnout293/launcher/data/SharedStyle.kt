package io.github.burnout293.launcher.data

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject

/*
 * One style for the launcher and for Sindry Icon Pack, kept by the pack while it is the one chosen: docs/LAUNCHER.md of
 * its repository, part 3. [Config.iconStyle] and [Config.shape] are always what is drawn, so that the home never waits.
 */

/** All that the two apps share about how icons look. */
@Serializable
data class IconLook(val style: IconStyle = IconStyle(), val shape: IconShape = IconShape.NONE) {
    fun sane() = copy(style = style.sane())

    /** [more]: what the pack said that this version does not know, given back as it came. */
    fun write(more: JsonObject): String = JsonObject(more + Shared.encodeToJsonElement(style).jsonObject + (SHAPE to JsonPrimitive(shape.name))).toString()

    companion object {
        private const val SHAPE = "shape"
        private val Shared = Json {
            encodeDefaults = true
            ignoreUnknownKeys = true
            coerceInputValues = true
        }

        @OptIn(ExperimentalSerializationApi::class)
        private val known = IconStyle.serializer().descriptor.run { (0 until elementsCount).map(::getElementName) } + SHAPE

        /** The look, and what this version does not know in it. Null when [text] is not a style. */
        fun read(text: String): Pair<IconLook, JsonObject>? = try {
            val all = Shared.parseToJsonElement(text).jsonObject
            val shape = (all[SHAPE] as? JsonPrimitive)?.contentOrNull
            if ("ink" !in all) null else IconLook(Shared.decodeFromJsonElement<IconStyle>(all), IconShape.entries.firstOrNull { it.name == shape } ?: IconShape.NONE).sane() to JsonObject(all - known.toSet())
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}

/** What the pack said last. Another look than [seen] is a change that it does not know yet. */
@Serializable
data class PackStyle(val seen: IconLook, val revision: Long, val more: JsonObject = JsonObject(emptyMap()))

val Config.iconLook: IconLook get() = IconLook(iconStyle, shape)

/** What the user changed here, and that the pack must still learn. */
val Config.untold: IconLook? get() = iconLook.takeIf { packStyle != null && it != packStyle.seen }

private fun Config.withLook(look: IconLook) = copy(iconStyle = look.style, shape = look.shape)

/** The pack decides. The launcher's own style is put aside the first time, and kept as [name] if the user made it. */
fun Config.following(said: PackStyle, name: String): Config =
    (if (packStyle == null && iconLook != said.seen) keepOwnWork(name) else this).withLook(said.seen).copy(ownStyle = ownStyle ?: iconLook, packStyle = said)

/** Adds the style in use to those of the user, unless it can be found again without that. */
private fun Config.keepOwnWork(name: String): Config {
    if (ReadyStyle.of(this) != null || myStyles.any { it.style == iconStyle && it.shape == shape }) return this
    val free = generateSequence(1) { it + 1 }.first { n -> myStyles.none { it.id == "launcher$n" || it.name.equals(numbered(name, n), ignoreCase = true) } }
    return copy(myStyles = myStyles + SavedStyle("launcher$free", numbered(name, free), iconStyle, shape))
}

private fun numbered(name: String, n: Int) = if (n == 1) name else "$name $n"

/** The pack took [told]. What the user changed since stays, and will be told in turn. */
fun Config.told(told: IconLook, said: PackStyle): Config = if (iconLook == told) withLook(said.seen).copy(ownStyle = ownStyle ?: told, packStyle = said) else copy(ownStyle = ownStyle ?: told, packStyle = said)

/** No pack keeps the style any more: back to the launcher's own. */
fun Config.alone(): Config = if (ownStyle == null && packStyle == null) this else withLook(ownStyle ?: iconLook).copy(ownStyle = null, packStyle = null)

fun Config.withPack(pkg: String): Config = if (pkg == iconPack) this else alone().copy(iconPack = pkg)

/** A backup or a file can be written by hand: nothing in it may hide the icons or stop the launcher. */
fun Config.sane(): Config = copy(
    iconStyle = iconStyle.sane(), myStyles = myStyles.map { it.copy(style = it.style.sane()) }, ownStyle = ownStyle?.sane(), packStyle = packStyle?.run { copy(seen = seen.sane()) },
)

/**
 * This backup, put back on a phone where [now] was in use. If the pack keeps the style there, it will learn the one of the
 * backup: that is what the user asked for.
 */
fun Config.restoredOver(now: Config): Config = when {
    iconPack != now.iconPack || now.packStyle == null -> this
    else -> copy(packStyle = now.packStyle, ownStyle = ownStyle ?: iconLook)
}
