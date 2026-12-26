package io.github.burnout293.launcher.ui

import android.Manifest
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.burnout293.launcher.R
import io.github.burnout293.launcher.Runner
import io.github.burnout293.launcher.apps.AppEntry
import io.github.burnout293.launcher.apps.plain
import io.github.burnout293.launcher.data.SearchOptions
import io.github.burnout293.launcher.search.Calculator
import io.github.burnout293.launcher.search.Contact
import io.github.burnout293.launcher.search.Contacts
import io.github.burnout293.launcher.search.WebSuggestions
import io.github.burnout293.launcher.search.matching
import io.github.burnout293.launcher.search.phoneMatches
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

private class SystemPage(val name: Int, val glyph: Int, val action: String, val words: String = "")

private val SYSTEM = listOf(
    SystemPage(R.string.sys_wifi, R.drawable.g_wifi, Settings.ACTION_WIFI_SETTINGS, "wifi internet reseau"),
    SystemPage(R.string.sys_bluetooth, R.drawable.g_bluetooth, Settings.ACTION_BLUETOOTH_SETTINGS, "casque ecouteurs"),
    SystemPage(R.string.sys_mobile, R.drawable.g_signal, Settings.ACTION_WIRELESS_SETTINGS, "donnees 4g 5g avion reseau sim"),
    SystemPage(R.string.sys_display, R.drawable.g_sun, Settings.ACTION_DISPLAY_SETTINGS, "luminosite ecran veille sombre"),
    SystemPage(R.string.sys_sound, R.drawable.g_volume_2, Settings.ACTION_SOUND_SETTINGS, "volume sonnerie vibration"),
    SystemPage(R.string.sys_battery, R.drawable.g_battery_full, Intent.ACTION_POWER_USAGE_SUMMARY, "energie autonomie"),
    SystemPage(R.string.sys_apps, R.drawable.g_layout_grid, Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS, "applications gerer"),
    SystemPage(R.string.sys_storage, R.drawable.g_folder, Settings.ACTION_INTERNAL_STORAGE_SETTINGS, "espace memoire"),
    SystemPage(R.string.sys_location, R.drawable.g_map_pin, Settings.ACTION_LOCATION_SOURCE_SETTINGS, "gps position"),
    SystemPage(R.string.sys_security, R.drawable.g_shield_check, Settings.ACTION_SECURITY_SETTINGS, "empreinte code verrouillage"),
    SystemPage(R.string.sys_date, R.drawable.g_clock, Settings.ACTION_DATE_SETTINGS, "heure fuseau"),
    SystemPage(R.string.sys_language, R.drawable.g_languages, Settings.ACTION_LOCALE_SETTINGS, "langue clavier"),
    SystemPage(R.string.sys_all, R.drawable.g_settings, Settings.ACTION_SETTINGS, "reglages android"),
)

private class ShortcutHit(val label: String, val app: AppEntry, val id: String)

