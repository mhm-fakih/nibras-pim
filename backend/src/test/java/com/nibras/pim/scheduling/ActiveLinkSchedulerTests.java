package com.nibras.pim.scheduling;

import com.nibras.pim.web.dto.CalendarEventDto;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ActiveLinkSchedulerTests {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 7, 17, 30);

    private static CalendarEventDto ev(String module, Long id, Long series, String title,
                                       LocalDateTime start, LocalDateTime end) {
        return new CalendarEventDto(module, id, title, null, start, end, null, null, null,
                series, series != null ? start : null, id == null);
    }

    @Test
    void picksTheLatestActivePerModule() {
        var evs = List.of(
                ev("planners", 1L, null, "Old", NOW.minusHours(3), NOW.minusHours(1)),
                ev("planners", 2L, null, "Long", NOW.minusHours(2), NOW.plusHours(1)),
                ev("planners", 3L, null, "Short", NOW.minusMinutes(10), NOW.plusMinutes(20)),
                ev("journals", 4L, null, "Board", NOW.minusHours(5), null),        // no end, >1h ago
                ev("journals", 5L, null, "Writing", NOW.minusMinutes(40), null)); // no end, <1h ago
        assertEquals(3L, ActiveLinkScheduler.active(evs, "planners", NOW).orElseThrow().id());
        assertEquals(5L, ActiveLinkScheduler.active(evs, "journals", NOW).orElseThrow().id());
    }

    @Test
    void recurringOccurrenceIsActiveAndFutureIsNot() {
        var evs = List.of(
                ev("planners", null, 9L, "Habit", NOW.minusMinutes(5), NOW.plusMinutes(25)),
                ev("planners", 7L, null, "Later", NOW.plusMinutes(5), NOW.plusHours(1)));
        assertEquals(9L, ActiveLinkScheduler.active(evs, "planners", NOW).orElseThrow().seriesId());
        assertTrue(ActiveLinkScheduler.active(evs, "journals", NOW).isEmpty());
    }

    @Test
    void linkNameIsASafeFileName() {
        assertEquals("a b c", ActiveLinkScheduler.linkName("a/b\nc", "planners", 1));
        assertEquals("hidden", ActiveLinkScheduler.linkName("..hidden", "planners", 1));
        assertEquals("J12", ActiveLinkScheduler.linkName("  ", "journals", 12));
        assertEquals(80, ActiveLinkScheduler.linkName("x".repeat(200), "planners", 1).length());
    }
}
