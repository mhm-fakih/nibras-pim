package com.knotes.notiflog

/**
 * The notification log's data and the arithmetic over it — no Android here, so it is unit-tested.
 *
 * One [NotifEvent] per thing the listener saw: a notification POSTED (new, or an update to one still
 * showing), or REMOVED (with why, when Android says). Only the title is kept, never the text: the log
 * is for deciding which apps and channels to quieten, not for reading messages again.
 */
enum class NotifKind { POSTED, UPDATED, REMOVED }

/** Why a notification went away, folded to what matters for "was it wanted". */
enum class RemoveWhy { CLICKED, DISMISSED, APP, OTHER }

data class NotifEvent(
    val kind: NotifKind,
    val at: Long,
    val pkg: String,
    val appLabel: String,
    val channelId: String,
    val channelName: String,
    val category: String = "",
    val ongoing: Boolean = false,
    val foreground: Boolean = false,
    val groupSummary: Boolean = false,
    val own: Boolean = false,
    /** NotificationManager importance (0–5), -1 when unknown. */
    val importance: Int = -1,
    val title: String = "",
    val why: RemoveWhy? = null,
)

object NotifLogFormat {
    /** Tabs and line breaks are the separators; anything else is kept, capped. */
    fun clean(s: String?, max: Int = 120): String =
        s.orEmpty().replace(Regex("""[\t\r\n]+"""), " ").trim().take(max)

    fun encode(e: NotifEvent): String = listOf(
        e.kind.name, e.at.toString(), clean(e.pkg), clean(e.appLabel), clean(e.channelId), clean(e.channelName),
        clean(e.category),
        buildString {
            if (e.ongoing) append('o'); if (e.foreground) append('f'); if (e.groupSummary) append('s'); if (e.own) append('m')
        },
        e.importance.toString(), clean(e.title, 80), e.why?.name.orEmpty(),
    ).joinToString("\t")

    fun decode(line: String): NotifEvent? {
        val c = line.split("\t")
        if (c.size < 11) return null
        val kind = runCatching { NotifKind.valueOf(c[0]) }.getOrNull() ?: return null
        val at = c[1].toLongOrNull() ?: return null
        val flags = c[7]
        return NotifEvent(
            kind, at, c[2], c[3], c[4], c[5], c[6],
            ongoing = 'o' in flags, foreground = 'f' in flags, groupSummary = 's' in flags, own = 'm' in flags,
            importance = c[8].toIntOrNull() ?: -1, title = c[9],
            why = c[10].takeIf { it.isNotBlank() }?.let { runCatching { RemoveWhy.valueOf(it) }.getOrNull() },
        )
    }
}

/** Counts for one channel of one app over the period. */
data class ChannelStats(
    val pkg: String,
    val channelId: String,
    val channelName: String,
    /** New notifications (not updates of one already showing, not group summaries). */
    val posted: Int,
    val updates: Int,
    val summaries: Int,
    val clicked: Int,
    val dismissed: Int,
    val appRemoved: Int,
    val ongoing: Boolean,
    val importance: Int,
    /** Most new notifications in any one hour — a burst. */
    val peakHour: Int,
) {
    /** Of those the user acted on, the share swiped away rather than opened; null with none acted on. */
    val dismissRate: Double?
        get() = (clicked + dismissed).takeIf { it > 0 }?.let { dismissed.toDouble() / it }
}

data class AppStats(
    val pkg: String,
    val appLabel: String,
    val own: Boolean,
    val channels: List<ChannelStats>,
) {
    val posted: Int get() = channels.sumOf { it.posted }
    val updates: Int get() = channels.sumOf { it.updates }
    val clicked: Int get() = channels.sumOf { it.clicked }
    val dismissed: Int get() = channels.sumOf { it.dismissed }
    val ongoing: Boolean get() = channels.any { it.ongoing }
    val dismissRate: Double?
        get() = (clicked + dismissed).takeIf { it > 0 }?.let { dismissed.toDouble() / it }
}

enum class SuggestionKind { SILENCE_CHANNEL, MINIMIZE_ONGOING, BURSTY, TOP_APP }

