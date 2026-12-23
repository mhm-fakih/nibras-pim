package com.knotes.nibras

import java.time.LocalTime

/**
 * Side-by-side placement for one day's events, so overlapping ones share the column instead of
 * being drawn on top of each other (a 11:00–13:30 class used to hide a 12:30 plan entirely).
 * Events that only touch (one ends as the next starts) don't overlap.
 */
object CalendarLanes {

    /** One event's place: [lane] (0 = the start edge) out of [lanes] in its overlapping group. */
    data class Slot(val lane: Int, val lanes: Int)

    /** Slots for [events] (one day), in the same order as given. */
    fun layout(events: List<CalendarEvent>): List<Slot> =
        layoutRanges(events.map { it.start to it.end })

    fun layoutRanges(ranges: List<Pair<LocalTime, LocalTime>>): List<Slot> {
        val order = ranges.indices.sortedWith(
            compareBy<Int> { ranges[it].first }.thenByDescending { ranges[it].second },
        )
        val lane = IntArray(ranges.size)
        val lanes = IntArray(ranges.size)
        var group = mutableListOf<Int>()
        var laneEnds = mutableListOf<LocalTime>()
        var groupEnd = LocalTime.MIN

        fun closeGroup() {
            group.forEach { lanes[it] = laneEnds.size }
            group = mutableListOf()
            laneEnds = mutableListOf()
        }

        for (i in order) {
            val (start, endRaw) = ranges[i]
            val end = if (endRaw.isAfter(start)) endRaw else start.plusMinutes(1)
            if (group.isNotEmpty() && !start.isBefore(groupEnd)) closeGroup()
            val free = laneEnds.indexOfFirst { !it.isAfter(start) }
            if (free >= 0) {
                lane[i] = free
                laneEnds[free] = end
            } else {
                lane[i] = laneEnds.size
                laneEnds.add(end)
            }
            groupEnd = if (group.isEmpty() || end.isAfter(groupEnd)) end else groupEnd
            group.add(i)
        }
        closeGroup()
        return ranges.indices.map { Slot(lane[it], lanes[it]) }
    }
}
