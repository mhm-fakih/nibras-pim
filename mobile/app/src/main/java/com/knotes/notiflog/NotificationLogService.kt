package com.knotes.notiflog

import android.app.Notification
import android.content.pm.ApplicationInfo
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Notes every notification the phone shows and how it went away, for the review page.
 *
 * Runs only once the user grants notification access, and logs only while the log is switched on.
 * Keeps the title, never the text. An update to a notification still showing (a progress bar, a
 * music player's track) is logged as UPDATED so it does not count as a new notification.
 */
class NotificationLogService : NotificationListenerService() {

    private val store by lazy { NotifLogStore(this) }

    /** Keys showing now — to tell a new notification from an update of one already there. */
    private val showing = HashSet<String>()

    override fun onListenerConnected() {
        showing.clear()
        runCatching { activeNotifications?.forEach { showing += it.key } }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val update = !showing.add(sbn.key)
        store.append(event(sbn, if (update) NotifKind.UPDATED else NotifKind.POSTED, null))
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification, rankingMap: RankingMap?, reason: Int) {
        showing.remove(sbn.key)
        val why = when (reason) {
            REASON_CLICK -> RemoveWhy.CLICKED
            REASON_CANCEL, REASON_CANCEL_ALL -> RemoveWhy.DISMISSED
            REASON_APP_CANCEL, REASON_APP_CANCEL_ALL, REASON_GROUP_SUMMARY_CANCELED -> RemoveWhy.APP
            else -> RemoveWhy.OTHER
        }
        store.append(event(sbn, NotifKind.REMOVED, why))
    }

    private fun event(sbn: StatusBarNotification, kind: NotifKind, why: RemoveWhy?): NotifEvent {
        val n = sbn.notification
        var channelId = ""
        var channelName = ""
        var importance = -1
        if (Build.VERSION.SDK_INT >= 26) {
            channelId = n.channelId.orEmpty()
            runCatching {
                val r = Ranking()
                if (currentRanking?.getRanking(sbn.key, r) == true) {
                    r.channel?.let { channelName = it.name?.toString().orEmpty() }
                    importance = r.importance
                }
            }
        }
        return NotifEvent(
            kind = kind,
            at = System.currentTimeMillis(),
            pkg = sbn.packageName,
            appLabel = label(sbn),
            channelId = channelId,
            channelName = channelName.ifBlank { channelId },
            category = n.category.orEmpty(),
            ongoing = sbn.isOngoing,
            foreground = n.flags and Notification.FLAG_FOREGROUND_SERVICE != 0,
            groupSummary = n.flags and Notification.FLAG_GROUP_SUMMARY != 0,
            own = sbn.packageName == packageName,
            importance = importance,
            title = n.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty(),
            why = why,
        )
    }

    private val labels = HashMap<String, String>()

    /** The app's name: from the package manager, else the app info the notification carries, else the package. */
    private fun label(sbn: StatusBarNotification): String = labels.getOrPut(sbn.packageName) {
        runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
        }.getOrNull()
            ?: runCatching {
                @Suppress("DEPRECATION")
                (sbn.notification.extras?.getParcelable<ApplicationInfo>("android.appInfo"))?.loadLabel(packageManager)?.toString()
            }.getOrNull()
            ?: sbn.packageName
    }
}
