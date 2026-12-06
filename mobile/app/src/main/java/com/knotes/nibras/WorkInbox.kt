package com.knotes.nibras

import android.content.Context
import com.knotes.flash.FlashCache
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** A record the server suggests for a capture (same words, or named by a >hint). */
data class WorkRef(val module: String, val id: Long, val title: String, val status: String?)

/** One work-inbox capture, as GET /api/captures returns it. */
data class WorkCapture(
    val id: Long,
    val text: String,
    val source: String?,
    val sourceRef: String?,
    val state: String,
    val goalId: Long?,
    val goalTitle: String?,
    val dateCreated: String,
    val suggestions: List<WorkRef>,
    /** True while a change to it made on this phone is still waiting to reach the server. */
    val pending: Boolean = false,
) {
    val firstLine: String get() = text.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: ""

    companion object {
        fun fromJson(o: JSONObject): WorkCapture? {
            val id = o.optLong("id", -1L).takeIf { it > 0 } ?: return null
            val sugg = o.optJSONArray("suggestions")?.let { a ->
                (0 until a.length()).mapNotNull { i ->
                    val s = a.optJSONObject(i) ?: return@mapNotNull null
                    WorkRef(
                        module = s.optString("module"),
                        id = s.optLong("id"),
                        title = s.optString("title"),
                        status = s.optString("status").takeIf { it.isNotBlank() && it != "null" },
                    )
                }
            }.orEmpty()
            return WorkCapture(
                id = id,
                text = o.optString("text"),
                source = o.optString("source").takeIf { it.isNotBlank() && it != "null" },
                sourceRef = o.optString("sourceRef").takeIf { it.isNotBlank() && it != "null" },
                state = o.optString("state", "raw"),
                goalId = if (o.isNull("goalId") || !o.has("goalId")) null else o.optLong("goalId"),
                goalTitle = o.optString("goalTitle").takeIf { it.isNotBlank() && it != "null" },
                dateCreated = o.optString("dateCreated"),
                suggestions = sugg,
            )
        }
    }
}

/**
 * A work-inbox action taken on the phone, kept until the server has it — so triage works on a
 * bus as well as at home. [kind]: create (text), state (state), link (module, recordId), promote.
 * Captures made offline have no server id yet; they carry a negative local one so they can be
 * shown, and actions on them wait for… nothing: they are created first, in order, and an action
 * on an unsent capture is folded into it (dropping it before it was ever sent just forgets it).
 */
data class WorkOp(
    val key: String,
    val kind: String,
    val captureId: Long,
    val text: String = "",
    val state: String = "",
    val module: String = "",
    val recordId: Long = 0,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("key", key).put("kind", kind).put("captureId", captureId)
        .put("text", text).put("state", state).put("module", module).put("recordId", recordId)

    companion object {
        fun fromJson(o: JSONObject) = WorkOp(
            key = o.optString("key"),
            kind = o.optString("kind"),
            captureId = o.optLong("captureId"),
            text = o.optString("text"),
            state = o.optString("state"),
            module = o.optString("module"),
            recordId = o.optLong("recordId"),
        )
    }
}

/**
 * The work inbox on the phone: the server's list kept on disk (in [FlashCache], verbatim) and the
 * actions not yet sent ([pending]). What the screen shows is the saved list with those actions
 * already applied, so a capture parked offline looks parked straight away.
 */
object WorkInbox {

    const val RAW = "raw"
    const val PARKED = "parked"
    const val DROPPED = "dropped"
    const val LINKED = "linked"
    const val PROMOTED = "promoted"

    private val _pending = MutableStateFlow<List<WorkOp>>(emptyList())
    val pending: StateFlow<List<WorkOp>> = _pending.asStateFlow()

    /**
     * Actions the server has taken but the saved list does not show yet — kept (in memory) until
     * the next fetch, so a parked card does not pop back into the Inbox between the two.
     */
    private val _sent = MutableStateFlow<List<WorkOp>>(emptyList())
    val sent: StateFlow<List<WorkOp>> = _sent.asStateFlow()
    private var seeded = false

    @Synchronized
    fun seed(context: Context) {
        if (seeded) return
        seeded = true
        _pending.value = runCatching {
            val a = JSONArray(prefs(context).getString(K_OPS, "[]") ?: "[]")
            (0 until a.length()).map { WorkOp.fromJson(a.getJSONObject(it)) }.filter { it.key.isNotBlank() }
        }.getOrDefault(emptyList())
    }

    fun cached(context: Context): List<WorkCapture>? =
        FlashCache(context).rawText(FlashCache.WORK_INBOX)?.let(::parse)

    fun savedAt(context: Context): Long? = FlashCache(context).savedAt(FlashCache.WORK_INBOX)

    fun parse(raw: String): List<WorkCapture>? = runCatching {
        val a = JSONArray(raw)
        (0 until a.length()).mapNotNull { WorkCapture.fromJson(a.getJSONObject(it)) }
    }.getOrNull()

    /** Fetch from the server and keep the answer; null when it could not be reached. */
    suspend fun refresh(context: Context, base: String): List<WorkCapture>? {
        val raw = runCatching { NibrasApi().fetchCapturesRaw(base) }
            .onFailure { android.util.Log.w("knotes.inbox", "fetch failed: $it") }
            .getOrNull() ?: return null
        val list = parse(raw) ?: run { android.util.Log.w("knotes.inbox", "unreadable answer: ${raw.take(200)}"); return null }
        FlashCache(context).saveRaw(FlashCache.WORK_INBOX, raw)
        _sent.value = emptyList()
        com.knotes.reminder.WorkInboxWidget.refresh(context)
        return list
    }

