package com.knotes

import com.knotes.notiflog.NotifEvent
import com.knotes.notiflog.NotifKind
import com.knotes.notiflog.NotifLogFormat
import com.knotes.notiflog.NotifStats
import com.knotes.notiflog.RemoveWhy
import com.knotes.notiflog.SuggestionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The notification log's line format, its ranking, and the suggestions drawn from it. */
class NotifLogTest {

    private fun ev(kind: NotifKind, pkg: String, ch: String, at: Long = 0, why: RemoveWhy? = null, ongoing: Boolean = false, summary: Boolean = false) =
        NotifEvent(kind, at, pkg, pkg.uppercase(), ch, "$ch name", ongoing = ongoing, groupSummary = summary, why = why)

    @Test fun lineRoundTrips_andTabsInTitlesAreFlattened() {
        val e = NotifEvent(NotifKind.REMOVED, 42, "a.b", "A\tB", "c", "Chan", "msg", ongoing = true, own = true, importance = 3, title = "hi\nthere", why = RemoveWhy.DISMISSED)
        val back = NotifLogFormat.decode(NotifLogFormat.encode(e))!!
        assertEquals("A B", back.appLabel)
        assertEquals("hi there", back.title)
        assertEquals(RemoveWhy.DISMISSED, back.why)
        assertTrue(back.ongoing && back.own)
        assertEquals(3, back.importance)
        assertNull(NotifLogFormat.decode("garbage"))
    }

    @Test fun rankingCountsNewOnly_notUpdatesOrSummaries() {
        val events = listOf(
            ev(NotifKind.POSTED, "x", "c1"), ev(NotifKind.UPDATED, "x", "c1"), ev(NotifKind.UPDATED, "x", "c1"),
            ev(NotifKind.POSTED, "y", "c1"), ev(NotifKind.POSTED, "y", "c2"), ev(NotifKind.POSTED, "y", "c2", summary = true),
        )
        val apps = NotifStats.aggregate(events)
        assertEquals(listOf("y", "x"), apps.map { it.pkg })
        assertEquals(2, apps[0].posted)
        assertEquals(2, apps[1].updates)
        assertEquals(1, apps[0].channels.first { it.channelId == "c2" }.summaries)
    }

    @Test fun mostlyDismissedChannelIsSuggestedForSilencing() {
        val events = (0 until 6).flatMap { i ->
            listOf(ev(NotifKind.POSTED, "promo", "deals", at = i * 7_200_000L),
                ev(NotifKind.REMOVED, "promo", "deals", why = if (i == 0) RemoveWhy.CLICKED else RemoveWhy.DISMISSED))
        } + listOf(ev(NotifKind.POSTED, "music", "playback", ongoing = true))
        val s = NotifStats.suggestions(NotifStats.aggregate(events))
        val silence = s.first { it.kind == SuggestionKind.SILENCE_CHANNEL }
        assertEquals("deals", silence.channelId)
        assertEquals(83, silence.percent)
        assertTrue(s.any { it.kind == SuggestionKind.MINIMIZE_ONGOING && it.pkg == "music" })
    }

    @Test fun burstInOneHourIsFlagged_spreadOutIsNot() {
        val burst = (0 until 12).map { ev(NotifKind.POSTED, "chat", "grp", at = 1_000L * it) }
        val spread = (0 until 12).map { ev(NotifKind.POSTED, "mail", "inbox", at = 3_600_000L * it) }
        val s = NotifStats.suggestions(NotifStats.aggregate(burst + spread))
        assertTrue(s.any { it.kind == SuggestionKind.BURSTY && it.pkg == "chat" && it.count == 12 })
        assertTrue(s.none { it.kind == SuggestionKind.BURSTY && it.pkg == "mail" })
    }
}
