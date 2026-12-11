package com.knotes.notiflog

import android.content.ComponentName
import android.content.Context
import androidx.core.app.NotificationManagerCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The notification log on disk: one tab-separated file per day in the app's private storage
 * (`files/notiflog/yyyy-MM-dd.tsv`), appended to as notifications come and go. Private and local —
 * never in the notes folder, never synced, never in a settings backup. Days older than
 * [retentionDays] are deleted as new ones begin.
 */
class NotifLogStore(context: Context) {

    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val dir = File(app.filesDir, "notiflog")

    var enabled: Boolean
        get() = prefs.getBoolean(K_ENABLED, true)
        set(v) { prefs.edit().putBoolean(K_ENABLED, v).apply() }

    var retentionDays: Int
        get() = prefs.getInt(K_RETENTION, DEFAULT_RETENTION).coerceIn(1, MAX_RETENTION)
        set(v) { prefs.edit().putInt(K_RETENTION, v.coerceIn(1, MAX_RETENTION)).apply(); prune() }

    /** Whether Android has given this app notification access (the listener runs only then). */
    fun hasAccess(): Boolean = NotificationManagerCompat.getEnabledListenerPackages(app).contains(app.packageName)

    fun component(): ComponentName = ComponentName(app, NotificationLogService::class.java)

    private fun dayName(at: Long) = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date(at)) + ".tsv"

    @Synchronized
    fun append(e: NotifEvent) {
        if (!enabled) return
        runCatching {
            dir.mkdirs()
            val f = File(dir, dayName(e.at))
            val fresh = !f.exists()
            f.appendText(NotifLogFormat.encode(e) + "\n")
            if (fresh) prune()
        }
    }

    /** Events at or after [since], oldest first. */
    @Synchronized
    fun read(since: Long): List<NotifEvent> {
        val first = dayName(since)
        return (dir.listFiles() ?: emptyArray())
            .filter { it.isFile && it.name.endsWith(".tsv") && it.name >= first }
            .sortedBy { it.name }
            .flatMap { f -> runCatching { f.readLines() }.getOrDefault(emptyList()).mapNotNull(NotifLogFormat::decode) }
            .filter { it.at >= since }
    }

    @Synchronized
    fun prune() {
        val cutoff = dayName(System.currentTimeMillis() - retentionDays * 86_400_000L)
        (dir.listFiles() ?: emptyArray()).filter { it.name.endsWith(".tsv") && it.name < cutoff }.forEach { it.delete() }
    }

    @Synchronized
    fun clear() {
        (dir.listFiles() ?: emptyArray()).forEach { it.delete() }
    }

    companion object {
        private const val PREFS = "knotes_notiflog"
        private const val K_ENABLED = "enabled"
        private const val K_RETENTION = "retention_days"
        const val DEFAULT_RETENTION = 30
        const val MAX_RETENTION = 90
    }
}