@Composable
fun SearchPage(runner: Runner) {
    val app = LocalApp.current
    val shell = LocalShell.current
    val config = LocalConfig.current
    val options = if (shell.peopleOnly) SearchOptions(contacts = true, apps = false, web = false, suggestions = false, calculator = false, system = false, directCall = config.search.directCall) else config.search
    val context = LocalContext.current
    val resources = LocalResources.current
    val look = LocalLook.current
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var query by remember { mutableStateOf("") }
    val installed by app.apps.apps.collectAsState()
    val recents by app.store.recents.collectAsState()
    var visits by remember { mutableStateOf(0) }

    val window = LocalWindowInfo.current
    // Asked from a tile: the panel must have closed before the keyboard can come.
    LaunchedEffect(shell.searches) {
        if (shell.searches == 0) return@LaunchedEffect
        query = ""
        snapshotFlow { window.isWindowFocused && abs(shell.x.value - shell.searchPage) < .02f }.first { it }
        focus.requestFocus()
        keyboard?.show()
    }
    // The keyboard comes with the page, and leaves with it.
    LaunchedEffect(options.openKeyboard) {
        snapshotFlow { abs(shell.x.value - shell.searchPage) < .02f }.distinctUntilChanged().collect { here ->
            if (here) {
                visits++
                if (options.openKeyboard) {
                    focus.requestFocus()
                    keyboard?.show()
                }
            } else {
                focusManager.clearFocus()
                keyboard?.hide()
                query = ""
                if (visits > 0) shell.peopleOnly = false
            }
        }
    }

    var allowed by remember(visits) { mutableStateOf(Contacts.allowed(context)) }
    val askContacts = rememberLauncherForActivityResult(RequestPermission()) { allowed = it }
    LaunchedEffect(shell.searches) { if (shell.peopleOnly && !allowed) askContacts.launch(Manifest.permission.READ_CONTACTS) }
    val contacts by produceState(emptyList<Contact>(), visits, shell.searches, allowed, options.contacts) {
        if (options.contacts && allowed && (visits > 0 || shell.searches > 0)) value = Contacts.read(context)
    }
    val shortcuts by produceState(emptyList<ShortcutHit>(), visits, installed) {
        value = if (visits == 0) emptyList() else withContext(Dispatchers.IO) {
            app.apps.shortcuts(null).mapNotNull { s ->
                installed?.firstOrNull { it.pkg == s.`package` }?.let { ShortcutHit((s.longLabel ?: s.shortLabel ?: return@mapNotNull null).toString(), it, s.id) }
            }
        }
    }
    val typed = query.trim()
    val suggestions by produceState(emptyList<String>(), typed, options.web, options.suggestions, options.engine) {
        if (typed.length < 2 || !options.web || !options.suggestions) {
            value = emptyList()
        } else {
            delay(220) // Not at each letter.
            value = WebSuggestions.of(options.engine, typed).filterNot { it.equals(typed, ignoreCase = true) }.take(3)
        }
    }

    val visible = remember(installed, config.hidden) { installed.orEmpty().filter { it.key !in config.hidden } }
    val result = remember(typed, options.calculator) { if (options.calculator) Calculator.evaluate(typed) else null }
    val people = remember(typed, contacts, shell.peopleOnly) {
        if (typed.isEmpty() && shell.peopleOnly) contacts.distinctBy { it.id to it.number }
        else if (typed.isEmpty()) contacts.filter { it.starred }.distinctBy { it.id }.take(5)
        else (contacts.matching(typed) { it.search } + contacts.filter { phoneMatches(typed, it.number) }).distinct().take(6)
    }
    val apps = remember(typed, visible, recents) {
        if (typed.isEmpty()) recents.mapNotNull { key -> visible.firstOrNull { it.key == key } }.take(8) else visible.matching(typed) { it.search }.take(8)
    }
    val cuts = remember(typed, shortcuts, visible) {
        if (typed.length < 2) emptyList() else shortcuts.filter { it.app.key !in config.hidden }.matching(typed) { plain(it.label) }.take(4)
    }
    val pages = remember(typed) { if (typed.length < 2) emptyList() else SYSTEM.map { it to plain(resources.getString(it.name) + " " + it.words) }.matching(typed) { it.second }.map { it.first }.take(4) }

    fun web(text: String) = runner.openLink(WebSuggestions.address(options.engine, text))
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Column(Modifier.fillMaxSize().imePadding().padding(top = top + 10.dp)) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Field(
                query, { query = it }, stringResource(if (shell.peopleOnly) R.string.search_people else R.string.search_hint), Modifier.focusRequester(focus), R.drawable.g_search,
                KeyboardOptions(imeAction = ImeAction.Search, autoCorrectEnabled = false),
                KeyboardActions(onSearch = {
                    // The Enter key opens the best answer.
                    when {
                        apps.isNotEmpty() && options.apps && typed.isNotEmpty() -> runner.open(apps.first())
                        options.web && typed.isNotEmpty() -> web(typed)
                    }
                }),
            ) { if (query.isNotEmpty()) GlyphButton(R.drawable.g_x, stringResource(R.string.erase)) { query = "" } }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottom + 24.dp)) {
            if (result != null) item("calc") {
                Title(R.string.result)
                Text(result, style = Type.result)
            }
            if (options.contacts && !allowed && typed.isEmpty()) item("ask") {
                Title(R.string.contacts)
                Text(stringResource(R.string.contacts_why), Modifier.padding(bottom = 10.dp), style = Type.small, color = look.dim)
                PillButton(stringResource(R.string.allow)) { askContacts.launch(Manifest.permission.READ_CONTACTS) }
            }
            if (options.contacts && people.isNotEmpty()) {
                item("people") { Title(if (typed.isEmpty() && !shell.peopleOnly) R.string.contacts_favourite else R.string.contacts) }
                items(people.size, key = { "p${people[it].id}${people[it].number}" }) { i -> Person(people[i], runner) }
            }
            if (options.apps && apps.isNotEmpty()) item("apps") {
                Title(if (typed.isEmpty()) R.string.apps_recent else R.string.apps)
                Grid(apps, runner)
            }
            if (options.apps) items(cuts.size, key = { "s${cuts[it].app.key}${cuts[it].id}" }) { i ->
                val cut = cuts[i]
                ListLine(cut.label, cut.app.label, { app.apps.openShortcut(cut.app.pkg, cut.id, app.apps.serialOf(cut.app.user)) }, { AppIcon(cut.app, badge = false) })
            }
            if (options.system && pages.isNotEmpty()) {
                item("sys") { Title(R.string.phone_settings) }
                items(pages.size, key = { "y${pages[it].name}" }) { i ->
                    ListLine(stringResource(pages[i].name), null, { runner.start(Intent(pages[i].action)) }, { Tile { Glyph(pages[i].glyph, null) } })
                }
            }
            if (options.web && typed.isNotEmpty() && result == null) {
                item("web") { Title(R.string.web) }
                item("web0") { ListLine(stringResource(R.string.web_search, typed), options.engine.label, { web(typed) }, { Tile { Glyph(R.drawable.g_globe, null) } }) }
                items(suggestions.size, key = { "w$it" }) { i -> ListLine(suggestions[i], null, { web(suggestions[i]) }, { Tile { Glyph(R.drawable.g_search, null) } }) }
            }
            if (shell.peopleOnly && allowed && typed.isEmpty() && people.isEmpty()) item("nobody") { Text(stringResource(R.string.no_contact), Modifier.padding(top = 24.dp), style = Type.body, color = look.dim) }
            if (typed.isNotEmpty() && result == null && !options.web && people.isEmpty() && apps.isEmpty() && cuts.isEmpty() && pages.isEmpty()) {
                item("none") { Text(stringResource(R.string.nothing_found), Modifier.padding(top = 24.dp), style = Type.body, color = look.dim) }
            }
        }
    }
}

