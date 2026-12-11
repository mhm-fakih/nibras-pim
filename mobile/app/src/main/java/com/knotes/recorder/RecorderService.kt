package com.knotes.recorder

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaRecorder
import android.media.MediaScannerConnection
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.knotes.MainActivity
import com.knotes.NoteFiles
import com.knotes.R
import com.knotes.SettingsStore
import com.knotes.ui.RECORDER_DEST
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The voice recorder: a foreground service of the microphone type, alive for as long as a session
 * is open, so the notification's buttons can start a recording with the screen off or the phone in
 * a holder — Android only lets an app use the mic from the background when a microphone service
 * was started while the app was on screen.
 *
 * A session is one note in the notes folder; every recording made in it is saved in that note's
 * companion folder (`<note>.d/`) and listed in the note as it ends. Everything goes through
 * [Intent] actions, from the page and the notification alike, so there is one path for each.
 */
class RecorderService : Service() {

    private var recorder: MediaRecorder? = null
    private var clipFile: File? = null
    private var clipStartedAt = 0L
    /** Recorded time before the last resume; the running part is counted from [runningSince]. */
    private var clipBanked = 0L
    private var runningSince = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
        if (_state.value.session == null) {
            RecSession.loadSaved(this)?.let { _state.value = RecState(session = it) }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Foreground first, whatever the action: a service started with startForegroundService has
        // seconds to say so, and an action that fails must not take the process down with it.
        goForeground()
        runCatching { handle(intent) }.onFailure {
            Log.w(TAG, "recorder action failed", it)
            _state.value = _state.value.copy(error = it.message ?: it.javaClass.simpleName)
        }
        if (_state.value.session == null) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        } else {
            notifyState()
        }
        return START_NOT_STICKY
    }

    private fun handle(intent: Intent?) {
        when (intent?.action) {
            ACTION_START_SESSION -> {
                val kind = runCatching { SessionKind.valueOf(intent.getStringExtra(EXTRA_KIND) ?: "") }.getOrDefault(SessionKind.NORMAL)
                val label = intent.getStringExtra(EXTRA_LABEL).orEmpty().trim()
                if (_state.value.session == null) openSession(kind, label)
                if (kind == SessionKind.CONSTANT && !_state.value.recording) startClip()
            }
            ACTION_RECORD -> if (!_state.value.recording) {
                if (_state.value.session == null) openSession(SessionKind.SINGLE, "")
                startClip()
            }
            ACTION_STOP -> stopClip(endSingle = true)
            ACTION_TOGGLE -> if (_state.value.recording) stopClip(endSingle = true) else {
                if (_state.value.session == null) openSession(SessionKind.SINGLE, "")
                startClip()
            }
            ACTION_PAUSE -> pause()
            ACTION_RESUME -> resume()
            ACTION_PAUSE_TOGGLE -> if (_state.value.paused) resume() else pause()
            ACTION_END_SESSION -> endSession(clear = false)
            ACTION_DISCARD_SESSION -> endSession(clear = true)
            else -> Unit   // a restart: the saved session is back in the state, nothing is recording
        }
    }

    // ---- sessions ------------------------------------------------------------------------------

    private fun openSession(kind: SessionKind, label: String) {
        val app = SettingsStore(this).value
        val rs = RecorderSettings.load(this)
        val dir = File(app.notesDir).apply { mkdirs() }
        val token = NoteFiles.nowToken(app.timestampFormat)
        val type = rs.noteType.ifBlank { app.effectiveDefaultType.orEmpty() }
        val cat = rs.noteCategory.ifBlank { app.effectiveDefaultCategory.orEmpty() }
        var note = File(dir, NoteFiles.buildName(token, type, app.effectiveDefaultPriority, cat))
        var n = 2
        while (note.exists()) { note = File(dir, NoteFiles.buildName("$token-$n", type, app.effectiveDefaultPriority, cat)); n++ }
        val now = System.currentTimeMillis()
        val title = label.ifBlank {
            getString(if (kind == SessionKind.CONSTANT) R.string.recorder_note_constant else R.string.recorder_note_title)
        }
        val head = "# 🎙 $title — ${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(now))}\n\n"
        note.writeText(head)
        val s = RecSession(kind, label, now, note.absolutePath, lastWritten = head)
        s.companionDir.mkdirs()
        setSession(s)
    }

    private fun setSession(s: RecSession?) {
        RecSession.save(this, s)
        _state.value = _state.value.copy(session = s)
    }

    /** Appends [text] to the session note, keeping anything typed into it meanwhile. */
    private fun appendToNote(s: RecSession, text: String): RecSession {
        val note = File(s.notePath)
        val current = runCatching { note.readText() }.getOrDefault("")
        val updated = (if (current.isEmpty() || current.endsWith("\n")) current else current + "\n") + text
        runCatching { note.writeText(updated) }.onFailure { Log.w(TAG, "note not written", it) }
        return s.copy(lastWritten = updated)
    }

    private fun endSession(clear: Boolean) {
        if (_state.value.recording) stopClip(endSingle = false)
        val s = _state.value.session ?: return
        if (!clear && s.clips.isNotEmpty()) {
            val end = SimpleDateFormat("HH:mm", Locale.US).format(Date())
            appendToNote(s, "\n" + getString(R.string.recorder_note_ended, end, recordings(s.clips.size), RecorderFormats.clock(s.totalMs)) + "\n")
        } else if (!clear && s.clips.isEmpty()) {
            // Nothing was recorded: a note holding only its heading is clutter, unless it was written in.
            dropNoteIfUntouched(s)
        }
        // A cleared session's files are put in the trash by the page (Android asks the user there);
        // the service hands it over and lets go of it.
        if (clear) _pendingClear.value = _state.value.session
        setSession(null)
        _state.value = RecState()
        vibrate(longArrayOf(0, 60, 80, 60))
    }

    // ---- recordings ----------------------------------------------------------------------------

    private fun startClip() {
        val s = _state.value.session ?: return
        val rs = RecorderSettings.load(this)
        val format = rs.effectiveFormat
        val spec = RecorderFormats.spec(format, rs.quality)
        val now = System.currentTimeMillis()
        val index = s.clips.size + 1
        val dir = s.companionDir.apply { mkdirs() }
        val stem = RecorderFormats.fileStem(rs.nameTemplate, now, index, s.label)
        var file = File(dir, "$stem.${format.ext}")
        var n = 2
        while (file.exists()) { file = File(dir, "$stem-$n.${format.ext}"); n++ }

        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else @Suppress("DEPRECATION") MediaRecorder()
        try {
            r.setAudioSource(rs.effectiveSource.androidSource)
            when (format) {
                RecFormat.M4A -> {
                    r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                    r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                }
                RecFormat.OPUS -> {
                    r.setOutputFormat(MediaRecorder.OutputFormat.OGG)
                    r.setAudioEncoder(MediaRecorder.AudioEncoder.OPUS)
                }
                RecFormat.AMR_WB -> {
                    r.setOutputFormat(MediaRecorder.OutputFormat.AMR_WB)
                    r.setAudioEncoder(MediaRecorder.AudioEncoder.AMR_WB)
                }
            }
            r.setAudioChannels(1)
            r.setAudioSamplingRate(spec.sampleRate)
            r.setAudioEncodingBitRate(spec.bitRate)
            r.setOutputFile(file.absolutePath)
            if (s.kind == SessionKind.CONSTANT && rs.chunkMinutes > 0) {
                r.setMaxDuration(rs.chunkMinutes * 60_000)
                r.setOnInfoListener { _, what, _ ->
                    // The chunk is full: close it and carry straight on in a new file.
                    if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) {
                        runCatching { stopClip(endSingle = false, quiet = true); startClip(); notifyState() }
                    }
                }
            }
            r.setOnErrorListener { _, what, extra ->
                Log.w(TAG, "recorder error $what/$extra")
                runCatching { stopClip(endSingle = true); notifyState() }
            }
            r.prepare()
            r.start()
        } catch (t: Throwable) {
            runCatching { r.release() }
            file.delete()
            if (s.kind == SessionKind.SINGLE && s.clips.isEmpty()) { dropNoteIfUntouched(s); setSession(null) }
            throw t
        }
        recorder = r
        clipFile = file
        clipStartedAt = now
        clipBanked = 0
        runningSince = SystemClock.elapsedRealtime()
        _state.value = _state.value.copy(recording = true, paused = false, clipMs = 0, sinceElapsed = runningSince, error = null)
        vibrate(longArrayOf(0, 80))
    }

    private fun pause() {
        val r = recorder ?: return
        if (_state.value.paused || Build.VERSION.SDK_INT < 24) return
        r.pause()
        clipBanked += SystemClock.elapsedRealtime() - runningSince
        _state.value = _state.value.copy(paused = true, clipMs = clipBanked, sinceElapsed = SystemClock.elapsedRealtime())
        vibrate(longArrayOf(0, 40))
    }

    private fun resume() {
        val r = recorder ?: return
        if (!_state.value.paused || Build.VERSION.SDK_INT < 24) return
        r.resume()
        runningSince = SystemClock.elapsedRealtime()
        _state.value = _state.value.copy(paused = false, clipMs = clipBanked, sinceElapsed = runningSince)
        vibrate(longArrayOf(0, 40))
    }

    /**
     * Closes the open recording and lists it in the note. A recording too short to hold any sound
     * (MediaRecorder refuses to stop one) is deleted rather than listed. [endSingle] closes a
     * session that was opened by this recording alone.
     */
    private fun stopClip(endSingle: Boolean, quiet: Boolean = false) {
        val r = recorder ?: return
        val file = clipFile
        val duration = clipBanked + if (_state.value.paused) 0 else SystemClock.elapsedRealtime() - runningSince
        val ok = runCatching { r.stop() }.isSuccess
        runCatching { r.release() }
        recorder = null
        clipFile = null
        _state.value = _state.value.copy(recording = false, paused = false, clipMs = 0)
        var s = _state.value.session ?: return
        if (file != null) {
            if (ok && file.length() > 0) {
                val companion = s.companionDir.name
                s = appendToNote(s, RecorderFormats.entryLine(clipStartedAt, companion, file.name, duration) + "\n")
                s = s.copy(clips = s.clips + Clip(file.name, clipStartedAt, duration))
                // Indexed straight away, so the player and other apps see it, and so it can be trashed.
                runCatching { MediaScannerConnection.scanFile(this, arrayOf(file.absolutePath), null, null) }
            } else {
                file.delete()
            }
        }
        setSession(s)
        if (!quiet) vibrate(longArrayOf(0, 50, 60, 50))
        if (endSingle && s.kind == SessionKind.SINGLE) {
            if (s.clips.isEmpty()) dropNoteIfUntouched(s)
            setSession(null)
            _state.value = RecState()
        }
    }

    private fun dropNoteIfUntouched(s: RecSession) {
        val note = File(s.notePath)
        val text = runCatching { note.readText() }.getOrNull() ?: return
        if (text == s.lastWritten && s.companionDir.listFiles().isNullOrEmpty()) {
            note.delete()
            s.companionDir.delete()
        }
    }

    override fun onDestroy() {
        // Whatever ends the service, a recording in progress is closed properly so its file plays.
        if (recorder != null) runCatching { stopClip(endSingle = true, quiet = true) }
        super.onDestroy()
    }

    // ---- notification --------------------------------------------------------------------------

    private fun goForeground() {
        val type = if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
        ServiceCompat.startForeground(this, NOTIF_ID, buildNotification(), type)
    }

    private fun notifyState() {
        runCatching { getSystemService(NotificationManager::class.java)?.notify(NOTIF_ID, buildNotification()) }
    }

    private fun action(action: String, req: Int): PendingIntent = PendingIntent.getService(
        this, req, Intent(this, RecorderService::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun buildNotification(): Notification {
        val st = _state.value
        val s = st.session
        val open = PendingIntent.getActivity(
            this, RECORDER_DEST.hashCode(),
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(MainActivity.EXTRA_DEST, RECORDER_DEST),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val title = when {
            st.recording && st.paused -> getString(R.string.recorder_paused)
            st.recording -> getString(R.string.recorder_recording)
            else -> getString(R.string.recorder_session_open)
        }
        val label = s?.label?.ifBlank { null } ?: getString(
            if (s?.kind == SessionKind.CONSTANT) R.string.recorder_note_constant else R.string.recorder_note_title
        )
        val b = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(title)
            .setContentText(getString(R.string.recorder_notif_text, label, recordings(s?.clips?.size ?: 0)))
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
        if (st.recording && !st.paused) {
            b.setUsesChronometer(true).setWhen(System.currentTimeMillis() - st.clipMs - (SystemClock.elapsedRealtime() - st.sinceElapsed)).setShowWhen(true)
        }
        if (st.recording) {
            b.addAction(0, getString(R.string.recorder_stop), action(ACTION_STOP, 1))
            if (Build.VERSION.SDK_INT >= 24) {
                b.addAction(0, getString(if (st.paused) R.string.recorder_resume else R.string.recorder_pause), action(ACTION_PAUSE_TOGGLE, 2))
            }
        } else if (s != null) {
            b.addAction(0, getString(R.string.recorder_record), action(ACTION_RECORD, 3))
        }
        if (s != null && s.kind != SessionKind.SINGLE) {
            b.addAction(0, getString(R.string.recorder_end_session), action(ACTION_END_SESSION, 4))
        }
        return b.build()
    }

    private fun recordings(n: Int) = resources.getQuantityString(R.plurals.recorder_n_recordings, n, n)

    private fun vibrate(pattern: LongArray) {
        if (!RecorderSettings.load(this).vibrate) return
        runCatching {
            val v = getSystemService(Vibrator::class.java) ?: return
            if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createWaveform(pattern, -1))
            else @Suppress("DEPRECATION") v.vibrate(pattern, -1)
        }
    }

    companion object {
        private const val TAG = "RecorderService"
        private const val CHANNEL = "voice_recorder_v2"
        private const val NOTIF_ID = 4801

        const val ACTION_START_SESSION = "com.knotes.recorder.START_SESSION"
        const val ACTION_RECORD = "com.knotes.recorder.RECORD"
        const val ACTION_STOP = "com.knotes.recorder.STOP"
        const val ACTION_TOGGLE = "com.knotes.recorder.TOGGLE"
        const val ACTION_PAUSE = "com.knotes.recorder.PAUSE"
        const val ACTION_RESUME = "com.knotes.recorder.RESUME"
        const val ACTION_PAUSE_TOGGLE = "com.knotes.recorder.PAUSE_TOGGLE"
        const val ACTION_END_SESSION = "com.knotes.recorder.END_SESSION"
        /** Ends the session without the closing line; the page then trashes its files. */
        const val ACTION_DISCARD_SESSION = "com.knotes.recorder.DISCARD_SESSION"
        const val EXTRA_KIND = "kind"
        const val EXTRA_LABEL = "label"

        private val _pendingClear = MutableStateFlow<RecSession?>(null)
        /** A session ended with Clear, waiting for the page to trash its recordings. */
        val pendingClear: StateFlow<RecSession?> = _pendingClear.asStateFlow()
        fun clearHandled() { _pendingClear.value = null }

        private val _state = MutableStateFlow(RecState())
        val state: StateFlow<RecState> = _state.asStateFlow()

        /** The saved session back in the state after a restart, before the service runs. */
        fun restore(context: Context) {
            if (_state.value.session == null) RecSession.loadSaved(context)?.let { _state.value = RecState(session = it) }
        }

        fun send(context: Context, action: String, kind: SessionKind? = null, label: String? = null) {
            val i = Intent(context, RecorderService::class.java).setAction(action)
            kind?.let { i.putExtra(EXTRA_KIND, it.name) }
            label?.let { i.putExtra(EXTRA_LABEL, it) }
            ContextCompat.startForegroundService(context, i)
        }

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < 26) return
            // The first channel was low importance, which shows the notification folded, its buttons hidden.
            runCatching { context.getSystemService(NotificationManager::class.java)?.deleteNotificationChannel("voice_recorder") }
            context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.recorder_channel), NotificationManager.IMPORTANCE_DEFAULT).apply {
                    setSound(null, null)
                    enableVibration(false)
                    setShowBadge(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
            )
        }
    }
}
