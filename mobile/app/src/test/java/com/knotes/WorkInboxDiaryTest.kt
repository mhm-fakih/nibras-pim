package com.knotes

import com.knotes.nibras.Diary
import com.knotes.nibras.DiaryEntry
import com.knotes.nibras.DiaryPage
import com.knotes.nibras.WorkCapture
import com.knotes.nibras.WorkInbox
import com.knotes.nibras.WorkOp
import com.knotes.nibras.WorkRef
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** The offline overlays of the Work inbox and the Diary: what the screen shows before the server answers. */
class WorkInboxDiaryTest {

    private fun cap(id: Long, state: String = "raw", goalId: Long? = null) = WorkCapture(
        id, "text $id", "note", null, state, goalId, null, "2026-11-30T10:00:00",
        listOf(WorkRef("goals", 7, "Goal seven", "inp"), WorkRef("tasks", 9, "Task nine", "not-s")),
    )

    @Test
    fun parkedOfflineLeavesTheInbox() {
        val v = WorkInbox.view(listOf(cap(1), cap(2)), listOf(WorkOp("k", "state", 1, state = "parked")))
        assertEquals("parked", v.first { it.id == 1L }.state)
        assertTrue(v.first { it.id == 1L }.pending)
        assertEquals("raw", v.first { it.id == 2L }.state)
    }

    @Test
    fun linkToGoalFilesItUnderTheGoalWithItsTitle() {
        val v = WorkInbox.view(listOf(cap(1)), listOf(WorkOp("k", "link", 1, module = "goals", recordId = 7)))
        assertEquals("linked", v[0].state)
        assertEquals(7L, v[0].goalId)
        assertEquals("Goal seven", v[0].goalTitle)
    }

    @Test
    fun linkToTaskAndPromoteLeaveEveryTab() {
        val v = WorkInbox.view(
            listOf(cap(1, "linked", goalId = 7), cap(2)),
            listOf(WorkOp("a", "link", 2, module = "tasks", recordId = 9), WorkOp("b", "promote", 1)),
        )
        assertNull(v.first { it.id == 2L }.goalId)
        assertEquals("linked", v.first { it.id == 2L }.state)
        assertEquals("promoted", v.first { it.id == 1L }.state)
    }

    @Test
    fun captureMadeOfflineShowsFirstAndCanBeParked() {
        val v = WorkInbox.view(
            listOf(cap(1)),
            listOf(WorkOp("c", "create", -5, text = "new thing"), WorkOp("d", "state", -5, state = "parked")),
        )
        assertEquals(-5L, v[0].id)
        assertEquals("new thing", v[0].text)
        assertEquals("parked", v[0].state)
    }

    @Test
    fun actionOnACaptureNoLongerSavedIsIgnored() {
        val v = WorkInbox.view(listOf(cap(1)), listOf(WorkOp("k", "state", 99, state = "parked")))
        assertEquals(listOf(1L), v.map { it.id })
    }

    @Test
    fun captureJsonWithNullsAndNoGoal() {
        val c = WorkCapture.fromJson(JSONObject("""{"id":3,"text":"x","source":"note","sourceRef":"2026_11_28-182519","state":"raw","dateCreated":"2026-11-30T17:51:35","suggestions":[{"module":"tasks","id":4,"title":"T"}]}"""))!!
        assertNull(c.goalId)
        assertEquals("2026_11_28-182519", c.sourceRef)
        assertNull(c.suggestions[0].status)
    }

    private val d = LocalDate.of(2026, 12, 1)

    @Test
    fun diaryEntryGoesBelowTheSavedPageABlankLineApart() {
        val text = Diary.withPending("First line\n\nSecond\n", listOf(DiaryEntry("k", d, "[06:58] جديد")))
        assertEquals("First line\n\nSecond\n\n[06:58] جديد", text)
    }

    @Test
    fun diaryEntryOnAnEmptyDayIsThePage() {
        assertEquals("[07:00] x", Diary.withPending("", listOf(DiaryEntry("k", d, "[07:00] x"))))
    }

    @Test
    fun diaryEntryAlreadyOnTheServerIsNotShownTwice() {
        val text = Diary.withPending("a\n\n[07:00] x", listOf(DiaryEntry("k", d, "[07:00] x")))
        assertEquals("a\n\n[07:00] x", text)
    }

    @Test
    fun diaryPagePreviewSkipsMarkdownMarks() {
        assertEquals("Title", DiaryPage(d, 1, "\n# Title\n- item", null).preview)
        assertEquals("", DiaryPage(d, null, "", null).preview)
        assertEquals("نص حقيقي", DiaryPage(d, 1, "?\n■■■\nنص حقيقي", null).preview)
    }

    @Test
    fun diaryPageJsonWithoutJournal() {
        val p = DiaryPage.fromJson(JSONObject("""{"date":"2026-12-01","description":""}"""))!!
        assertNull(p.id)
        assertEquals("", p.text)
    }
}