@Composable
private fun Title(text: Int) = Text(stringResource(text), Modifier.padding(top = 18.dp, bottom = 6.dp), style = Type.label)

/** Four per row: the page scrolls as a whole, so this is no lazy grid. */
@Composable
private fun Grid(apps: List<AppEntry>, runner: Runner) {
    val shell = LocalShell.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        apps.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { entry -> AppCell(entry, Modifier.weight(1f), { shell.show(Sheet.App(entry.key)) }) { runner.open(entry) } }
                repeat(4 - row.size) { androidx.compose.foundation.layout.Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun Person(contact: Contact, runner: Runner) {
    val context = LocalContext.current
    val direct = LocalConfig.current.search.directCall
    val photo by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, contact.photo) { value = contact.photo?.let { Contacts.photo(context, it) } }
    ListLine(
        contact.name, contact.number, { runner.start(Contacts.call(context, contact, direct)) },
        leading = {
            Tile {
                photo?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                    ?: Text(contact.name.take(1).uppercase(), style = Type.strong)
            }
        },
        trailing = {
            GlyphButton(R.drawable.g_message_square_text, stringResource(R.string.write_to, contact.name)) { runner.start(Contacts.write(contact)) }
            GlyphButton(R.drawable.g_phone, stringResource(R.string.call_to, contact.name)) { runner.start(Contacts.call(context, contact, direct)) }
        },
    )
}
