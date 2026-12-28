package io.github.burnout293.launcher.data

import kotlinx.serialization.Serializable

/** Where the colour of the icons comes from. [AS_IS]: nothing is painted. */
enum class Ink { AS_IS, ONE, GRADIENT, WALLPAPER, APP }

/** What painting does to an icon that already has colours. */
enum class Colored { KEEP, TINT, FLAT, OUTLINE }

/** What the shape behind the icons is made of. */
enum class Fill { GLASS, DARK, SOLID, LINE }

/**
 * How all the icons are drawn. What is not set is what the launcher did before it had this choice:
 * an update changes nothing by itself. The shape behind the icons is [Config.shape].
 */
@Serializable
data class IconStyle(
    /** In percent, as [opacity]. */
    val size: Int = 100,
    /** Thickness of the lines of Sindry Icon Pack, on its grid of 48. */
    val stroke: Float = STROKE,
    val ink: Ink = Ink.AS_IS,
    val color: Int = WHITE,
    /** The other end of the gradient. */
    val second: Int = 0xFF5AB8FF.toInt(),
    val colored: Colored = Colored.TINT,
    val fill: Fill = Fill.DARK,
    val shadow: Boolean = true,
    val halo: Boolean = false,
    /** Strength of the [halo], from 1 to 10. */
    val glow: Int = 5,
    val relief: Boolean = false,
    val opacity: Int = 100,
    val bounce: Boolean = false,
    /** The halo comes and goes. */
    val breathe: Boolean = false,
    /** The gradient turns. */
    val flow: Boolean = false,
) {
    val breathes: Boolean get() = breathe && halo
    val flows: Boolean get() = flow && ink == Ink.GRADIENT

    /** A backup can be written by hand: nothing in it may hide the icons or stop the launcher. */
    fun sane(): IconStyle = copy(
        size = size.coerceIn(SIZES), stroke = if (stroke.isFinite()) stroke.coerceIn(STROKES) else STROKE, glow = glow.coerceIn(GLOWS), opacity = opacity.coerceIn(OPACITIES),
        color = color or OPAQUE, second = second or OPAQUE,
    )

    companion object {
        const val WHITE = 0xFFFFFFFF.toInt()
        private const val OPAQUE = 0xFF shl 24
        const val STROKE = 1.5f
        val SIZES = 60..160
        val STROKES = .75f..3f
        val GLOWS = 1..10
        val OPACITIES = 30..100
    }
}

/** A style that the user kept, with the shape that goes with it. */
@Serializable
data class SavedStyle(val id: String, val name: String, val style: IconStyle, val shape: IconShape = IconShape.NONE)

/** Styles to start from. [ORIGINAL] is the look of a new launcher. */
enum class ReadyStyle(val style: IconStyle, val shape: IconShape = IconShape.NONE) {
    ORIGINAL(IconStyle()),
    PURE(IconStyle(ink = Ink.ONE, bounce = true)),
    NEON(IconStyle(ink = Ink.ONE, color = 0xFF7BE7FF.toInt(), shadow = false, halo = true, glow = 7, stroke = 1.75f, bounce = true, breathe = true)),
    GLASS(IconStyle(ink = Ink.ONE, fill = Fill.GLASS, size = 115, bounce = true), IconShape.SQUIRCLE),
    GOLD(IconStyle(ink = Ink.ONE, color = 0xFFFFC42E.toInt(), fill = Fill.DARK, size = 110, shadow = false, bounce = true), IconShape.ROUND),
    WALLPAPER(IconStyle(ink = Ink.WALLPAPER, bounce = true)),
    BRANDS(IconStyle(ink = Ink.APP, stroke = 1.75f, bounce = true)),
    SOLID(IconStyle(ink = Ink.APP, fill = Fill.SOLID, size = 110, stroke = 2f, bounce = true), IconShape.SQUIRCLE),
    DISCREET(IconStyle(ink = Ink.ONE, size = 80, stroke = 1.25f, opacity = 65, bounce = true)),
    ;

    /** The way to treat coloured icons is a choice of its own, that these styles leave as it is. */
    fun on(config: Config): Config = config.copy(iconStyle = style.copy(colored = config.iconStyle.colored), shape = shape)

    companion object {
        /** The one in use, if nothing was changed since. */
        fun of(config: Config): ReadyStyle? = entries.firstOrNull { it.on(config) == config }
    }
}

fun Config.withStyle(change: (IconStyle) -> IconStyle): Config = copy(iconStyle = change(iconStyle).sane())

/** Keeps the style in use as [name]. The same name replaces the one it had. */
fun Config.keepStyle(id: String, name: String): Config {
    val clean = name.trim().take(40).ifEmpty { return this }
    val old = myStyles.firstOrNull { it.name.equals(clean, ignoreCase = true) }
    val kept = SavedStyle(old?.id ?: id, clean, iconStyle, shape)
    return copy(myStyles = if (old == null) myStyles + kept else myStyles.map { if (it.id == old.id) kept else it })
}

fun Config.renameStyle(id: String, name: String): Config {
    val clean = name.trim().take(40).ifEmpty { return this }
    return copy(myStyles = myStyles.map { if (it.id == id) it.copy(name = clean) else it })
}
