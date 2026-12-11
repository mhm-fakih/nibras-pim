package com.knotes.shots

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaScannerConnection
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.knotes.MainActivity
import com.knotes.NoteFiles
import com.knotes.R
import com.knotes.SettingsStore
import com.knotes.ui.SHOTS_DEST
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A screenshot session: opened by hand (start of a WhatsApp browse, of some reading), closed by
 * hand; every screenshot taken meanwhile is saved in its note's companion folder and listed in the
 * note. A screenshot taken with no session open opens one, which stays open until ended.
 */
data class ShotSession(
    val label: String,
    val startedAt: Long,
    val notePath: String,
    val count: Int = 0,
    val single: Boolean = false,
    /** What was last written to the note — a note still equal to it was not edited by hand. */
    val lastWritten: String = "",
) {
    val companionDir: File
        get() = File(notePath).let { File(it.parentFile, it.nameWithoutExtension + com.knotes.COMPANION_SUFFIX) }

    fun toJson(): String = JSONObject().put("label", label).put("startedAt", startedAt).put("notePath", notePath)
        .put("count", count).put("single", single).put("lastWritten", lastWritten).toString()

    companion object {
        fun fromJson(s: String?): ShotSession? = s?.takeIf { it.isNotBlank() }?.let {
            runCatching {
                val o = JSONObject(it)
                ShotSession(o.optString("label"), o.getLong("startedAt"), o.getString("notePath"),
                    o.optInt("count"), o.optBoolean("single"), o.optString("lastWritten"))
            }.getOrNull()
        }
    }
}

data class ShotState(
    val session: ShotSession? = null,
    val settings: ShotSettings = ShotSettings(),
    /** The accessibility button hid the floating button; it shows again on the next press. */
    val buttonHidden: Boolean = false,
    /** The accessibility button brought the floating button up with no session open. */
    val summoned: Boolean = false,
    /** A screenshot is open in the annotator: the button would sit on top of it. */
    val annotating: Boolean = false,
    /** The last screenshot saved, for the page to show. */
    val last: File? = null,
) {
    val buttonWanted: Boolean get() = !buttonHidden && !annotating && (session != null || settings.buttonAlways || summoned)
}

/** Session state and saving, shared by the page, the accessibility service and the notification. */
object Shots {
    private const val TAG = "Shots"
    private const val PREFS = "knotes_shots_session"
    private const val K = "session"
    const val CHANNEL = "screenshots"
    private const val NOTIF_ID = 7311

    private val _state = MutableStateFlow(ShotState())
    val state: StateFlow<ShotState> = _state.asStateFlow()
    private var loaded = false

    @Synchronized
    fun init(context: Context) {
        if (loaded) return
        loaded = true
        val saved = ShotSession.fromJson(prefs(context).getString(K, null))
        _state.value = ShotState(session = saved, settings = ShotSettings.load(context))
        if (saved != null) notifyState(context.applicationContext)
    }

    fun setAnnotating(on: Boolean) {
        if (_state.value.annotating != on) _state.value = _state.value.copy(annotating = on)
    }

    fun settingsChanged(s: ShotSettings) { _state.value = _state.value.copy(settings = s) }

