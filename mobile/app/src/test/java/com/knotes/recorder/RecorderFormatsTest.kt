package com.knotes.recorder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class RecorderFormatsTest {

    private val at = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 10, 14, 31, 5) }.timeInMillis

    @Test fun stampAndNumber() =
        assertEquals("2026_12_10-143105_03", RecorderFormats.fileStem("{stamp}_{n}", at, 3, ""))

    @Test fun sessionLabelIsMadeSafe() =
        assertEquals("Car-tripa_01", RecorderFormats.fileStem("{session}_{n}", at, 1, " Car trip/a "))

    @Test fun blankLabelBecomesRec() =
        assertEquals("rec_12", RecorderFormats.fileStem("{session}_{n}", at, 12, ""))

    @Test fun unsafeOnlyTemplateFallsBack() =
        assertEquals("2026_12_10-143105_01", RecorderFormats.fileStem("~:*", at, 1, ""))

    @Test fun clocks() {
        assertEquals("0:42", RecorderFormats.clock(42_000))
        assertEquals("12:05", RecorderFormats.clock(725_000))
        assertEquals("1:02:09", RecorderFormats.clock(3_729_000))
    }

    @Test fun entryLinksIntoCompanion() {
        assertEquals("- 14:31:05 [a.m4a](n.d/a.m4a) 0:42", RecorderFormats.entryLine(at, "n.d", "a.m4a", 42_000))
        assertTrue(RecorderFormats.entryLine(at, "n.d", "a b.m4a", 1000).contains("(<n.d/a b.m4a>)"))
    }

    @Test fun amrStaysWithinItsModes() =
        RecQuality.entries.forEach { assertTrue(RecorderFormats.spec(RecFormat.AMR_WB, it).bitRate <= 23_850) }

    @Test fun sessionRoundTrips() {
        val s = RecSession(SessionKind.CONSTANT, "Drive", at, "/n/x.md", listOf(Clip("a.m4a", at, 5000)), "head")
        assertEquals(s, RecSession.fromJson(s.toJson()))
    }
}
