package com.knotes.shots

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class ShotNamesTest {
    private val at = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 11, 7, 41, 3) }.timeInMillis

    @Test fun defaultTemplate() =
        assertEquals("2026_12_11-074103_01", ShotNames.fileStem("{stamp}_{n}", at, 1, ""))

    @Test fun sessionToken() {
        assertEquals("WhatsApp-family_03", ShotNames.fileStem("{session}_{n}", at, 3, "WhatsApp family"))
        assertEquals("shot_02", ShotNames.fileStem("{session}_{n}", at, 2, " "))
    }

    @Test fun entryLineEmbedsTheImage() =
        assertEquals(
            "- 07:41:03 ![a_01.png](2026_12_11-074000~J~p2~A.d/a_01.png)",
            ShotNames.entryLine(at, "2026_12_11-074000~J~p2~A.d", "a_01.png"),
        )

    @Test fun linkWithSpacesIsBracketed() =
        assertEquals("<n.d/a 01 bill.png>", ShotNames.link("n.d", "a 01 bill.png"))

    @Test fun renameFollowsPlainLink() {
        val text = "# x\n\n- 07:41:03 ![a_01.png](n.d/a_01.png)\n- 07:42:00 ![a_02.png](n.d/a_02.png)\n"
        val out = CompanionLinks.rewrite(text, "n.d", "a_01.png", "a_01 bill.png")
        assertEquals("# x\n\n- 07:41:03 ![a_01 bill.png](<n.d/a_01 bill.png>)\n- 07:42:00 ![a_02.png](n.d/a_02.png)\n", out)
    }

    @Test fun renameFollowsBracketedAndEncodedLinks() {
        val text = "see [it](<n.d/a 1.png>) and ![x](n.d/a%201.png)"
        val out = CompanionLinks.rewrite(text, "n.d", "a 1.png", "a 1 receipt.png")
        assertEquals("see [it](<n.d/a 1 receipt.png>) and ![x](<n.d/a 1 receipt.png>)", out)
    }

    @Test fun unrelatedTextUntouched() {
        val text = "a_01.png is mentioned but not linked"
        assertTrue(CompanionLinks.rewrite(text, "n.d", "a_01.png", "b.png") == text)
    }
}
