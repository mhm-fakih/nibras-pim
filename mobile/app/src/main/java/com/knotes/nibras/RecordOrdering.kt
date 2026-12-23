package com.knotes.nibras

import android.content.Context
import java.text.Collator
import java.util.Locale

/**
 * How a server list (Tasks, Resources, Notes…) is grouped and sorted on the phone: by any of the
 * fields its cards show — type, context, status, priority, department — or, for sorting, by the
 * summary A→Z. Kept free of Compose so it can be unit-tested.
 */
enum class RecordField(val key: String) {
    TYPE("type"), CONTEXT("context"), STATUS("status"), PRIORITY("priority"), DEPARTMENT("department");

    /** The record's value for this field, blank when it has none. */
    fun valueOf(r: NibrasRecord): String = when (this) {
        TYPE -> r.typeName.ifBlank { r.resourceType }.ifBlank { r.subtype }
        CONTEXT -> r.context.takeIf { it != "-" }.orEmpty()
        STATUS -> r.status
        PRIORITY -> r.priority?.let { "p$it" }.orEmpty()
        DEPARTMENT -> r.department
    }

    companion object {
        fun of(key: String?): RecordField? = entries.firstOrNull { it.key == key }
    }
}

/** Group by a field, or not at all (null field). */
data class RecordOrder(val groupBy: RecordField?, val sortBy: SortKey)

/** Sort by the server's own order, the summary A→Z, or one of the fields. */
sealed interface SortKey {
    val key: String

    data object Server : SortKey { override val key = "server" }
    data object Summary : SortKey { override val key = "summary" }
    /** Most recently changed first. */
    data object Updated : SortKey { override val key = "updated" }
    data class Field(val field: RecordField) : SortKey { override val key = field.key }

    companion object {
        fun of(key: String?): SortKey = when (key) {
            Summary.key -> Summary
            Updated.key -> Updated
            null, Server.key -> Server
            else -> RecordField.of(key)?.let { Field(it) } ?: Server
        }
    }
}

/** Label of the group for records without a value. */
const val NO_VALUE = "—"

object RecordOrdering {
    private val collator: Collator = Collator.getInstance(Locale.ROOT).apply { strength = Collator.PRIMARY }

    /** What each page grouped by before the choice existed: resources by type, tasks by context… */
    fun defaultGroup(code: String): RecordField? = when (code) {
        "R", "P", "J" -> RecordField.TYPE
        "T" -> RecordField.CONTEXT
        else -> null
    }

    /** The fields worth offering for [records]: those at least one record has a value for. */
    fun availableFields(records: List<NibrasRecord>): List<RecordField> =
        RecordField.entries.filter { f -> records.any { f.valueOf(it).isNotBlank() } }

    /**
     * [records] in [sort] order. Stable, so ties keep the server's order; records with no value
     * for the field go last. Priority runs high to low, everything else A→Z.
     */
    fun sorted(records: List<NibrasRecord>, sort: SortKey): List<NibrasRecord> = when (sort) {
        SortKey.Server -> records
        SortKey.Summary -> records.sortedWith { a, b ->
            blankLast(a.summary.trim(), b.summary.trim()) ?: collator.compare(a.summary.trim(), b.summary.trim())
        }
        // ISO timestamps sort as text; newest first, records without one last.
        SortKey.Updated -> records.sortedWith { a, b -> blankLast(a.lastUpdated, b.lastUpdated) ?: b.lastUpdated.compareTo(a.lastUpdated) }
        is SortKey.Field -> if (sort.field == RecordField.PRIORITY) {
            records.sortedWith(compareBy<NibrasRecord> { it.priority == null }.thenByDescending { it.priority ?: 0 })
        } else {
            records.sortedWith { a, b ->
                val x = sort.field.valueOf(a)
                val y = sort.field.valueOf(b)
                blankLast(x, y) ?: collator.compare(x, y)
            }
        }
    }

    /**
     * [records] split by [field] into (label, records) pairs: priority high to low, other fields
     * A→Z, the records with no value last under [NO_VALUE]. Each group keeps the order it was given.
     */
    fun grouped(records: List<NibrasRecord>, field: RecordField): List<Pair<String, List<NibrasRecord>>> {
        val groups = records.groupBy { field.valueOf(it).ifBlank { NO_VALUE } }
        val keys = groups.keys.sortedWith { a, b ->
            when {
                a == b -> 0
                a == NO_VALUE -> 1
                b == NO_VALUE -> -1
                field == RecordField.PRIORITY ->
                    (b.removePrefix("p").toIntOrNull() ?: 0).compareTo(a.removePrefix("p").toIntOrNull() ?: 0)
                else -> collator.compare(a, b)
            }
        }
        return keys.map { it to groups.getValue(it) }
    }

    private fun blankLast(a: String, b: String): Int? = when {
        a.isBlank() && b.isBlank() -> 0
        a.isBlank() -> 1
        b.isBlank() -> -1
        else -> null
    }

    // ------------------------------------------------------------------ saved choice, per page

    private const val PREFS = "knotes_list_order"
    private const val NONE = "none"

    fun load(context: Context, code: String): RecordOrder {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val g = p.getString("group_$code", null)
        val group = if (g == null) defaultGroup(code) else RecordField.of(g)
        return RecordOrder(group, SortKey.of(p.getString("sort_$code", null)))
    }

    fun save(context: Context, code: String, order: RecordOrder) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("group_$code", order.groupBy?.key ?: NONE)
            .putString("sort_$code", order.sortBy.key)
            .apply()
    }
}
