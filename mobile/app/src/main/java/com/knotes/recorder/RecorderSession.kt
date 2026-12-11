package com.knotes.recorder

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

enum class SessionKind {
    /** Opened and closed by hand (start of a drive, end of it); recordings made inside go to one note. */
    NORMAL,
    /** Records the whole time; kept or cleared at the end. */
    CONSTANT,
    /** Opened by a recording made with no session; closes when that recording stops. */
    SINGLE,
}

/** One recording of a session, as listed in its note. */
data class Clip(val fileName: String, val startedAt: Long, val durationMs: Long)

data class RecSession(
    val kind: SessionKind,
    val label: String,
    val startedAt: Long,
    /** The session's note, in the notes folder; its companion folder holds the audio. */
    val notePath: String,
    val clips: List<Clip> = emptyList(),
    /** What the recorder last wrote to the note — a note still equal to it was not edited by hand. */
    val lastWritten: String = "",
) {
    val companionDir: java.io.File
        get() = java.io.File(notePath).let { java.io.File(it.parentFile, it.nameWithoutExtension + com.knotes.COMPANION_SUFFIX) }

    val totalMs: Long get() = clips.sumOf { it.durationMs }

    fun toJson(): String = JSONObject()
        .put("kind", kind.name).put("label", label).put("startedAt", startedAt)
        .put("notePath", notePath).put("lastWritten", lastWritten)
        .put("clips", JSONArray().apply {
            clips.forEach { put(JSONObject().put("f", it.fileName).put("t", it.startedAt).put("d", it.durationMs)) }
        })
        .toString()

    companion object {
        fun fromJson(s: String?): RecSession? = s?.takeIf { it.isNotBlank() }?.let {
            runCatching {
                val o = JSONObject(it)
                val arr = o.optJSONArray("clips") ?: JSONArray()
                RecSession(
                    kind = SessionKind.valueOf(o.getString("kind")),
                    label = o.optString("label"),
                    startedAt = o.getLong("startedAt"),
                    notePath = o.getString("notePath"),
                    lastWritten = o.optString("lastWritten"),
                    clips = (0 until arr.length()).map { i ->
                        arr.getJSONObject(i).let { c -> Clip(c.getString("f"), c.getLong("t"), c.getLong("d")) }
                    },
                )
            }.getOrNull()
        }

        private const val PREFS = "knotes_recorder_session"
        private const val K = "session"

        fun loadSaved(context: Context): RecSession? =
            fromJson(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(K, null))

        fun save(context: Context, s: RecSession?) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
                if (s == null) remove(K) else putString(K, s.toJson())
            }.commit()
        }
    }
}

/** What the page and the notification show. */
data class RecState(
    val session: RecSession? = null,
    /** A recording is open (running or paused). */
    val recording: Boolean = false,
    val paused: Boolean = false,
    /** The open recording's length so far, at [sinceElapsed] (elapsedRealtime) — add the time since when running. */
    val clipMs: Long = 0,
    val sinceElapsed: Long = 0,
    val error: String? = null,
)
