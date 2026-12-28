package io.github.burnout293.launcher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.burnout293.launcher.R
import io.github.burnout293.launcher.icons.Drawing
import io.github.burnout293.launcher.icons.IconLibrary
import io.github.burnout293.launcher.icons.IconPack
import io.github.burnout293.launcher.icons.LibraryIcon
import io.github.burnout293.launcher.icons.PackCatalogue
import io.github.burnout293.launcher.icons.PackIcon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The icon of a category: one of the first ones, by its name, or a drawing of the library. */
@Composable
fun CategoryGlyph(glyph: String, label: String?, modifier: Modifier = Modifier, size: Dp = 22.dp, tint: Color = Color.White) {
    val drawing = remember(glyph) { Drawing.parse(glyph) }
    if (drawing == null) Glyph(categoryGlyph(glyph), label, modifier, size, tint) else Drawn(drawing, label, modifier, size, tint)
}

@Composable
private fun Drawn(drawing: Drawing, label: String?, modifier: Modifier = Modifier, size: Dp, tint: Color = Color.White) =
    Canvas(modifier.size(size).then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier)) {
        drawIntoCanvas { drawing.draw(it.nativeCanvas, this.size.width, tint.toArgb()) }
    }

private enum class Source(val title: Int) { ALL(R.string.icons_all), PACK(R.string.icons_pack), SINDRY(R.string.icons_sindry), BRANDS(R.string.icons_brands), LINES(R.string.icons_lines), SOLID(R.string.icons_solid) }

/** A pack to choose from, with all it has. */
class PackChoice(val pack: IconPack, val catalogue: PackCatalogue)

/** A title, and the first icons of what [source] has to offer; [total] when there are more. [category]: only one of its pack, by its identifier and title. */
private class Section(
    val source: Source, val picked: List<PackIcon> = emptyList(), val icons: List<LibraryIcon> = emptyList(), val total: Int, val suggested: Boolean = false, val category: Pair<String, String>? = null,
) {
    val id = if (suggested) "s${source.name}" else source.name + category?.first?.let { "/$it" }.orEmpty()
}

/**
 * All the icons one can choose: those of the pack in use, of Sindry Icon Pack, then the library. [about] is what the icon is for:
 * it gives the first suggestions, unless [usual] icons are offered instead.
 */
@Composable
fun IconPicker(
    about: String, pack: PackChoice? = null, sindry: PackChoice? = null, usual: Map<String, Int> = emptyMap(), onPick: (String) -> Unit, choices: (@Composable () -> Unit)? = null,
) {
    val app = LocalApp.current
    val context = LocalContext.current
    val dim = LocalLook.current.dim
    var query by remember { mutableStateOf("") }
    var source by remember { mutableStateOf(Source.ALL) }
    var category by remember { mutableStateOf<String?>(null) }
    val packs = remember(pack, sindry) { listOfNotNull(pack?.let { Source.PACK to it }, sindry?.let { Source.SINDRY to it }).toMap() }
    val typed = query.trim()
    val library by produceState<IconLibrary?>(null) { value = IconLibrary.get(context) }
    val sections by produceState<List<Section>?>(null, library, packs, typed, source, category) {
        val all = library ?: return@produceState
        if (typed.isNotEmpty()) delay(150) // Not at each letter.
        value = withContext(Dispatchers.Default) { sections(all, packs, typed, source, category, if (usual.isEmpty()) about else "") }
    }
    val grid = rememberLazyGridState()
    LaunchedEffect(typed, source, category) { grid.scrollToItem(0) }

    Column {
        Field(query, { query = it }, stringResource(R.string.search_icon), glyph = R.drawable.g_search) {
            if (query.isNotEmpty()) GlyphButton(R.drawable.g_x, stringResource(R.string.clear)) { query = "" }
        }
        LazyVerticalGrid(GridCells.Adaptive(62.dp), Modifier.fillMaxWidth().padding(top = 10.dp), grid, contentPadding = PaddingValues(bottom = 24.dp)) {
            if (choices != null && typed.isEmpty()) wide("choices") { Box(Modifier.padding(bottom = 14.dp)) { choices() } }
            wide("sources") {
                Choices(Source.entries.filter { (it != Source.PACK && it != Source.SINDRY) || it in packs }.map { it to stringResource(it.title) }, source) {
                    source = it
                    category = null
                }
            }
            if (typed.isEmpty() && category != null) wide("categories") { Box(Modifier.padding(top = 8.dp)) { PillButton(stringResource(R.string.icons_categories), glyph = R.drawable.g_arrow_left) { category = null } } }
            if (typed.isEmpty() && source == Source.ALL && usual.isNotEmpty()) {
                wide("usual") { Part(stringResource(R.string.icons_suggested)) }
                items(usual.toList(), key = { "u${it.first}" }) { (name, id) -> Cell(name, { onPick(name) }) { Glyph(id, null, size = 28.dp) } }
            }
            sections?.forEach { section ->
                val mark = section.id
                if (!section.suggested || section === sections?.first()) wide("t$mark") {
                    Part(if (section.suggested) stringResource(R.string.icons_suggested) else stringResource(R.string.icons_count, section.category?.second ?: stringResource(section.source.title), section.total))
                }
                items(section.picked, key = { "p$mark${it.name}" }) { icon ->
                    val from = packs[section.source]?.pack
                    val picture by produceState<ImageBitmap?>(null, from, icon.name) { value = from?.let { app.icons.preview(it, icon.name) } }
                    Cell(icon.title, { from?.let { onPick("pack:${it.pkg}/${icon.name}") } }) { picture?.let { Image(it, null, Modifier.size(44.dp)) } }
                }
                items(section.icons, key = { "$mark${it.id}" }) { icon ->
                    val drawing = remember(icon) { Drawing.parse(icon.text) }
                    Cell(icon.name, { onPick(icon.text) }) { drawing?.let { Drawn(it, null, size = 38.dp) } }
                }
                if (section.picked.size + section.icons.size < section.total && !section.suggested) wide("m$mark") {
                    Box(Modifier.padding(top = 8.dp)) { PillButton(stringResource(R.string.icons_more)) {
                        source = section.source
                        category = section.category?.first
                    } }
                }
            }
            if (sections?.isEmpty() == true) wide("none") { Text(stringResource(R.string.icons_none), Modifier.padding(vertical = 16.dp), style = Type.small, color = dim) }
        }
    }
}

