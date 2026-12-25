package io.github.burnout293.launcher.system

import android.app.Notification
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Counts the waiting notifications of each app. Their content is neither read nor kept. */
class BadgeService : NotificationListenerService() {
    override fun onListenerConnected() = recount()
    override fun onListenerDisconnected() {
        _counts.value = emptyMap()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) = recount()
    override fun onNotificationRemoved(sbn: StatusBarNotification?) = recount()
    override fun onNotificationRankingUpdate(rankingMap: RankingMap?) = recount()

    private fun recount() {
        val active = try {
            activeNotifications ?: return
        } catch (e: RuntimeException) {
            Log.w("BadgeService", "Notifications not readable", e)
            return
        }
        val ranking = Ranking()
        _counts.value = active.filter {
            val shown = !currentRanking.getRanking(it.key, ranking) || ranking.canShowBadge()
            shown && !it.isOngoing && it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0
        }.groupingBy { it.packageName }.eachCount()
    }

    companion object {
        private val _counts = MutableStateFlow<Map<String, Int>>(emptyMap())

        /** Package to number of notifications. */
        val counts: StateFlow<Map<String, Int>> = _counts.asStateFlow()

        fun isEnabled(context: Context): Boolean = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)
    }
}
