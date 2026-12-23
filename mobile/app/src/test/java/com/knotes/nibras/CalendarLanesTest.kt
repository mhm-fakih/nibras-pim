package com.knotes.nibras

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalTime

class CalendarLanesTest {
    private fun t(s: String) = LocalTime.parse(s)
    private fun r(a: String, b: String) = t(a) to t(b)

    @Test
    fun aLongClassAndTheShortPlansItCoversShareTheColumn() {
        // 18 Dec: 09:00–11:00, class 11:00–13:30, then 12:30, 13:00, 13:30 back to back
        val slots = CalendarLanes.layoutRanges(listOf(
            r("09:00", "11:00"), r("11:00", "13:30"), r("12:30", "13:00"), r("13:00", "13:30"), r("13:30", "14:00"),
        ))
        assertEquals(CalendarLanes.Slot(0, 1), slots[0])          // touches the class only
        assertEquals(CalendarLanes.Slot(0, 2), slots[1])          // the class
        assertEquals(CalendarLanes.Slot(1, 2), slots[2])          // beside it
        assertEquals(CalendarLanes.Slot(1, 2), slots[3])          // same lane, after 12:30 ends
        assertEquals(CalendarLanes.Slot(0, 1), slots[4])          // starts as the class ends
    }

    @Test
    fun threeAtOnceGetThreeLanes() {
        val slots = CalendarLanes.layoutRanges(listOf(r("10:00", "11:00"), r("10:00", "11:00"), r("10:30", "12:00")))
        assertEquals(setOf(0, 1, 2), slots.map { it.lane }.toSet())
        slots.forEach { assertEquals(3, it.lanes) }
    }
}