    /** The accessibility button: hides the floating button when it shows, brings it up when it doesn't. */
    fun toggleButton() {
        val st = _state.value
        _state.value = if (st.buttonWanted) st.copy(buttonHidden = true, summoned = false)
        else st.copy(buttonHidden = false, summoned = true)
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun setSession(context: Context, s: ShotSession?) {
        prefs(context).edit().apply { if (s == null) remove(K) else putString(K, s.toJson()) }.commit()
        val st = _state.value
        _state.value = st.copy(
            session = s,
            // A new session shows the button again; an ended one drops a button brought up without one.
            buttonHidden = if (s != null && st.session == null) false else st.buttonHidden,
            summoned = if (s == null) false else st.summoned,
        )
        notifyState(context.applicationContext)
    }

    // ---- sessions ------------------------------------------------------------------------------

    @Synchronized
    fun start(context: Context, label: String, single: Boolean = false): ShotSession {
        init(context)
        _state.value.session?.let { if (!it.single) return it }
        val app = SettingsStore(context).value
        val ss = _state.value.settings
        val dir = File(app.notesDir).apply { mkdirs() }
        val token = NoteFiles.nowToken(app.timestampFormat)
        val type = ss.noteType.ifBlank { app.effectiveDefaultType.orEmpty() }
        val cat = ss.noteCategory.ifBlank { app.effectiveDefaultCategory.orEmpty() }
        var note = File(dir, NoteFiles.buildName(token, type, app.effectiveDefaultPriority, cat))
        var n = 2
        while (note.exists()) { note = File(dir, NoteFiles.buildName("$token-$n", type, app.effectiveDefaultPriority, cat)); n++ }
        val now = System.currentTimeMillis()
        val title = label.trim().ifBlank { context.getString(R.string.shots_note_title) }
        val head = "# 📷 $title — ${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(now))}\n\n"
        note.writeText(head)
        val s = ShotSession(label.trim(), now, note.absolutePath, single = single, lastWritten = head)
        s.companionDir.mkdirs()
        setSession(context, s)
        return s
    }

    @Synchronized
    fun end(context: Context) {
        init(context)
        val s = _state.value.session ?: return
        if (s.count > 0) {
            if (!s.single) {
                val end = SimpleDateFormat("HH:mm", Locale.US).format(Date())
                append(s, "\n" + context.getString(R.string.shots_note_ended, end, shots(context, s.count)) + "\n")
            }
        } else {
            // Nothing was taken: a note holding only its heading is clutter, unless it was written in.
            val note = File(s.notePath)
            val text = runCatching { note.readText() }.getOrNull()
            if (text == s.lastWritten && s.companionDir.listFiles().isNullOrEmpty()) {
                note.delete()
                s.companionDir.delete()
            }
        }
        setSession(context, null)
    }

    /** Appends [text] to the session note, keeping anything typed into it meanwhile. */
    private fun append(s: ShotSession, text: String): ShotSession {
        val note = File(s.notePath)
        val current = runCatching { note.readText() }.getOrDefault("")
        val updated = (if (current.isEmpty() || current.endsWith("\n")) current else current + "\n") + text
        runCatching { note.writeText(updated) }.onFailure { Log.w(TAG, "note not written", it) }
        return s.copy(lastWritten = updated)
    }

    // ---- screenshots ---------------------------------------------------------------------------

    /**
     * Saves [bitmap] into the open session (a one-shot note when none is open) and lists it in the
     * note. Returns the file, or null when it could not be written.
     */
    @Synchronized
    fun save(context: Context, bitmap: Bitmap): File? {
        init(context)
        val s = _state.value.session ?: start(context, "")
        val ss = _state.value.settings
        val now = System.currentTimeMillis()
        val index = s.count + 1
        val dir = s.companionDir.apply { mkdirs() }
        val stem = ShotNames.fileStem(ss.nameTemplate, now, index, s.label)
        var file = File(dir, "$stem.${ss.format.ext}")
        var n = 2
        while (file.exists()) { file = File(dir, "$stem-$n.${ss.format.ext}"); n++ }
        val ok = runCatching {
            file.outputStream().use { bitmap.compress(ss.format.compressFormat(), if (ss.format.lossy) ss.quality else 100, it) }
        }.onFailure { Log.w(TAG, "screenshot not written", it) }.getOrDefault(false)
        if (!ok) { file.delete(); if (s.count == 0) end(context); return null }
        runCatching { MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), null, null) }
        val written = append(s, ShotNames.entryLine(now, s.companionDir.name, file.name) + "\n").copy(count = index)
        setSession(context, written)
        _state.value = _state.value.copy(last = file)
        return file
    }

    // ---- notification --------------------------------------------------------------------------

    private fun shots(context: Context, n: Int) = context.resources.getQuantityString(R.plurals.shots_n, n, n)

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.shots_channel), NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )
    }

    private fun notifyState(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val s = _state.value.session
        if (s == null || s.single) { runCatching { nm.cancel(NOTIF_ID) }; return }
        ensureChannel(context)
        val open = PendingIntent.getActivity(
            context, SHOTS_DEST.hashCode(),
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(MainActivity.EXTRA_DEST, SHOTS_DEST),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        fun action(a: String, req: Int) = PendingIntent.getBroadcast(
            context, req, Intent(context, ShotActionReceiver::class.java).setAction(a),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val title = s.label.ifBlank { context.getString(R.string.shots_note_title) }
        val b = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle(context.getString(R.string.shots_notif_title, title))
            .setContentText(shots(context, s.count))
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setWhen(s.startedAt).setShowWhen(true)
            .addAction(0, context.getString(R.string.shots_take), action(ShotActionReceiver.ACTION_SHOOT, 1))
            .addAction(0, context.getString(R.string.shots_end_session), action(ShotActionReceiver.ACTION_END, 2))
        runCatching { nm.notify(NOTIF_ID, b.build()) }
    }
}

/** The notification's buttons. */
class ShotActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Shots.init(context)
        when (intent.action) {
            ACTION_SHOOT -> ShotService.shoot(context, fromShade = true)
            ACTION_END -> Shots.end(context)
        }
    }

    companion object {
        const val ACTION_SHOOT = "com.knotes.shots.SHOOT"
        const val ACTION_END = "com.knotes.shots.END"
    }
}