private fun sections(library: IconLibrary, packs: Map<Source, PackChoice>, query: String, source: Source, category: String?, about: String): List<Section> {
    val limit = if (source == Source.ALL) (if (query.isEmpty()) 24 else 60) else Int.MAX_VALUE
    fun of(kind: Source, icons: List<LibraryIcon>): Section {
        val found = if (query.isEmpty()) icons else library.find(query, icons)
        return Section(kind, icons = found.take(limit), total = found.size)
    }
    val all = ArrayList<Section>()
    if (query.isEmpty() && source == Source.ALL && about.isNotBlank()) {
        packs.entries.firstOrNull()?.let { (from, choice) ->
            val found = choice.catalogue.find(about, strict = true).take(6)
            all += Section(from, found, total = found.size, suggested = true)
        }
        val everything = library.brands + library.lines + library.solid
        val found = library.find(about, everything).ifEmpty { library.find(about.trim().substringBefore(' '), everything) }.take(12)
        all += Section(Source.ALL, icons = found, total = found.size, suggested = true)
    }
    for (kind in if (source == Source.ALL) Source.entries else listOf(source)) all += when (kind) {
        Source.ALL -> continue
        Source.PACK, Source.SINDRY -> {
            val catalogue = packs[kind]?.catalogue ?: continue
            if (query.isEmpty() && source == kind && catalogue.categories.size > 1) {
                // The whole of one category, or a glimpse of each.
                val most = if (category == null) 12 else Int.MAX_VALUE
                val byCategory = catalogue.icons.groupBy { it.category }
                for (one in catalogue.categories) if (category == null || one.first == category) byCategory[one.first]?.let { all += Section(kind, it.take(most), total = it.size, category = one) }
                continue
            }
            val found = if (query.isEmpty()) catalogue.icons else catalogue.find(query)
            Section(kind, found.take(limit), total = found.size)
        }
        Source.BRANDS -> of(kind, library.brands)
        Source.LINES -> of(kind, library.lines)
        Source.SOLID -> of(kind, library.solid)
    }
    return all.filter { it.total > 0 }
}

private fun LazyGridScope.wide(key: String, content: @Composable () -> Unit) = item(key, span = { GridItemSpan(maxLineSpan) }) { content() }

@Composable
private fun Cell(name: String, onClick: () -> Unit, content: @Composable () -> Unit) = Box(
    Modifier.size(62.dp).semantics { contentDescription = name }.clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center,
) { content() }
