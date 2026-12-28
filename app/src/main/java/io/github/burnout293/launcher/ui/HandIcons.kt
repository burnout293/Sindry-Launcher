package io.github.burnout293.launcher.ui

import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.burnout293.launcher.LauncherApp
import io.github.burnout293.launcher.R
import io.github.burnout293.launcher.apps.AppEntry
import io.github.burnout293.launcher.data.Config
import io.github.burnout293.launcher.icons.Drawing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The apps of the phone whose icon was chosen one by one. Icons of apps that left are kept, in case they come back. */
fun List<AppEntry>.withOwnIcon(config: Config): List<AppEntry> = filter { it.key in config.iconOverrides }

/** Gives [keys], or every app, the icon it would have had without a choice. What was chosen comes back with [putBack]. */
fun Config.withUsualIcons(keys: Set<String>? = null): Config = copy(iconOverrides = if (keys == null) emptyMap() else iconOverrides - keys)

/** An icon chosen in the meantime stays. */
fun Config.putBack(chosen: Map<String, String>): Config = copy(iconOverrides = chosen + iconOverrides)

private fun reset(app: LauncherApp, shell: Shell, text: String, keys: Set<String>? = null) {
    val before = app.store.config.value.iconOverrides
    app.store.edit { it.withUsualIcons(keys) }
    shell.say(text) { app.store.edit { it.putBack(before) } }
}

@Composable
fun HandIconsPart() {
    val shell = LocalShell.current
    val installed by LocalApp.current.apps.apps.collectAsState()
    val count = installed.orEmpty().withOwnIcon(LocalConfig.current).size
    if (count == 0) Hint(stringResource(R.string.hand_none))
    else ActionLine(R.drawable.g_pencil, counted(R.plurals.hand_count, count), stringResource(R.string.hand_open)) { shell.show(Sheet.HandIcons) }
}

/** Every icon chosen by hand, and where it comes from. */
@Composable
fun HandIconsSheet() {
    val app = LocalApp.current
    val shell = LocalShell.current
    val config = LocalConfig.current
    val resources = LocalResources.current
    val packages = LocalContext.current.packageManager
    val installed by app.apps.apps.collectAsState()
    val apps = remember(installed, config.iconOverrides) { installed.orEmpty().withOwnIcon(config) }
    val packs = config.iconOverrides.values.filter { it.startsWith(PACK) }.mapTo(HashSet()) { it.removePrefix(PACK).substringBefore('/') }
    val names by produceState(emptyMap<String, String?>(), packs) {
        value = withContext(Dispatchers.IO) {
            packs.associateWith {
                try {
                    packages.getApplicationInfo(it, 0).loadLabel(packages).toString()
                } catch (_: PackageManager.NameNotFoundException) {
                    null
                }
            }
        }
    }
    val automatic = config.iconPack.isEmpty()
    Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 18.dp)) {
        Head(stringResource(R.string.hand), stringResource(if (apps.isEmpty()) R.string.hand_none else R.string.hand_why))
        if (apps.isNotEmpty()) PillButton(stringResource(if (automatic) R.string.hand_reset_auto else R.string.hand_reset), Modifier.padding(bottom = 8.dp), R.drawable.g_refresh_cw, main = true) {
            reset(app, shell, resources.getString(R.string.hand_done))
            shell.closeSheet()
        }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 520.dp).padding(bottom = 16.dp)) {
            items(apps, key = { it.key }) { entry ->
                val chosen = config.iconOverrides[entry.key].orEmpty()
                val from = when {
                    chosen.startsWith(PACK) -> chosen.removePrefix(PACK).substringBefore('/').let { pkg -> if (pkg !in names) "" else names[pkg] ?: stringResource(R.string.hand_pack_gone) }
                    chosen.startsWith(Drawing.PREFIX) -> stringResource(R.string.hand_drawing)
                    chosen == "gray" -> stringResource(R.string.icon_gray)
                    chosen == "white" -> stringResource(R.string.icon_white)
                    else -> stringResource(R.string.icon_original)
                }
                ListLine(entry.label, from, { shell.show(Sheet.Icon(entry.key)) }, { AppIcon(entry, badge = false) }) {
                    GlyphButton(R.drawable.g_x, stringResource(if (automatic) R.string.hand_one_auto else R.string.hand_one, entry.label)) {
                        reset(app, shell, resources.getString(R.string.hand_one_done, entry.label), setOf(entry.key))
                    }
                }
            }
        }
    }
}

private const val PACK = "pack:"

/** Right after the pack changed. Closing it without an answer keeps everything. */
@Composable
fun NewPackSheet() {
    val app = LocalApp.current
    val shell = LocalShell.current
    val config = LocalConfig.current
    val resources = LocalResources.current
    val installed by app.apps.apps.collectAsState()
    // Does not count down while the sheet leaves.
    val count = remember(installed == null) { installed.orEmpty().withOwnIcon(config).size }
    Scrolling {
        Head(counted(R.plurals.hand_keep, count), stringResource(R.string.hand_keep_why))
        Flow {
            PillButton(stringResource(if (config.iconPack.isEmpty()) R.string.hand_reset_auto else R.string.hand_new_pack), main = true) {
                reset(app, shell, resources.getString(R.string.hand_done))
                shell.closeSheet()
            }
            PillButton(stringResource(R.string.hand_keep_all)) { shell.closeSheet() }
        }
    }
}
