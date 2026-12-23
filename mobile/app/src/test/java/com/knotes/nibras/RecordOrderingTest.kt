package com.knotes.nibras

import org.junit.Assert.assertEquals
import org.junit.Test

class RecordOrderingTest {
    private fun rec(id: String, summary: String, status: String = "", priority: Int? = null,
                    department: String = "", typeName: String = "", context: String = "") = NibrasRecord(
        type = "T", ecode = "T", id = id, summary = summary, description = "", meta = "",
        context = context, date = "", textDate = "", color = "", language = "", resourceType = "",
        subtype = "", startDate = "", endDate = "", fulltext = "", files = emptyList(),
        status = status, priority = priority, department = department, typeName = typeName,
    )

    private val a = rec("1", "banana", status = "Open", priority = 2, department = "d2 Work")
    private val b = rec("2", "apple", status = "Done", priority = 5)
    private val c = rec("3", "Cherry", priority = null, department = "d1 Home")
    private val all = listOf(a, b, c)

    @Test fun summaryAtoZIgnoresCase() =
        assertEquals(listOf("2", "1", "3"), RecordOrdering.sorted(all, SortKey.Summary).map { it.id })

    @Test fun priorityHighFirstBlanksLast() =
        assertEquals(listOf("2", "1", "3"), RecordOrdering.sorted(all, SortKey.Field(RecordField.PRIORITY)).map { it.id })

    @Test fun updatedNewestFirstBlanksLast() {
        val x = rec("7", "x").copy(lastUpdated = "2026-12-01T10:00:00")
        val y = rec("8", "y").copy(lastUpdated = "2026-12-15T09:30:00")
        val z = rec("9", "z")
        assertEquals(listOf("8", "7", "9"), RecordOrdering.sorted(listOf(x, z, y), SortKey.Updated).map { it.id })
    }

    @Test fun serverOrderUnchanged() = assertEquals(all, RecordOrdering.sorted(all, SortKey.Server))

    @Test fun groupsAlphabeticalNoValueLast() {
        val g = RecordOrdering.grouped(all, RecordField.DEPARTMENT)
        assertEquals(listOf("d1 Home", "d2 Work", NO_VALUE), g.map { it.first })
    }

    @Test fun priorityGroupsHighFirst() {
        val g = RecordOrdering.grouped(all, RecordField.PRIORITY)
        assertEquals(listOf("p5", "p2", NO_VALUE), g.map { it.first })
    }

    @Test fun onlyFieldsWithValuesOffered() =
        assertEquals(listOf(RecordField.STATUS, RecordField.PRIORITY, RecordField.DEPARTMENT),
            RecordOrdering.availableFields(all))

    @Test fun sortKeyRoundTrips() {
        listOf(SortKey.Server, SortKey.Summary, SortKey.Updated, SortKey.Field(RecordField.STATUS))
            .forEach { assertEquals(it, SortKey.of(it.key)) }
    }
}
