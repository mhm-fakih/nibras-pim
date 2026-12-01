package com.knotes.nibras

import android.content.Context
import com.knotes.flash.FlashCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.UUID

/** One day's page of the web Diary: the day's summary (smm) journal's description. */
data class DiaryPage(val date: LocalDate, val id: Long?, val text: String, val lastUpdated: String?) {
    val preview: String
        get() = text.lineSequence()
            .map { it.replaceFirst(Regex("""^\s*(#+|[-*+>]|\d+[.)])\s*"""), "").trim() }
            .firstOrNull { line -> line.any { it.isLetter() } }.orEmpty()   // not a bare "?" or "■■■"

    companion object {
        fun fromJson(o: JSONObject): DiaryPage? {
            val date = runCatching { LocalDate.parse(o.optString("date")) }.getOrNull() ?: return null
            return DiaryPage(
                date = date,
                id = if (o.isNull("id") || !o.has("id")) null else o.optLong("id"),
                text = if (o.isNull("description")) "" else o.optString("description"),
                lastUpdated = o.optString("lastUpdated").takeIf { it.isNotBlank() && it != "null" },
            )
        }
    }
}

/** An entry written on the phone, already stamped `[HH:mm] text`, waiting to reach the server. */
data class DiaryEntry(val key: String, val date: LocalDate, val entry: String)

/**
 * The web Diary on the phone, read-only except for adding entries at the end of a day.
 *
 * Every page is kept on the phone (the whole diary is a few hundred kilobytes), so any day reads
 * with no server. Entries are queued and sent in order by [PushCenter]; the server adds each below
 * the page and ignores one it already holds, so a resend after a lost reply cannot double it.
 */
object Diary {

    /** Since the start: the diary is small, and "fully offline" means every day, not the recent ones. */
    private val FROM: LocalDate = LocalDate.of(2000, 1, 1)

    private val _pending = MutableStateFlow<List<DiaryEntry>>(emptyList())
    val pending: StateFlow<List<DiaryEntry>> = _pending.asStateFlow()

    /** Entries the server has taken but the saved pages do not show yet — until the next fetch. */
    private val _sent = MutableStateFlow<List<DiaryEntry>>(emptyList())
    val sent: StateFlow<List<DiaryEntry>> = _sent.asStateFlow()
    private var seeded = false

    @Synchronized
    fun seed(context: Context) {
        if (seeded) return
        seeded = true
        _pending.value = runCatching {
            val a = JSONArray(prefs(context).getString(K_PENDING, "[]") ?: "[]")
            (0 until a.length()).mapNotNull { i ->
                val o = a.getJSONObject(i)
                val d = runCatching { LocalDate.parse(o.optString("date")) }.getOrNull() ?: return@mapNotNull null
                DiaryEntry(o.optString("key"), d, o.optString("entry")).takeIf { it.entry.isNotBlank() }
            }
        }.getOrDefault(emptyList())
    }

    fun cached(context: Context): List<DiaryPage>? =
        FlashCache(context).rawText(FlashCache.DIARY)?.let(::parse)

    fun savedAt(context: Context): Long? = FlashCache(context).savedAt(FlashCache.DIARY)

    private fun parse(raw: String): List<DiaryPage>? = runCatching {
        val a = JSONArray(raw)
        (0 until a.length()).mapNotNull { DiaryPage.fromJson(a.getJSONObject(it)) }
    }.getOrNull()

    /** Fetch every page and keep the answer; null when the server could not be reached. */
    suspend fun refresh(context: Context, base: String): List<DiaryPage>? = withContext(Dispatchers.IO) {
        val raw = runCatching { NibrasApi().fetchDiaryPagesRaw(base, FROM, LocalDate.now().plusDays(1)) }
            .onFailure { android.util.Log.w("knotes.diary", "fetch failed: $it") }
            .getOrNull() ?: return@withContext null
        val list = parse(raw) ?: run { android.util.Log.w("knotes.diary", "unreadable answer: ${raw.take(200)}"); return@withContext null }
        FlashCache(context).saveRaw(FlashCache.DIARY, raw)
        _sent.value = emptyList()
        list
    }

    /** Queue an entry for [date], stamped with the time it was written. */
    fun append(context: Context, date: LocalDate, text: String, time: String) {
        val body = text.trim()
        if (body.isEmpty()) return
        seed(context)
        synchronized(this) {
            _pending.value = _pending.value +
                DiaryEntry(UUID.randomUUID().toString(), date, com.knotes.util.JournalLog.entry(time, body))
            save(context)
        }
    }

    /**
     * A page as it will read once its queued entries arrive: the saved text with them below.
     * An entry the saved copy already holds (sent, but the list not yet re-fetched) is not shown twice.
     */
    fun withPending(text: String, entries: List<DiaryEntry>): String =
        entries.fold(text) { acc, e ->
            if (acc.contains(e.entry)) acc
            else acc.trimEnd().let { if (it.isEmpty()) e.entry else it + "\n\n" + e.entry }
        }

    /** Send queued entries in order; stop at the first that could not reach the server. */
    suspend fun drain(context: Context, base: String): Int {
        seed(context)
        val api = NibrasApi()
        var sent = 0
        for (e in _pending.value.toList()) {
            val code = api.appendDiary(base, e.date, e.entry) ?: break
            if (code >= 500 || code == 401 || code == 408 || code == 429) break
            synchronized(this) {
                _pending.value = _pending.value.filterNot { it.key == e.key }
                save(context)
            }
            if (code in 200..299) _sent.value = _sent.value + e
            sent++
        }
        return sent
    }

    private fun save(context: Context) {
        val a = JSONArray()
        _pending.value.forEach {
            a.put(JSONObject().put("key", it.key).put("date", it.date.toString()).put("entry", it.entry))
        }
        prefs(context).edit().putString(K_PENDING, a.toString()).apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("knotes_diary", Context.MODE_PRIVATE)

    private const val K_PENDING = "pending_entries"
}
