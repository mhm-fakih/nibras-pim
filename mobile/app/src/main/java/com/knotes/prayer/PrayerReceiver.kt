package com.knotes.prayer

import com.knotes.util.RtlNotification.rtlIfArabic
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.knotes.R
import com.knotes.reminder.PrayerWidget
import java.text.SimpleDateFormat
import java.time.ZoneId
import java.util.Date
import java.util.Locale

/**
 * Acts on the prayer events due at one instant and arms the next.
 *
 * Manifest-registered, so everything here works with the app closed. Whatever happens, the chain is
 * re-armed in a `finally` — a thrown exception must cost one athan, not every one after it.
 */
class PrayerReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_STOP -> {
                stopAthan()
                NotificationManagerCompat.from(context).cancel(NOTIF_ATHAN)
            }
            // From a recital: stop it, and keep the athan it leads to quiet as well.
            ACTION_STOP_WITH_ATHAN -> {
                stopAthan()
                NotificationManagerCompat.from(context).cancel(NOTIF_ATHAN)
                val athanAt = intent.getLongExtra(EXTRA_ATHAN_AT, 0L)
                if (athanAt > 0) skipPrefs(context).edit().putLong(K_SKIP_ATHAN_AT, athanAt).apply()
            }
            PrayerScheduler.ACTION_FIRE -> fire(context, intent)
        }
    }

    private fun fire(context: Context, intent: Intent) {
        // The moment the alarm actually reached us — the log compares it with when it was due.
        val received = System.currentTimeMillis()
        val kind = intent.getStringExtra(PrayerScheduler.EXTRA_KIND)
            ?.let { name -> PrayerEventKind.entries.firstOrNull { it.name == name } }
        val prayer = Prayer.of(intent.getStringExtra(PrayerScheduler.EXTRA_PRAYER))
        val at = intent.getLongExtra(PrayerScheduler.EXTRA_AT, 0L)
        val settings = PrayerSettingsStore(context).value
        // A volume left raised by an athan whose process was killed mid-call goes back first.
        restorePendingAlarmLevel(context)

        try {
            if (kind == null || prayer == null || !settings.enabled) return
            // Deliberately nothing: the widget redraw in `finally` IS the whole point of it.
            if (kind == PrayerEventKind.COUNTDOWN) return
            // Everything due at this instant, not just the event the alarm carried: an athan and its
            // prayer's silence share one, and acting on the first alone left the ringer on.
            val due = PrayerEvents.at(settings, ZoneId.systemDefault(), at)
                .ifEmpty { listOf(PrayerEvent(kind, prayer, at)) }
            // One failing must not cost the others — least of all the silence after an athan.
            // A recital last: a reminder due at the same moment would otherwise cut it off with its ding.
            due.sortedBy { if (it.kind == PrayerEventKind.RECITAL) 1 else 0 }
                .forEach { event -> runCatching { act(context, settings, event, received) } }
        } finally {
            if (kind != PrayerEventKind.COUNTDOWN) PrayerScheduler.markHandled(context, at)
            PrayerScheduler.sync(context)
            // The home-screen widget's highlighted row changes exactly when an event fires, so
            // this is the moment — and the only moment — it needs redrawing.
            runCatching { PrayerWidget.refresh(context) }
        }
    }

    private fun act(context: Context, settings: PrayerSettings, event: PrayerEvent, received: Long) {
        val at = event.atMillis
        when (event.kind) {
            PrayerEventKind.REMINDER -> reminder(context, event.prayer, at, settings.reminderLeadMin)
            PrayerEventKind.SUNRISE_REMINDER ->
                reminder(context, event.prayer, at, settings.sunriseReminderLeadMin)
            PrayerEventKind.ATHAN -> {
                // Stopped along with its recital: nothing sounds; the silence and the rest still run.
                val skip = skipPrefs(context).getLong(K_SKIP_ATHAN_AT, 0L)
                if (skip != 0L && skip <= at) skipPrefs(context).edit().remove(K_SKIP_ATHAN_AT).apply()
                if (skip == at) {
                    log(context, event, received, false, context.getString(R.string.prayer_athan_skipped_with_recital))
                } else {
                    val played = athan(context, settings, event.prayer, at)
                    log(context, event, received, played, null)
                }
            }
            PrayerEventKind.RECITAL -> recital(context, settings, event, received)
            PrayerEventKind.SILENCE_START -> {
                val until = at + settings.silenceMinutes
                    .coerceIn(PrayerSettings.MIN_SILENCE, PrayerSettings.MAX_SILENCE) * 60_000L
                SilenceState.begin(context, until, settings.silenceVibrate)
            }
            PrayerEventKind.SILENCE_END -> SilenceState.end(context)
            PrayerEventKind.BEEPS -> beeps(context, settings)
            PrayerEventKind.COUNTDOWN -> Unit
        }
    }

    // ---- the four things that can happen ---------------------------------------------------

    private fun reminder(context: Context, prayer: Prayer, at: Long, lead: Int) {
        val due = at + lead * 60_000L
        ensureChannels(context)
        val builder = NotificationCompat.Builder(context, CHANNEL_REMINDER)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(com.knotes.util.Bidi.notif(context, context.getString(R.string.prayer_notif_reminder_title, context.getString(prayer.labelRes), lead),))
            .setContentText(com.knotes.util.Bidi.notif(context, withArabic(context, prayer, clock(due))))
            .setContentIntent(openPrayerPage(context))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
        runCatching { NotificationManagerCompat.from(context).notify(NOTIF_REMINDER, builder.rtlIfArabic(context).build()) }
        // Notification usage, so it follows the notification-volume slider like the quarter-hour
        // chime rather than arriving at alarm volume.
        // Not over a recital: the ding would stop it (one player plays everything here).
        if (!recitalPlaying) playOnce(context, "", AudioAttributes.USAGE_NOTIFICATION, RingtoneManager.TYPE_NOTIFICATION)
    }

    private fun log(
        context: Context, event: PrayerEvent, received: Long, played: Boolean, note: String?,
        part: Int? = null, parts: Int? = null,
    ) {
        runCatching {
            PrayerLog.add(context, PrayerFiring(event.kind, event.prayer, event.atMillis, received,
                if (played) System.currentTimeMillis() else null, note, part, parts))
        }.onFailure { Log.w(TAG, "athan log not written", it) }
    }

    /**
     * The next recital from the chosen folder, on its way to the athan: the same stream, volume,
     * "quieter by" and rise as that prayer's athan, and the athan, when it comes, cuts it off.
     */
    private fun recital(context: Context, settings: PrayerSettings, event: PrayerEvent, received: Long) {
        // A file that will not play (a blank or broken copy) is passed over for the next one, so a
        // bad file costs a skip rather than a silent recital. Each one tried moves the place on, so
        // the same bad file is not tried first again next time. Bounded by the folder's size and by
        // time: the alarm's receiver has seconds, and a long run of blank files must not exhaust them.
        val all = recitalFiles(context, settings.recitalFolderUri)
        val count = all.size
        if (count == 0) {
            log(context, event, received, false, context.getString(R.string.prayer_recital_none))
            return
        }
        val skipped = mutableListOf<String>()
        var file: Pair<Uri, String>? = null
        val giveUpAt = android.os.SystemClock.elapsedRealtime() + RECITAL_SEARCH_MS
        for (attempt in 0 until count) {
            if (attempt > 0 && android.os.SystemClock.elapsedRealtime() > giveUpAt) break
            val candidate = nextRecital(context, settings.recitalFolderUri, advance = true) ?: break
            if (soundRecital(context, settings, event.prayer, candidate.first)) { file = candidate; break }
            Log.w(TAG, "recital not playable, skipped: ${candidate.second}")
            skipped += candidate.second
        }
        val skippedNote = if (skipped.isEmpty()) "" else
            " · " + context.getString(R.string.prayer_recital_skipped, skipped.joinToString(", "))
        if (file == null) {
            log(context, event, received, false, context.getString(R.string.prayer_recital_unplayable) + skippedNote)
            return
        }
        ensureChannels(context)
        val stop = PendingIntent.getBroadcast(
            context, 1, Intent(context, PrayerReceiver::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val athanAt = event.atMillis + settings.recitalLeadMin * 60_000L
        val stopBoth = PendingIntent.getBroadcast(
            context, 2, Intent(context, PrayerReceiver::class.java).setAction(ACTION_STOP_WITH_ATHAN)
                .putExtra(EXTRA_ATHAN_AT, athanAt),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_ATHAN)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(com.knotes.util.Bidi.notif(context,
                context.getString(R.string.prayer_recital_notif, context.getString(event.prayer.labelRes))))
            .setContentText(com.knotes.util.Bidi.notif(context, "${file.second} · ${clock(athanAt)}"))
            .setContentIntent(openPrayerPage(context))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .setAutoCancel(false)
            // Two stops: the recital alone (the athan still comes), or the recital and its athan.
            .addAction(0, context.getString(R.string.prayer_stop_recital), stop)
            .addAction(0, context.getString(R.string.prayer_stop_recital_athan), stopBoth)
        // The athan's own notification id, so the athan replaces this one when it comes.
        runCatching { NotificationManagerCompat.from(context).notify(NOTIF_ATHAN, builder.rtlIfArabic(context).build()) }
        val part = all.indexOfFirst { it.second == file.second }.takeIf { it >= 0 }?.plus(1)
        log(context, event, received, true, file.second + skippedNote, part, count)
    }

    private fun athan(context: Context, settings: PrayerSettings, prayer: Prayer, at: Long): Boolean {
        ensureChannels(context)
        val stop = PendingIntent.getBroadcast(
            context, 1, Intent(context, PrayerReceiver::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_ATHAN)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(com.knotes.util.Bidi.notif(context, withArabic(context, prayer, context.getString(prayer.labelRes))))
            .setContentText(com.knotes.util.Bidi.notif(context, clock(at)))
            .setContentIntent(openPrayerPage(context))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .setAutoCancel(false)
            .addAction(0, context.getString(R.string.prayer_stop), stop)
        runCatching { NotificationManagerCompat.from(context).notify(NOTIF_ATHAN, builder.rtlIfArabic(context).build()) }
        soundAthan(context, settings, prayer, startNow = true)
        return player != null
    }

    /**
     * A short countdown before sunrise closes the window for Fajr.
     *
     * Two ways to make the sound, and the choice is the user's. With no sound chosen it is the
     * device's own tone generator — which needs no file, cannot be broken by deleting one, and is
     * the right shape for a countdown mark. Otherwise it is whatever ringtone or audio file was
     * picked, played [PrayerSettings.beepCount] times over.
     *
     * Either way it goes out on the alarm stream: the point is to be heard by someone asleep, and a
     * notification-stream tone on a silenced phone would be no signal at all.
     */
    private fun beeps(context: Context, settings: PrayerSettings) {
        // The one thing the preview does not need: the tones are spaced by sleeping between them,
        // and a receiver that returns before they have sounded gets its process reclaimed mid-beep.
        val pending = goAsync()
        soundBeeps(context, settings) { runCatching { pending.finish() } }
    }

    // ---- plumbing ---------------------------------------------------------------------------

    /**
     * "[text] · الفجر" — the Arabic name rides along as before, except when the UI is Arabic and
     * the name is already on screen in that form.
     */
    private fun withArabic(context: Context, prayer: Prayer, text: String): String =
        if (context.getString(prayer.labelRes) == prayer.arabic) text else "$text · ${prayer.arabic}"

    private fun clock(millis: Long): String =
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(millis))

    private fun openPrayerPage(context: Context): PendingIntent = PrayerScheduler.openPrayerPage(context)

    private fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val mgr = context.getSystemService(NotificationManager::class.java) ?: return
        // Silent channels: the sound is played here, so letting the channel add its own would
        // double it up (the same arrangement the plan reminders use).
        // Re-created every time, not only when missing: creating an existing channel only updates
        // its name, which is how the name follows a change of app language.
        listOf(
            CHANNEL_REMINDER to context.getString(R.string.prayer_channel_reminders),
            CHANNEL_ATHAN to context.getString(R.string.prayer_channel_athan),
        ).forEach { (id, name) ->
            mgr.createNotificationChannel(
                NotificationChannel(id, name, NotificationManager.IMPORTANCE_HIGH)
                    .apply { setSound(null, null) },
            )
        }
    }

    companion object {
        /** Stop a sounding athan. */
        const val ACTION_STOP = "com.knotes.prayer.STOP_ATHAN"
        const val ACTION_STOP_WITH_ATHAN = "com.knotes.prayer.STOP_RECITAL_AND_ATHAN"
        private const val EXTRA_ATHAN_AT = "athan_at"
        private const val K_SKIP_ATHAN_AT = "skip_athan_at"

        /** The one athan (by its time) stopped ahead, with its recital. */
        private fun skipPrefs(context: Context) =
            context.applicationContext.getSharedPreferences("knotes_prayer_skip", Context.MODE_PRIVATE)

        // ---- what the alarms sound, and what the settings page previews -------------------------
        //
        // The preview buttons call these SAME functions the alarms do, one level below the alarm
        // itself — no notification, no silencing, no scheduling, just the sound. A preview built
        // any other way (the ringtone picker's own preview, say) tests something adjacent: it plays
        // one file once at media volume, where the real thing plays the picked sound N times on the
        // alarm stream at the volume set for that prayer. It is precisely those parts that surprise
        // you at 4am, so it is precisely those the preview has to exercise.

        /**
         * The athan for [prayer], at its own volume.
         *
         * Alarm usage on purpose. It is what lets the athan be heard through the silence this same
         * prayer may have just imposed: RINGER_MODE_SILENT mutes ring and notification, never the
         * alarm stream. The two features are meant to run together.
         */
        fun soundAthan(context: Context, settings: PrayerSettings, prayer: Prayer, startNow: Boolean = false) =
            soundAthanAt(context, settings, settings.athanVolumeOf(prayer), startNow)

        /**
         * The athan at an arbitrary volume — for hearing the chosen file itself, at full.
         *
         * [startNow] is for the alarm: see [playOnce] for why it must not start asynchronously.
         */
        fun soundAthanAt(
            context: Context,
            settings: PrayerSettings,
            volumePercent: Int,
            startNow: Boolean = false,
            /** False for "hear the chosen file": that plays at the phone's own alarm volume. */
            setDeviceLevel: Boolean = true,
        ) {
            playOnce(
                context, settings.athanSoundUri, AudioAttributes.USAGE_ALARM,
                RingtoneManager.TYPE_ALARM, volumePercent = volumePercent,
                // No athan ships with the app (the recordings we had were not openly licensed),
                // so with no file chosen this is the phone's default alarm sound.
                startNow = startNow,
                alarmLevel = setDeviceLevel,
                // Hearing the file itself plays it as it is; the athan rises.
                riseSeconds = if (setDeviceLevel) settings.athanRiseSeconds else 0,
                riseFromDb = settings.athanRiseFromDb,
                // "Hear the chosen file" plays it as it is.
                gainDb = if (setDeviceLevel) settings.athanGainDb else 0,
            )
        }

        /**
         * A recital file, played as the athan of [prayer] would be — the same alarm stream, volume,
         * "quieter by" and rise. Returns whether it started.
         */
        fun soundRecital(context: Context, settings: PrayerSettings, prayer: Prayer, uri: Uri): Boolean {
            playOnce(
                context, uri.toString(), AudioAttributes.USAGE_ALARM, RingtoneManager.TYPE_ALARM,
                volumePercent = settings.athanVolumeOf(prayer), startNow = true, alarmLevel = true,
                riseSeconds = settings.athanRiseSeconds, riseFromDb = settings.athanRiseFromDb,
                gainDb = settings.athanGainDb,
            )
            val started = player != null
            recitalPlaying = started
            return started
        }

        /**
         * Part [part] (1-based, in name order) of the recital folder, played by hand: at the athan's
         * volume like the "hear it" button, without moving the before-athan sequence on, and logged
         * with its time and number. Returns the part played and its file name, or null.
         */
        fun playRecitalPart(context: Context, settings: PrayerSettings, part: Int): Pair<Int, String>? {
            val files = recitalFiles(context, settings.recitalFolderUri)
            if (part !in 1..files.size) return null
            val (uri, name) = files[part - 1]
            val prayer = settings.recitalPrayers.firstOrNull { it.isPrayer } ?: Prayer.DHUHR
            val started = soundRecital(context, settings, prayer, uri)
            val now = System.currentTimeMillis()
            runCatching {
                PrayerLog.add(context, PrayerFiring(
                    PrayerEventKind.RECITAL, prayer, now, now, if (started) now else null,
                    name, part, files.size, manual = true,
                ))
            }.onFailure { Log.w(TAG, "recital log not written", it) }
            return if (started) part to name else null
        }

        /** The audio files in the recital folder, by name. Empty when it cannot be read. */
        fun recitalFiles(context: Context, folderUri: String): List<Pair<Uri, String>> {
            if (folderUri.isBlank()) return emptyList()
            return runCatching {
                val tree = Uri.parse(folderUri)
                val docId = android.provider.DocumentsContract.getTreeDocumentId(tree)
                val children = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
                val cols = arrayOf(
                    android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE,
                )
                val out = mutableListOf<Pair<Uri, String>>()
                context.contentResolver.query(children, cols, null, null, null)?.use { c ->
                    while (c.moveToNext()) {
                        val id = c.getString(0) ?: continue
                        val name = c.getString(1) ?: continue
                        val mime = c.getString(2) ?: ""
                        val audio = mime.startsWith("audio/") ||
                            name.substringAfterLast('.', "").lowercase() in AUDIO_EXT
                        if (audio) out += android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, id) to name
                    }
                }
                out.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.second })
            }.onFailure { Log.w(TAG, "recital folder not readable", it) }.getOrDefault(emptyList())
        }

        /**
         * The recital to play next — the folder in name order, carrying on from the last one played
         * and starting over after the last file. [advance] moves the place on (the alarm does; the
         * "hear one" button does not).
         */
        fun nextRecital(context: Context, folderUri: String, advance: Boolean): Pair<Uri, String>? {
            val files = recitalFiles(context, folderUri)
            if (files.isEmpty()) return null
            val prefs = context.getSharedPreferences(RECITAL_PREFS, Context.MODE_PRIVATE)
            val last = prefs.getString(K_RECITAL_LAST, null)
            val i = files.indexOfFirst { it.second == last }
            val next = files[(i + 1).mod(files.size)]
            if (advance) prefs.edit().putString(K_RECITAL_LAST, next.second).commit()
            return next
        }

        private val AUDIO_EXT = setOf("mp3", "m4a", "aac", "ogg", "opus", "oga", "wav", "flac", "amr", "3gp", "mka", "webm")
        private const val RECITAL_PREFS = "knotes_prayer_recital"
        private const val K_RECITAL_LAST = "last_played"
        /** How long a recital keeps looking past unplayable files; a receiver has about ten seconds. */
        private const val RECITAL_SEARCH_MS = 7_000L

        /** True while a recital is the sound playing — a reminder then stays quiet rather than stop it. */
        @Volatile
        private var recitalPlaying = false

        /**
         * Put the alarm volume back if an athan changed it and nothing is sounding now — for when
         * the process died mid-athan, so the stop that would have restored it never ran. Called
         * on every prayer event and every re-sync (app start, boot, settings change).
         */
        fun restorePendingAlarmLevel(context: Context) {
            if (player == null && !beeping) restoreAlarmLevel(context.applicationContext)
        }

        private const val TAG = "PrayerReceiver"
        private const val VOLUME_PREFS = "prayer_athan_volume"
        private const val K_RESTORE_STEP = "alarm_step_to_restore"

        /** The context the pending restore will need — stopAthan() is called without one. */
        @Volatile
        private var restoreContext: Context? = null

        /**
         * Start the athan at [percent] of the alarm stream's range, remembering (on disk, so a
         * killed process can still put it back) the level it was at. An athan replacing another
         * keeps the FIRST saved level — the one the user actually set. Returns the player gain.
         *
         * Where the phone can say how loud a step is (Android 9+), the stream goes to full and the
         * player plays quieter by the difference — the same starting loudness, but the alarm
         * slider can then bring it down step by step from there. Setting the step itself left the
         * slider only the few steps below it, and the lowest of those still loud.
         *
         * [inPlayer] false sets the step itself: for the tone generator, which has no such gain.
         */
        private fun applyAlarmLevel(context: Context, percent: Int, inPlayer: Boolean = true): Float {
            val am = context.getSystemService(AudioManager::class.java) ?: return 1f
            val stream = AudioManager.STREAM_ALARM
            val max = am.getStreamMaxVolume(stream)
            val min = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) am.getStreamMinVolume(stream) else 0
            val prefs = context.getSharedPreferences(VOLUME_PREFS, Context.MODE_PRIVATE)
            if (!prefs.contains(K_RESTORE_STEP)) {
                prefs.edit().putInt(K_RESTORE_STEP, am.getStreamVolume(stream)).commit()
            }
            restoreContext = context
            val step = PrayerSettings.alarmStepFor(percent, min, max)
            val gain = if (inPlayer && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) runCatching {
                val speaker = AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                PrayerSettings.athanGain(
                    am.getStreamVolumeDb(stream, step, speaker),
                    am.getStreamVolumeDb(stream, max, speaker),
                    am.getStreamVolumeDb(stream, maxOf(min, 1), speaker),
                )
            }.getOrNull() else null
            Log.i(TAG, "alarm level for $percent%: step $step of $min..$max, gain ${gain ?: "none (step set)"}")
            runCatching { am.setStreamVolume(stream, if (gain != null) max else step, 0) }
            return gain ?: 1f
        }

        private fun restoreAlarmLevel(context: Context) {
            val prefs = context.getSharedPreferences(VOLUME_PREFS, Context.MODE_PRIVATE)
            val saved = prefs.getInt(K_RESTORE_STEP, -1)
            if (saved < 0) return
            val am = context.getSystemService(AudioManager::class.java)
            runCatching { am?.setStreamVolume(AudioManager.STREAM_ALARM, saved, 0) }
            prefs.edit().remove(K_RESTORE_STEP).commit()
        }

        /**
         * The pre-Shurooq beeps.
         *
         * Two ways to make the sound, and the choice is the user's. With no sound chosen it is the
         * device's own tone generator — which needs no file, cannot be broken by deleting one, and
         * is the right shape for a countdown mark. Otherwise it is whatever ringtone or audio file
         * was picked, played [PrayerSettings.beepCount] times over.
         *
         * Either way it goes out on the alarm stream: the point is to be heard by someone asleep,
         * and a notification-stream tone on a silenced phone would be no signal at all. At
         * [PrayerSettings.beepVolume], not the level the alarm volume was left at; put back after.
         *
         * [onDone] fires once a generated sequence has finished sounding. A file-backed one calls it
         * straight away — MediaPlayer keeps itself alive across the plays, so there is nothing to
         * wait for.
         */
        fun soundBeeps(context: Context, settings: PrayerSettings, onDone: () -> Unit = {}) {
            val count = settings.beepCount.coerceIn(PrayerSettings.MIN_BEEPS, PrayerSettings.MAX_BEEPS)
            val volume = settings.beepVolume.coerceIn(PrayerSettings.MIN_BEEP_VOLUME, PrayerSettings.MAX_VOLUME)
            val uri = settings.beepSoundUri.trim()
            if (uri.isNotBlank()) {
                playRepeating(context, uri, count, volume)
                onDone()
                return
            }
            generatedBeeps(context.applicationContext, count, volume, onDone)
        }

        /** Cut a preview short — and any athan, which is the same player. */
        fun stopSound() = stopAthan()

        /** The built-in tone, [count] times, on its own thread because the spacing is sleeps. */
        private fun generatedBeeps(context: Context, count: Int, volume: Int, onDone: () -> Unit) {
            stopAthan()
            val run = toneRun
            beeping = true
            applyAlarmLevel(context, volume, inPlayer = false)
            Thread {
                var gen: ToneGenerator? = null
                runCatching {
                    gen = ToneGenerator(AudioManager.STREAM_ALARM, BEEP_VOLUME)
                    tone = gen
                    for (i in 0 until count) {
                        if (run != toneRun) break
                        gen?.startTone(ToneGenerator.TONE_PROP_BEEP, BEEP_MS)
                        Thread.sleep((if (i < count - 1) BEEP_MS + BEEP_GAP_MS else BEEP_MS).toLong())
                    }
                }
                // Only if this run still owns the field. A Stop, or a later sequence, has already
                // released this generator and put its own in the field; releasing again here would
                // be a double release, and clearing the field would drop somebody else's generator.
                if (run == toneRun) {
                    runCatching { gen?.release() }
                    tone = null
                    beeping = false
                    runCatching { restoreAlarmLevel(context) }
                    restoreContext = null
                }
                onDone()
            }.start()
        }

        private const val CHANNEL_REMINDER = "prayer_reminders"
        private const val CHANNEL_ATHAN = "prayer_athan"
        private const val NOTIF_REMINDER = 4721
        private const val NOTIF_ATHAN = 4722

        private const val BEEP_MS = 180
        private const val BEEP_GAP_MS = 320
        /** The generator at full: the loudness is the alarm level set for the beeps. */
        private const val BEEP_VOLUME = ToneGenerator.MAX_VOLUME

        private var player: MediaPlayer? = null

        /**
         * Claims the volume keys while a sound plays here.
         *
         * Android's volume keys never reach the alarm stream on their own: with nothing claiming
         * them they move the ringer (or media) volume, so the athan — alarm stream, and set to full
         * with the loudness in the player gain, see [applyAlarmLevel] — could not be turned down
         * from the buttons at all. An active, playing session with local alarm-usage playback is
         * the one the system hands the keys to, and it then steps the ALARM stream itself, in the
         * system process: it works with the screen off and while Android has frozen this app.
         * A headset or media button press on it (pause, stop) silences the athan.
         */
        private var volumeSession: MediaSession? = null

        private fun claimVolumeKeys(context: Context) {
            releaseVolumeKeys()
            volumeSession = runCatching {
                MediaSession(context.applicationContext, "athan").apply {
                    setPlaybackToLocal(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build(),
                    )
                    setPlaybackState(
                        PlaybackState.Builder()
                            .setState(PlaybackState.STATE_PLAYING, 0, 1f)
                            .setActions(PlaybackState.ACTION_STOP or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE)
                            .build(),
                    )
                    setCallback(object : MediaSession.Callback() {
                        override fun onStop() = stopAthan()
                        override fun onPause() = stopAthan()
                    })
                    isActive = true
                }
            }.onFailure { Log.w(TAG, "volume keys not claimed", it) }.getOrNull()
        }

        private fun releaseVolumeKeys() {
            volumeSession?.let { s ->
                runCatching { s.isActive = false }
                runCatching { s.release() }
            }
            volumeSession = null
        }

        /**
         * The running tone generator, and which run owns it.
         *
         * Tracked because the built-in beeps are NOT the MediaPlayer — a Stop that only tore down
         * the player would leave the default tone sounding, which is the one case someone pressing
         * Stop is most likely to be in. The counter is what tells the sleeping thread its run has
         * been superseded; releasing the generator alone would not interrupt the sleep.
         */
        @Volatile
        private var tone: ToneGenerator? = null

        @Volatile
        private var toneRun = 0

        /** Generated beeps are sounding, at an alarm level of their own that must not be put back yet. */
        @Volatile
        private var beeping = false

        private fun stopAthan() {
            runCatching { player?.stop() }
            runCatching { player?.release() }
            player = null
            recitalPlaying = false
            shaper = null
            releaseVolumeKeys()
            // An athan that set the alarm volume puts it back the moment it stops — ended, Stop,
            // or replaced by another sound (which sets its own level again if it needs one).
            restoreContext?.let { ctx -> runCatching { restoreAlarmLevel(ctx) } }
            restoreContext = null
            beepsRemaining = 0
            beeping = false
            toneRun++
            runCatching { tone?.stopTone() }
            runCatching { tone?.release() }
            tone = null
        }

        /**
         * Play [soundUri] [times] over, each play starting when the last finishes.
         *
         * Driven by the completion callback rather than by sleeping, so a long file is not held
         * open on a thread waiting for it — the same arrangement the plan reminders use for their
         * repeat count. No [goAsync]: nothing here needs the receiver still alive, and holding a
         * broadcast open for the length of an audio file is how a receiver gets killed.
         */
        private fun playRepeating(context: Context, soundUri: String, times: Int, volume: Int) {
            stopAthan()
            val uri: Uri = runCatching { Uri.parse(soundUri) }.getOrNull() ?: return
            beepsRemaining = times.coerceAtLeast(1)
            val gain = applyAlarmLevel(context.applicationContext, volume)
            runCatching {
                player = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build(),
                    )
                    setDataSource(context, uri)
                    isLooping = false
                    setVolume(gain, gain)
                    // Also what puts the alarm volume back when the file cannot be played.
                    setOnErrorListener { _, _, _ -> stopAthan(); true }
                    setOnPreparedListener { start() }
                    setOnCompletionListener {
                        beepsRemaining--
                        // Replayed in place rather than torn down and rebuilt, so a still-preparing
                        // player is never left dangling.
                        if (beepsRemaining > 0) { seekTo(0); start() } else stopAthan()
                    }
                    prepareAsync()
                }
                claimVolumeKeys(context)
            }.onFailure { stopAthan() }
        }

        /**
         * The athan's rise, as a [android.media.VolumeShaper]: run by the media server, not by this
         * process, so it keeps rising when Android freezes the app after the alarm broadcast — a
         * timer here would stall at a whisper. It scales the player's own gain, so the athan still
         * ends at its configured loudness. Android 8+; before that the athan starts at its volume.
         */
        private fun rise(mp: MediaPlayer, seconds: Int, fromDb: Int) {
            shaper = com.knotes.alarm.SoundGain.rise(mp, seconds, fromDb, TAG)
        }

        /** Held while the athan plays, so the shaper is not collected mid-rise. */
        private var shaper: Any? = null

        /** Plays left in a beep sequence; only meaningful while one is running. */
        private var beepsRemaining = 0

        /**
         * Play [soundUri] once, falling back to [fallback] (a sound shipped in the app) when blank,
         * and to the system default of [defaultType] when there is none.
         *
         * Not looping: an athan is a call, not an alarm to be beaten into submission, and it ends
         * on its own. The Stop action exists for the case where it is simply the wrong moment.
         *
         * [startNow] prepares and starts on the calling thread, before returning. The alarm path
         * needs it: with `prepareAsync` the receiver returned at once and `start()` waited for the
         * prepared callback — in this app's process, which Android (14+, and Samsung's app
         * sleeping before that) freezes as soon as a background broadcast is done. The athan then
         * began whenever something next thawed the process: the screen coming on, the next alarm —
         * sometimes five minutes late. Inside `onReceive` the process is guaranteed to be running,
         * and once started the playback lives in the media server, where freezing us cannot stop it.
         * Preparing a local file takes milliseconds, well inside a receiver's budget.
         */
        private fun playOnce(
            context: Context,
            soundUri: String,
            usage: Int,
            defaultType: Int,
            volumePercent: Int = PrayerSettings.MAX_VOLUME,
            fallback: Uri? = null,
            startNow: Boolean = false,
            /** Set the alarm stream to [volumePercent] instead of scaling within it — the athan. */
            alarmLevel: Boolean = false,
            /** Rise from far below to the volume over this long; 0 starts at it. */
            riseSeconds: Int = 0,
            /** How far below the volume the rise starts, in dB. */
            riseFromDb: Int = PrayerSettings.DEFAULT_ATHAN_RISE_FROM_DB,
            /** The whole sound this many dB quieter, in the player (the athan's "quieter by"). */
            gainDb: Int = 0,
        ) {
            stopAthan()
            // A muted athan is a decision, not a reason to fall back to the default sound.
            if (volumePercent <= PrayerSettings.MIN_VOLUME) return
            val uri: Uri = soundUri.takeIf { it.isNotBlank() }?.let(Uri::parse)
                ?: fallback
                ?: RingtoneManager.getDefaultUri(defaultType)
                ?: return
            val gain = (if (alarmLevel) applyAlarmLevel(context.applicationContext, volumePercent) else 1f) *
                com.knotes.alarm.SoundGain.toGain(gainDb)
            Log.i(TAG, "player gain $gain ($gainDb dB), rise ${riseSeconds}s from $riseFromDb dB")
            var made: MediaPlayer? = null
            runCatching {
                player = MediaPlayer().also { made = it }.apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(usage)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build(),
                    )
                    setDataSource(context, uri)
                    isLooping = false
                    // The athan's starting loudness, from above; the phone's own level for
                    // everything else.
                    setVolume(gain, gain)
                    setOnCompletionListener { stopAthan() }
                    if (startNow) {
                        prepare()
                        rise(this, riseSeconds, riseFromDb)
                        start()
                    } else {
                        setOnPreparedListener { rise(it, riseSeconds, riseFromDb); start() }
                        prepareAsync()
                    }
                }
                claimVolumeKeys(context)
            }.onFailure {
                // A file that cannot be prepared: let the player go (it was never stored), and put
                // the alarm volume back — the caller may try another file, which sets it again.
                Log.w(TAG, "sound not playable: $uri", it)
                if (player == null) runCatching { made?.release() }
                stopAthan()
            }
        }
    }
}
