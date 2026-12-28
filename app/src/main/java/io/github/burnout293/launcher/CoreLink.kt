package io.github.burnout293.launcher

import io.github.burnout293.launcher.data.LookStyle
import io.github.burnout293.launcher.link.AppLink
import io.github.burnout293.launcher.link.Hub
import io.github.burnout293.launcher.search.Contacts
import io.github.burnout293.launcher.system.BadgeService
import io.github.burnout293.launcher.system.LockService
import io.github.burnout293.launcher.system.Phone
import io.github.burnout293.launcher.update.UpdateStep

/** What Sindry Core may ask the launcher. */
class CoreLink : AppLink() {
    private val app get() = context!!.applicationContext as LauncherApp

    // Not the screen: Core looks at it itself, and the user may ask for everything with the phone in hand.
    override fun busy(): String? = when {
        app.updates.state.value.step != UpdateStep.NONE -> "une mise à jour est déjà en cours"
        app.addingWidget -> "un widget est en train d’être ajouté"
        else -> null
    }

    override fun lines(): List<String> {
        val granted = listOfNotNull(
            "contacts".takeIf { Contacts.allowed(app) }, "pastilles".takeIf { BuildConfig.SERVICES && BadgeService.isEnabled(app) },
            "verrouillage".takeIf { BuildConfig.SERVICES && LockService.isEnabled(app) }, "installation".takeIf { app.updates.allowed },
        )
        return listOf(
            "Édition : ${if (BuildConfig.SERVICES) "complète" else "légère"}",
            "Accueil par défaut : ${if (Phone.isDefaultHome(app)) "oui" else "non"}",
            "Autorisations : ${granted.joinToString().ifEmpty { "aucune" }}",
        )
    }

    override fun export() = app.store.export()

    override fun restore(text: String): Boolean = app.store.restore(text).also { if (it) app.store.save() }
}

/** The look that Core gives to all the apps, in the terms of the launcher. */
data class SharedLook(val style: LookStyle, val color: Int?) {
    companion object {
        /** Null too for a style this version does not know: the user's own one stays. */
        fun of(common: Hub.Common?): SharedLook? = LookStyle.entries.find { it.name == common?.style }?.let { SharedLook(it, common?.color) }
    }
}
