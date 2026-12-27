package io.github.burnout293.launcher.ui

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import io.github.burnout293.launcher.BuildConfig
import io.github.burnout293.launcher.MainActivity
import io.github.burnout293.launcher.R
import io.github.burnout293.launcher.Runner
import io.github.burnout293.launcher.update.UpdateMode
import io.github.burnout293.launcher.update.UpdateStep
import kotlinx.coroutines.android.awaitFrame

/** What to do of a new version, and the one that waits. */
@Composable
fun UpdatesSection(activity: MainActivity, runner: Runner) {
    val updates = LocalApp.current.updates
    val shell = LocalShell.current
    val dim = LocalLook.current.dim
    val now by updates.state.collectAsState()
    val returns by activity.returns.collectAsState()
    val canInstall = remember(returns) { updates.allowed }
    var asked by remember { mutableIntStateOf(0) }
    val permission = rememberLauncherForActivityResult(RequestPermission()) { asked++ }
    val canNotify = remember(returns, asked) { activity.getSystemService(NotificationManager::class.java).areNotificationsEnabled() }
    // Touched "Install" before Android allowed it: goes on by itself afterwards.
    var wanted by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(canInstall, wanted) {
        if (canInstall && wanted) {
            wanted = false
            updates.installNow()
        }
    }
    val place = remember { BringIntoViewRequester() }
    LaunchedEffect(shell.atUpdates) {
        if (!shell.atUpdates) return@LaunchedEffect
        awaitFrame()
        // Taller than the screen: its top goes as high as it can, clear of Android's bar at the bottom.
        place.bringIntoView(Rect(0f, 0f, 1f, 100_000f))
        shell.atUpdates = false
    }

    Section(R.string.updates, R.string.updates_why, Modifier.bringIntoViewRequester(place)) {
        Choices(UpdateMode.entries.map { it to it.label }, now.mode) { mode ->
            updates.choose(mode)
            if (mode != UpdateMode.OFF && !canNotify && Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        val what = when (now.mode) {
            UpdateMode.AUTO -> if (Build.VERSION.SDK_INT >= 31) R.string.updates_auto else R.string.updates_auto_confirm
            UpdateMode.TELL -> if (canNotify) R.string.updates_tell else R.string.updates_tell_home
            UpdateMode.OFF -> R.string.updates_off
        }
        Text(stringResource(what), Modifier.padding(top = 10.dp, bottom = 6.dp), style = Type.small, color = dim)
        if (now.mode == UpdateMode.TELL && !canNotify) PillButton(stringResource(R.string.updates_notify), Modifier.padding(top = 6.dp, bottom = 8.dp), R.drawable.g_bell) {
            runner.start(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName))
        }
        if (now.mode == UpdateMode.AUTO) SwitchLine(stringResource(R.string.updates_mobile), now.mobile, updates::useMobile)
        if (!canInstall && (wanted || now.mode == UpdateMode.AUTO)) {
            Text(stringResource(R.string.updates_agree_why), Modifier.padding(vertical = 8.dp), style = Type.body)
            PillButton(stringResource(R.string.updates_agree), Modifier.padding(bottom = 8.dp), R.drawable.g_settings) {
                runner.start(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${activity.packageName}".toUri()))
            }
        }
        Text(stringResource(R.string.version, BuildConfig.VERSION_NAME), Modifier.padding(vertical = 8.dp), style = Type.strong)
        val found = now.found
        if (found != null) {
            Text(stringResource(R.string.updates_found, found.version), Modifier.padding(bottom = 6.dp), style = Type.body)
            if (found.notes.isNotEmpty()) Text(found.notes, Modifier.padding(bottom = 10.dp), style = Type.small, color = dim)
        }
        val doing = when (now.step) {
            UpdateStep.NONE -> now.message
            UpdateStep.CHECKING -> stringResource(R.string.updates_checking)
            UpdateStep.LOADING -> stringResource(R.string.updates_loading, now.percent)
            UpdateStep.INSTALLING -> stringResource(R.string.updates_installing)
        }
        if (doing != null) Text(doing, Modifier.padding(bottom = 10.dp), style = Type.body)
        if (now.step == UpdateStep.NONE) Flow {
            if (found != null) PillButton(stringResource(R.string.updates_install, maxOf(1, (found.size + 500_000) / 1_000_000)), glyph = R.drawable.g_download, main = true) { if (canInstall) updates.installNow() else wanted = true }
            PillButton(stringResource(R.string.updates_check), onClick = updates::checkNow)
        }
    }
}
