package io.github.burnout293.launcher.icons

import io.github.burnout293.launcher.data.ConfigStore
import io.github.burnout293.launcher.data.PackStyle
import io.github.burnout293.launcher.data.alone
import io.github.burnout293.launcher.data.following
import io.github.burnout293.launcher.data.iconLook
import io.github.burnout293.launcher.data.told
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject

/** Keeps the style of the launcher and the one of Sindry Icon Pack the same. [ownName]: for a style made here, that the one of the pack replaces. */
class StyleLink(private val store: ConfigStore, private val pack: SindryPack, private val ownName: String) {
    private val turn = Mutex()

    /** False when the pack did not answer: to try again later. Not on the main thread. */
    suspend fun meet(): Boolean = turn.withLock {
        // More than once only if the user keeps changing the style meanwhile.
        repeat(5) {
            val config = store.config.value
            if (config.iconPack != SindryPack.PACKAGE) return true
            if (!(pack.keepsStyle ?: return false)) {
                store.edit { if (it.iconPack == SindryPack.PACKAGE) it.alone() else it }
                return true
            }
            val theirs = pack.style() ?: return false
            val mine = config.iconLook
            val last = config.packStyle
            val said = when {
                // Nobody chose a style there: ours is offered.
                theirs.look == null -> pack.setStyle(mine.write(last?.more ?: JsonObject(emptyMap())), 0)
                last?.revision != theirs.revision -> theirs
                mine != last.seen -> pack.setStyle(mine.write(theirs.more), theirs.revision)
                else -> return true
            } ?: return false
            val now = PackStyle(said.look ?: return true, said.revision, said.more)
            store.edit {
                when {
                    it.iconPack != SindryPack.PACKAGE -> it
                    said.taken -> it.told(mine, now)
                    else -> it.following(now, ownName)
                }
            }
            if (store.config.value.iconLook == now.seen) return true
        }
        true
    }
}