data class Suggestion(val kind: SuggestionKind, val pkg: String, val appLabel: String, val channelId: String?, val channelName: String?, val count: Int, val percent: Int = 0)

object NotifStats {

    private const val HOUR = 3_600_000L

    /** Apps over [events] with at least one event, ranked by new notifications, then updates. */
    fun aggregate(events: List<NotifEvent>): List<AppStats> {
        val byApp = events.groupBy { it.pkg }
        return byApp.map { (pkg, evs) ->
            val label = evs.lastOrNull { it.appLabel.isNotBlank() }?.appLabel ?: pkg
            val channels = evs.groupBy { it.channelId }.map { (ch, ce) ->
                val newOnes = ce.filter { it.kind == NotifKind.POSTED && !it.groupSummary }
                val removed = ce.filter { it.kind == NotifKind.REMOVED }
                ChannelStats(
                    pkg = pkg,
                    channelId = ch,
                    channelName = ce.lastOrNull { it.channelName.isNotBlank() }?.channelName ?: ch,
                    posted = newOnes.size,
                    updates = ce.count { it.kind == NotifKind.UPDATED },
                    summaries = ce.count { it.kind == NotifKind.POSTED && it.groupSummary },
                    clicked = removed.count { it.why == RemoveWhy.CLICKED },
                    dismissed = removed.count { it.why == RemoveWhy.DISMISSED },
                    appRemoved = removed.count { it.why == RemoveWhy.APP },
                    ongoing = ce.any { it.kind != NotifKind.REMOVED && (it.ongoing || it.foreground) },
                    importance = ce.lastOrNull { it.importance >= 0 }?.importance ?: -1,
                    peakHour = newOnes.groupingBy { it.at / HOUR }.eachCount().values.maxOrNull() ?: 0,
                )
            }.sortedWith(compareByDescending<ChannelStats> { it.posted }.thenByDescending { it.updates })
            AppStats(pkg, label, evs.any { it.own }, channels)
        }.sortedWith(compareByDescending<AppStats> { it.posted }.thenByDescending { it.updates }.thenBy { it.appLabel.lowercase() })
    }

    /**
     * What to quieten, most worthwhile first:
     *  - a channel sending at least [minCount] that is swiped away unopened at least [dismissShare]
     *    of the times it is acted on → silence or turn it off;
     *  - an ongoing (persistent / foreground-service) channel → minimise it;
     *  - a channel that sent [burst] or more in a single hour → it comes in bursts;
     *  - the busiest app, when it alone sends a third or more of everything.
     * One suggestion per channel, the first that fits. Own-app channels are included: this app's
     * notifications are fair game too.
     */
    fun suggestions(
        apps: List<AppStats>,
        minCount: Int = 5,
        dismissShare: Double = 0.8,
        burst: Int = 10,
    ): List<Suggestion> {
        val out = mutableListOf<Suggestion>()
        val total = apps.sumOf { it.posted }
        apps.firstOrNull()?.let { top ->
            if (total >= 20 && top.posted * 3 >= total)
                out += Suggestion(SuggestionKind.TOP_APP, top.pkg, top.appLabel, null, null, top.posted, top.posted * 100 / total)
        }
        val perChannel = apps.flatMap { a -> a.channels.map { a to it } }
        for ((a, c) in perChannel.sortedByDescending { it.second.posted + it.second.updates }) {
            val rate = c.dismissRate
            out += when {
                c.posted >= minCount && rate != null && rate >= dismissShare ->
                    Suggestion(SuggestionKind.SILENCE_CHANNEL, a.pkg, a.appLabel, c.channelId, c.channelName, c.posted, (rate * 100).toInt())
                c.ongoing ->
                    Suggestion(SuggestionKind.MINIMIZE_ONGOING, a.pkg, a.appLabel, c.channelId, c.channelName, c.posted + c.updates)
                c.peakHour >= burst ->
                    Suggestion(SuggestionKind.BURSTY, a.pkg, a.appLabel, c.channelId, c.channelName, c.peakHour)
                else -> continue
            }
        }
        return out
    }
}