    /** The saved list with the unsent actions applied. */
    fun view(saved: List<WorkCapture>, ops: List<WorkOp>): List<WorkCapture> {
        val byId = LinkedHashMap<Long, WorkCapture>()
        ops.filter { it.kind == "create" }.forEach { op ->
            byId[op.captureId] = WorkCapture(op.captureId, op.text, "phone", null, RAW, null, null, "", emptyList(), pending = true)
        }
        saved.forEach { byId[it.id] = it }
        ops.forEach { op ->
            val c = byId[op.captureId] ?: return@forEach
            byId[op.captureId] = when (op.kind) {
                "state" -> c.copy(state = op.state, pending = true)
                "link" -> if (op.module == "goals") {
                    c.copy(state = LINKED, goalId = op.recordId,
                        goalTitle = c.suggestions.firstOrNull { it.module == "goals" && it.id == op.recordId }?.title,
                        pending = true)
                } else c.copy(state = LINKED, goalId = null, pending = true)
                "promote" -> c.copy(state = PROMOTED, pending = true)
                "edit" -> c.copy(text = op.text, pending = true)
                else -> c
            }
        }
        return byId.values.toList()
    }

    fun create(context: Context, text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        add(context, WorkOp(UUID.randomUUID().toString(), "create", -System.currentTimeMillis(), text = t))
    }

    fun setState(context: Context, c: WorkCapture, state: String) =
        add(context, WorkOp(UUID.randomUUID().toString(), "state", c.id, state = state))

    fun link(context: Context, c: WorkCapture, ref: WorkRef) =
        add(context, WorkOp(UUID.randomUUID().toString(), "link", c.id, module = ref.module, recordId = ref.id))

    /** Make a task of it, in the board's Next column. */
    fun promote(context: Context, c: WorkCapture) =
        add(context, WorkOp(UUID.randomUUID().toString(), "promote", c.id))

    private fun add(context: Context, op: WorkOp) {
        seed(context)
        synchronized(this) {
            val ops = _pending.value
            // An unsent capture dropped before it went anywhere: forget both.
            if (op.captureId < 0 && op.kind == "state" && op.state == DROPPED) {
                _pending.value = ops.filterNot { it.captureId == op.captureId }
            } else {
                _pending.value = ops + op
            }
            save(context)
        }
    }

    private fun remove(context: Context, op: WorkOp) = synchronized(this) {
        _pending.value = _pending.value.filterNot { it.key == op.key }
        save(context)
    }

    private fun remapId(context: Context, from: Long, to: Long) = synchronized(this) {
        _pending.value = _pending.value.map { if (it.captureId == from) it.copy(captureId = to) else it }
        save(context)
    }

    /**
     * Send the actions in the order they were taken. Stops at the first one the server could not
     * be reached for (so order holds); lets go of one the server answered, even with a refusal —
     * a 4xx means it was triaged elsewhere or already done, and retrying it would never succeed.
     * Returns how many went.
     */
    suspend fun drain(context: Context, base: String): Int {
        seed(context)
        val api = NibrasApi()
        var sent = 0
        for (op in _pending.value.toList()) {
            val current = _pending.value.firstOrNull { it.key == op.key } ?: continue
            if (current.kind != "create" && current.captureId < 0) continue   // its create has not gone yet
            val (path, body) = when (current.kind) {
                "create" -> "" to JSONObject().put("text", current.text).put("source", "phone")
                    .put("sourceRef", current.key.take(36)).put("perLine", false)
                "state" -> "/${current.captureId}/state" to JSONObject().put("state", current.state)
                "link" -> "/${current.captureId}/link" to JSONObject().put("module", current.module).put("recordId", current.recordId)
                "promote" -> "/${current.captureId}/promote" to JSONObject().put("module", "tasks").put("statusCode", "not-s")
                "edit" -> "/${current.captureId}/text" to JSONObject().put("text", current.text)
                else -> { remove(context, current); continue }
            }
            if (current.kind == "create") {
                val id = api.createCapture(base, body) ?: break
                remapId(context, current.captureId, id)
                remove(context, current)
                _sent.value = _sent.value.map { if (it.captureId == current.captureId) it.copy(captureId = id) else it } +
                    current.copy(captureId = id)
                sent++
                continue
            }
            val code = api.sendCaptureOp(base, path, body) ?: break
            if (code >= 500 || code == 401 || code == 408 || code == 429) break
            remove(context, current)
            if (code in 200..299) _sent.value = _sent.value + current
            sent++
        }
        return sent
    }

    private fun save(context: Context) {
        val a = JSONArray().also { arr -> _pending.value.forEach { arr.put(it.toJson()) } }
        prefs(context).edit().putString(K_OPS, a.toString()).apply()
        // The home-screen widget lists the same view; redraw it on every change made here.
        runCatching { com.knotes.reminder.WorkInboxWidget.refresh(context.applicationContext) }
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("knotes_work_inbox", Context.MODE_PRIVATE)

    private const val K_OPS = "pending_ops"
}
