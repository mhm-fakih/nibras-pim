package com.knotes.prayer

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Everything the prayer page can be told.
 *
 * Kept in its own preferences file rather than folded into [com.knotes.SettingsStore], for the same
 * reason [com.knotes.UiStateStore] is: this is a self-contained block that only one page reads, and
 * merging it would mean every nudge of a per-prayer adjustment rewrote the whole app-settings blob.
 */
data class PrayerSettings(
    /** Master switch for everything that makes noise or fires an alarm. The page still works. */
    val enabled: Boolean = true,

    // ---- where ----
    val latitude: Double = 33.8938,
    val longitude: Double = 35.5018,
    /** A label for the coordinates, purely so the page can say where it thinks you are. */
    val placeName: String = "Beirut",
    /** Raises sunrise/sunset slightly; a few minutes at most, and only worth setting on a hill. */
    val elevationMeters: Double = 0.0,

    // ---- how ----
    val method: CalcMethod = CalcMethod.MWL,
    val asr: AsrSchool = AsrSchool.STANDARD,
    val highLat: HighLatRule = HighLatRule.NONE,

    // ---- which ----
    /** Rows shown on the page and in the widget, and what the pre-prayer reminder covers. */
    val visible: Set<Prayer> = Prayer.entries.filterNot { it.isMarker }.toSet(),
    /** Minutes added to (or taken off) each computed time, to match the local mosque. */
    val adjustments: Map<Prayer, Int> = emptyMap(),

    // ---- Hijri ----
    /** Whole-day nudge, because the real calendar follows a sighting and the tabular one cannot. */
    val hijriOffsetDays: Int = 0,
    /** The Islamic day begins at sunset, so after Maghrib the date shown rolls to tomorrow's. */
    val hijriDayStartsAtMaghrib: Boolean = true,

    // ---- reminder before the time ----
    val reminderEnabled: Boolean = true,
    val reminderLeadMin: Int = 10,

    /**
     * A second, last-call reminder before Shurooq, on its own switch and lead (default 2 minutes).
     * The general reminder comes early enough to get up; this one says the window for Fajr is
     * about to close. Independent of the shown rows and of the general reminder.
     */
    val sunriseReminderEnabled: Boolean = true,
    val sunriseReminderLeadMin: Int = 2,

    /**
     * How close the next time has to be before the widget's countdown appears, in minutes.
     *
     * The countdown used to be drawn whatever the gap, so most of the day it read "فجر بعد 5:31:23"
     * — a number nobody acts on, in the one line the strip has to spare. Within an hour it is the
     * thing you are actually watching. Set to [MAX_COUNTDOWN] it is effectively always on, since
     * that is longer than the longest gap between two prayers.
     */
    val countdownWithinMin: Int = 60,

    /**
     * For how long after a time arrives the countdown turns into an elapsed timer — "ظهر منذ 12:34"
     * — in minutes; 0 turns it off.
     *
     * At the moment a prayer is due the countdown used to jump straight to the NEXT time, which is
     * hours away and so outside the countdown window: the line went blank exactly when the question
     * became "how long ago was the athan?" — how late you are for it, or how long the jama'a has been.
     */
    val elapsedForMin: Int = 30,

    // ---- athan ----
    /** Which times call the athan. Shurooq is never among them — nothing is prayed at sunrise. */
    val athanPrayers: Set<Prayer> = setOf(Prayer.DHUHR, Prayer.MAGHRIB),
    /**
     * The athan to play, as a `content://` URI of a file on the phone.
     *
     * A file rather than a ringtone: the system ringtone list holds notification tones and alarm
     * jingles, and an athan recording is neither — nobody's athan is in there. Blank falls back to
     * the default alarm sound, which is a fallback and not a choice anyone would make.
     */
    val athanSoundUri: String = "",

    /**
     * Per-prayer playback volume, 0..100, defaulting to [DEFAULT_ATHAN_VOLUME].
     *
     * The Fajr athan and the Dhuhr athan want different volumes from the same phone — one is heard
     * in a silent house at dawn, the other over a working day — and a single setting cannot serve
     * both. Applied as the phone's alarm volume while the athan plays (and restored after) — see
     * [alarmStepFor] — so it means the same loudness whatever that volume was left at.
     */
    val athanVolumes: Map<Prayer, Int> = emptyMap(),
    /**
     * The athan rises to its volume over this many seconds instead of starting at it; 0 starts at
     * full. A call that starts at full volume in a sleeping house is a jolt, not a call.
     */
    val athanRiseSeconds: Int = DEFAULT_ATHAN_RISE,
    /** Where that rise starts, in dB below the athan's volume (negative). */
    val athanRiseFromDb: Int = DEFAULT_ATHAN_RISE_FROM_DB,
    /**
     * The whole athan this many dB quieter (0 or negative), in the player's own gain — on top of
     * the per-prayer volume. For phones whose lowest alarm step is still loud, and those (Samsung)
     * that report a flat volume curve, where the per-prayer volume can only pick a step.
     */
    val athanGainDb: Int = 0,

    // ---- Quran recital before the athan ----
    /** Recite before the athan of [recitalPrayers]; nothing happens until a folder is chosen. */
    val recitalEnabled: Boolean = true,
    /** The prayers whose athan a recital comes before — Dhuhr and Maghrib unless changed. */
    val recitalPrayers: Set<Prayer> = setOf(Prayer.DHUHR, Prayer.MAGHRIB),
    /** A folder on the phone (a document-tree URI) holding the recitals, about 10 minutes each. */
    val recitalFolderUri: String = "",
    /** How many minutes before the athan the recital starts; the athan cuts it off. */
    val recitalLeadMin: Int = 10,

    // ---- silence ----
    /** Drop the ringer from the athan until [silenceMinutes] later — to silent, or to vibrate. */
    val silenceEnabled: Boolean = false,
    /** Vibrate instead of silent: calls still announce themselves, without a sound. */
    val silenceVibrate: Boolean = false,
    val silenceMinutes: Int = 15,
    val silencePrayers: Set<Prayer> = setOf(Prayer.DHUHR, Prayer.MAGHRIB),

    // ---- beeps before Shurooq ----
    /**
     * A quiet countdown to sunrise — the end of the window in which Fajr can still be prayed, which
     * is why it earns a signal of its own rather than sharing the pre-prayer reminder.
     */
    val beepsEnabled: Boolean = false,
    val beepsLeadMin: Int = 10,
    val beepCount: Int = 3,
    /** How loud, as a percentage of the alarm stream's range — whatever the phone's alarm volume is. */
    val beepVolume: Int = DEFAULT_BEEP_VOLUME,

    /**
     * What a beep sounds like: a ringtone, a file on the phone, or — when blank — the built-in
     * tone the device generates itself.
     *
     * Blank stays the default and stays supported. A generated tone needs no file, survives the
     * phone being wiped or a chosen file being deleted, and is the right shape for what this is:
     * a short countdown mark, not a piece of music.
     */
    val beepSoundUri: String = "",

    // ---- beeps before Imsak ----
    /**
     * Two countdowns of beeps before Imsak — the end of suhoor — each with its own lead; a lead of
     * 0 turns that one off. Same sound, count and volume as the Shurooq beeps. Only while Imsak is
     * one of the shown times, so they never sound for a time the user has not asked to see.
     */
    val imsakBeepsEnabled: Boolean = true,
    val imsakBeepsLead1Min: Int = 20,
    val imsakBeepsLead2Min: Int = 2,
) {
    /** The Imsak beep leads in effect: on, Imsak shown, 0 dropped, one per distinct minute. */
    val imsakBeepLeads: List<Int>
        get() = if (!imsakBeepsEnabled || Prayer.IMSAK !in visible) emptyList()
        else listOf(imsakBeepsLead1Min, imsakBeepsLead2Min)
            .map { it.coerceIn(0, MAX_LEAD) }.filter { it > 0 }.distinct()

    /** Whether any beeps are scheduled at all — the sound settings matter only then. */
    val anyBeeps: Boolean get() = beepsEnabled || imsakBeepLeads.isNotEmpty()

    /** Every prayer that actually calls an athan (Shurooq can never, whatever is stored). */
    val effectiveAthan: Set<Prayer> get() = athanPrayers.filter { it.isPrayer }.toSet()

    val effectiveSilence: Set<Prayer> get() = silencePrayers.filter { it.isPrayer }.toSet()

    /** The prayers a recital is actually scheduled before: on, a folder chosen, and real prayers. */
    val effectiveRecital: Set<Prayer>
        get() = if (!recitalEnabled || recitalFolderUri.isBlank()) emptySet()
        else recitalPrayers.filter { it.isPrayer }.toSet()

    /** Minutes to add to [prayer], clamped to the range the UI offers. */
    fun adjustmentOf(prayer: Prayer): Int =
        (adjustments[prayer] ?: 0).coerceIn(MIN_ADJUST, MAX_ADJUST)

    /** Playback volume for [prayer]'s athan, as a percentage. */
    fun athanVolumeOf(prayer: Prayer): Int =
        (athanVolumes[prayer] ?: DEFAULT_ATHAN_VOLUME).coerceIn(MIN_VOLUME, MAX_VOLUME)

    companion object {
        const val MIN_ADJUST = -60
        const val MAX_ADJUST = 60
        const val MIN_LEAD = 1
        const val MAX_LEAD = 60

        /** 15 minutes to 12 hours; 12h is past the Isha-to-Fajr gap, so the top of the range
         *  means "always showing" without needing a separate switch for it. */
        const val MIN_COUNTDOWN = 15
        const val MAX_COUNTDOWN = 720
        /** 0 = no elapsed timer; two hours is past any jama'a anyone is still timing. */
        const val MIN_ELAPSED = 0
        const val MAX_ELAPSED = 120
        const val MIN_SILENCE = 5
        const val MAX_SILENCE = 60
        const val MIN_BEEPS = 1
        const val MAX_BEEPS = 10
        /** Not 0: the beeps have a switch of their own for that. */
        const val MIN_BEEP_VOLUME = 5
        const val DEFAULT_BEEP_VOLUME = 80
        const val MIN_VOLUME = 0
        const val MAX_VOLUME = 100
        const val DEFAULT_ATHAN_VOLUME = 80
        const val MIN_ATHAN_RISE = 0
        const val MAX_ATHAN_RISE = 60
        const val DEFAULT_ATHAN_RISE = 20
        /** Where the rise starts, below the athan's volume: -10 dB is half as loud to the ear. */
        const val DEFAULT_ATHAN_RISE_FROM_DB = -10
        const val MIN_ATHAN_RISE_FROM_DB = -40
        const val MAX_ATHAN_RISE_FROM_DB = -1

        /**
         * The rise as (time 0..1, volume 0..1) points, even steps in dB rather than in amplitude:
         * a straight amplitude ramp sounds as if it jumps up in the first seconds and then hardly
         * moves, because loudness follows the log of amplitude.
         */
        fun riseCurve(fromDb: Int = DEFAULT_ATHAN_RISE_FROM_DB, points: Int = 16): Pair<FloatArray, FloatArray> =
            com.knotes.alarm.SoundGain.riseCurve(fromDb.coerceIn(MIN_ATHAN_RISE_FROM_DB, MAX_ATHAN_RISE_FROM_DB), points)

        /**
         * Percentage → the alarm-stream step to set while the athan plays, on a stream whose steps
         * run [minStep]..[maxStep].
         *
         * The setting is a level of the PHONE's alarm volume, not a share of wherever that slider
         * happens to sit. It used to scale the player inside the current alarm volume, so "25%"
         * meant a quarter of an unknown — near-silent on a phone left at a low alarm volume, and
         * different every day. Now the stream itself is set (and put back afterwards), so 25% is
         * the same loudness whatever the slider was at.
         *
         * Linear on the steps: the system's steps are already spaced for loudness, unlike the raw
         * amplitude the old squared curve was compensating for. Anything above 0% gets at least
         * one audible step; 0 is handled before this (a muted athan does not play).
         */
        /** Real volume curves run 40–60 dB from the lowest step to full; less is a curve that lies. */
        const val MIN_CURVE_SPAN_DB = 20f

        fun alarmStepFor(percent: Int, minStep: Int, maxStep: Int): Int {
            val p = percent.coerceIn(MIN_VOLUME, MAX_VOLUME)
            val step = minStep + Math.round((maxStep - minStep) * p / 100f)
            return step.coerceIn(maxOf(minStep, 1), maxStep)
        }

        /**
         * The player gain that makes the stream at full sound as loud as [targetDb] — the athan's
         * step — given [maxDb], the full step. The athan opens the stream to full and plays this
         * much quieter, so it starts at the configured loudness yet every step of the alarm slider
         * below full still lowers it, down to far quieter than the configured step allows on its
         * own. Null when the levels make no sense (unknown, or the target above full), or when
         * [minDb], the lowest step, is not at least [MIN_CURVE_SPAN_DB] under full: the caller then
         * sets the step itself, as before. That last check exists for Samsung, which does its
         * volume in its own layer and reports a nearly flat curve — 10% came out as a 0.9 gain on
         * a full alarm stream, and the athan woke the house.
         */
        fun athanGain(targetDb: Float, maxDb: Float, minDb: Float): Float? {
            if (!targetDb.isFinite() || !maxDb.isFinite() || !minDb.isFinite() || targetDb > maxDb) return null
            if (maxDb - minDb < MIN_CURVE_SPAN_DB) return null
            return Math.pow(10.0, (targetDb - maxDb) / 20.0).toFloat().coerceIn(0f, 1f)
        }
    }
}

/** SharedPreferences-backed [PrayerSettings], exposed reactively like [com.knotes.SettingsStore]. */
class PrayerSettingsStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(load())
    val state: StateFlow<PrayerSettings> = _state.asStateFlow()

    val value: PrayerSettings get() = _state.value

    private fun load(): PrayerSettings {
        val d = PrayerSettings()
        return PrayerSettings(
            enabled = prefs.getBoolean(K_ENABLED, d.enabled),
            latitude = getDouble(K_LAT, d.latitude),
            longitude = getDouble(K_LON, d.longitude),
            placeName = prefs.getString(K_PLACE, d.placeName) ?: d.placeName,
            elevationMeters = getDouble(K_ELEV, 0.0),
            method = CalcMethod.of(prefs.getString(K_METHOD, null)),
            asr = AsrSchool.of(prefs.getString(K_ASR, null)),
            highLat = HighLatRule.of(prefs.getString(K_HIGHLAT, null)),
            visible = decodePrayers(prefs.getString(K_VISIBLE, null)) ?: d.visible,
            adjustments = decodeAdjustments(prefs.getString(K_ADJUST, null)),
            hijriOffsetDays = prefs.getInt(K_HIJRI_OFFSET, d.hijriOffsetDays),
            hijriDayStartsAtMaghrib = prefs.getBoolean(K_HIJRI_MAGHRIB, d.hijriDayStartsAtMaghrib),
            reminderEnabled = prefs.getBoolean(K_REM_ON, d.reminderEnabled),
            reminderLeadMin = prefs.getInt(K_REM_LEAD, d.reminderLeadMin),
            sunriseReminderEnabled = prefs.getBoolean(K_SUNRISE_REM_ON, d.sunriseReminderEnabled),
            sunriseReminderLeadMin = prefs.getInt(K_SUNRISE_REM_LEAD, d.sunriseReminderLeadMin),
            countdownWithinMin = prefs.getInt(K_COUNTDOWN_WITHIN, d.countdownWithinMin),
            elapsedForMin = prefs.getInt(K_ELAPSED_FOR, d.elapsedForMin),
            athanPrayers = decodePrayers(prefs.getString(K_ATHAN, null)) ?: d.athanPrayers,
            athanSoundUri = prefs.getString(K_ATHAN_SOUND, "") ?: "",
            athanVolumes = decodeVolumes(prefs.getString(K_ATHAN_VOLUMES, null)),
            athanRiseSeconds = prefs.getInt(K_ATHAN_RISE, d.athanRiseSeconds)
                .coerceIn(PrayerSettings.MIN_ATHAN_RISE, PrayerSettings.MAX_ATHAN_RISE),
            athanRiseFromDb = prefs.getInt(K_ATHAN_RISE_FROM, d.athanRiseFromDb)
                .coerceIn(PrayerSettings.MIN_ATHAN_RISE_FROM_DB, PrayerSettings.MAX_ATHAN_RISE_FROM_DB),
            athanGainDb = prefs.getInt(K_ATHAN_GAIN_DB, 0).coerceIn(com.knotes.alarm.SoundGain.MIN_DB, 0),
            recitalEnabled = prefs.getBoolean(K_REC_ON, d.recitalEnabled),
            recitalPrayers = decodePrayers(prefs.getString(K_REC_PRAYERS, null)) ?: d.recitalPrayers,
            recitalFolderUri = prefs.getString(K_REC_FOLDER, "") ?: "",
            recitalLeadMin = prefs.getInt(K_REC_LEAD, d.recitalLeadMin).coerceIn(PrayerSettings.MIN_LEAD, PrayerSettings.MAX_LEAD),
            silenceEnabled = prefs.getBoolean(K_SIL_ON, d.silenceEnabled),
            silenceVibrate = prefs.getBoolean(K_SIL_VIBRATE, d.silenceVibrate),
            silenceMinutes = prefs.getInt(K_SIL_MIN, d.silenceMinutes),
            silencePrayers = decodePrayers(prefs.getString(K_SIL_PRAYERS, null)) ?: d.silencePrayers,
            beepsEnabled = prefs.getBoolean(K_BEEP_ON, d.beepsEnabled),
            beepsLeadMin = prefs.getInt(K_BEEP_LEAD, d.beepsLeadMin),
            beepCount = prefs.getInt(K_BEEP_COUNT, d.beepCount),
            beepVolume = prefs.getInt(K_BEEP_VOLUME, d.beepVolume),
            beepSoundUri = prefs.getString(K_BEEP_SOUND, "") ?: "",
            imsakBeepsEnabled = prefs.getBoolean(K_IMSAK_BEEP_ON, d.imsakBeepsEnabled),
            imsakBeepsLead1Min = prefs.getInt(K_IMSAK_BEEP_LEAD1, d.imsakBeepsLead1Min).coerceIn(0, PrayerSettings.MAX_LEAD),
            imsakBeepsLead2Min = prefs.getInt(K_IMSAK_BEEP_LEAD2, d.imsakBeepsLead2Min).coerceIn(0, PrayerSettings.MAX_LEAD),
        )
    }

    /**
     * Coordinates are stored as a Double's raw bits, not as a Float.
     *
     * SharedPreferences has no `putDouble`, and the obvious `putFloat` is not merely imprecise —
     * it is *visibly* wrong: latitude 33.8938 comes back as 33.89379806518555, which is what the
     * text field would then show the user the moment anything re-read it. The 0.2 m of positional
     * error would never have mattered; the fifteen spurious digits would.
     */
    private fun getDouble(key: String, fallback: Double): Double =
        if (prefs.contains(key)) Double.fromBits(prefs.getLong(key, 0L)) else fallback

    fun save(s: PrayerSettings) {
        prefs.edit()
            .putBoolean(K_ENABLED, s.enabled)
            .putLong(K_LAT, s.latitude.coerceIn(-90.0, 90.0).toRawBits())
            .putLong(K_LON, s.longitude.coerceIn(-180.0, 180.0).toRawBits())
            .putString(K_PLACE, s.placeName.trim())
            .putLong(K_ELEV, s.elevationMeters.coerceIn(0.0, 9000.0).toRawBits())
            .putString(K_METHOD, s.method.name)
            .putString(K_ASR, s.asr.name)
            .putString(K_HIGHLAT, s.highLat.name)
            .putString(K_VISIBLE, encodePrayers(s.visible))
            .putString(K_ADJUST, encodeAdjustments(s.adjustments))
            .putInt(K_HIJRI_OFFSET, s.hijriOffsetDays.coerceIn(Hijri.MIN_OFFSET, Hijri.MAX_OFFSET))
            .putBoolean(K_HIJRI_MAGHRIB, s.hijriDayStartsAtMaghrib)
            .putBoolean(K_REM_ON, s.reminderEnabled)
            .putInt(K_REM_LEAD, s.reminderLeadMin.coerceIn(PrayerSettings.MIN_LEAD, PrayerSettings.MAX_LEAD))
            .putBoolean(K_SUNRISE_REM_ON, s.sunriseReminderEnabled)
            .putInt(K_SUNRISE_REM_LEAD, s.sunriseReminderLeadMin.coerceIn(PrayerSettings.MIN_LEAD, PrayerSettings.MAX_LEAD))
            .putInt(
                K_COUNTDOWN_WITHIN,
                s.countdownWithinMin.coerceIn(PrayerSettings.MIN_COUNTDOWN, PrayerSettings.MAX_COUNTDOWN),
            )
            .putInt(K_ELAPSED_FOR, s.elapsedForMin.coerceIn(PrayerSettings.MIN_ELAPSED, PrayerSettings.MAX_ELAPSED))
            .putString(K_ATHAN, encodePrayers(s.effectiveAthan))
            .putString(K_ATHAN_SOUND, s.athanSoundUri.trim())
            .putString(K_ATHAN_VOLUMES, encodeVolumes(s.athanVolumes))
            .putInt(K_ATHAN_RISE, s.athanRiseSeconds.coerceIn(PrayerSettings.MIN_ATHAN_RISE, PrayerSettings.MAX_ATHAN_RISE))
            .putInt(K_ATHAN_RISE_FROM, s.athanRiseFromDb.coerceIn(PrayerSettings.MIN_ATHAN_RISE_FROM_DB, PrayerSettings.MAX_ATHAN_RISE_FROM_DB))
            .putInt(K_ATHAN_GAIN_DB, s.athanGainDb.coerceIn(com.knotes.alarm.SoundGain.MIN_DB, 0))
            .putBoolean(K_REC_ON, s.recitalEnabled)
            .putString(K_REC_PRAYERS, encodePrayers(s.recitalPrayers.filter { it.isPrayer }.toSet()))
            .putString(K_REC_FOLDER, s.recitalFolderUri.trim())
            .putInt(K_REC_LEAD, s.recitalLeadMin.coerceIn(PrayerSettings.MIN_LEAD, PrayerSettings.MAX_LEAD))
            .putBoolean(K_SIL_ON, s.silenceEnabled)
            .putBoolean(K_SIL_VIBRATE, s.silenceVibrate)
            .putInt(K_SIL_MIN, s.silenceMinutes.coerceIn(PrayerSettings.MIN_SILENCE, PrayerSettings.MAX_SILENCE))
            .putString(K_SIL_PRAYERS, encodePrayers(s.effectiveSilence))
            .putBoolean(K_BEEP_ON, s.beepsEnabled)
            .putInt(K_BEEP_LEAD, s.beepsLeadMin.coerceIn(PrayerSettings.MIN_LEAD, PrayerSettings.MAX_LEAD))
            .putInt(K_BEEP_COUNT, s.beepCount.coerceIn(PrayerSettings.MIN_BEEPS, PrayerSettings.MAX_BEEPS))
            .putInt(K_BEEP_VOLUME, s.beepVolume.coerceIn(PrayerSettings.MIN_BEEP_VOLUME, PrayerSettings.MAX_VOLUME))
            .putString(K_BEEP_SOUND, s.beepSoundUri.trim())
            .putBoolean(K_IMSAK_BEEP_ON, s.imsakBeepsEnabled)
            .putInt(K_IMSAK_BEEP_LEAD1, s.imsakBeepsLead1Min.coerceIn(0, PrayerSettings.MAX_LEAD))
            .putInt(K_IMSAK_BEEP_LEAD2, s.imsakBeepsLead2Min.coerceIn(0, PrayerSettings.MAX_LEAD))
            .apply()
        _state.value = load()
    }

    companion object {
        private const val PREFS = "knotes_prayer"
        private const val K_ENABLED = "enabled"
        private const val K_LAT = "latitude"
        private const val K_LON = "longitude"
        private const val K_PLACE = "place_name"
        private const val K_ELEV = "elevation_m"
        private const val K_METHOD = "method"
        private const val K_ASR = "asr_school"
        private const val K_HIGHLAT = "high_lat_rule"
        private const val K_VISIBLE = "visible_prayers"
        private const val K_ADJUST = "adjustments"
        private const val K_HIJRI_OFFSET = "hijri_offset_days"
        private const val K_HIJRI_MAGHRIB = "hijri_day_starts_maghrib"
        private const val K_REM_ON = "reminder_enabled"
        private const val K_REM_LEAD = "reminder_lead_min"
        private const val K_SUNRISE_REM_ON = "sunrise_reminder_enabled"
        private const val K_SUNRISE_REM_LEAD = "sunrise_reminder_lead_min"
        private const val K_COUNTDOWN_WITHIN = "countdown_within_min"
        private const val K_ELAPSED_FOR = "elapsed_for_min"
        private const val K_ATHAN = "athan_prayers"
        private const val K_ATHAN_SOUND = "athan_sound_uri"
        private const val K_ATHAN_VOLUMES = "athan_volumes"
        private const val K_ATHAN_RISE = "athan_rise_seconds"
        private const val K_ATHAN_RISE_FROM = "athan_rise_from_db"
        private const val K_ATHAN_GAIN_DB = "athan_gain_db"
        private const val K_REC_ON = "recital_enabled"
        private const val K_REC_PRAYERS = "recital_prayers"
        private const val K_REC_FOLDER = "recital_folder_uri"
        private const val K_REC_LEAD = "recital_lead_min"
        private const val K_SIL_ON = "silence_enabled"
        private const val K_SIL_VIBRATE = "silence_vibrate"
        private const val K_SIL_MIN = "silence_minutes"
        private const val K_SIL_PRAYERS = "silence_prayers"
        private const val K_BEEP_ON = "beeps_enabled"
        private const val K_BEEP_LEAD = "beeps_lead_min"
        private const val K_BEEP_COUNT = "beep_count"
        private const val K_BEEP_VOLUME = "beep_volume"
        private const val K_BEEP_SOUND = "beep_sound_uri"
        private const val K_IMSAK_BEEP_ON = "imsak_beeps_enabled"
        private const val K_IMSAK_BEEP_LEAD1 = "imsak_beeps_lead1_min"
        private const val K_IMSAK_BEEP_LEAD2 = "imsak_beeps_lead2_min"

        /**
         * An empty set encodes as "", which must round-trip back to an EMPTY set rather than to the
         * default — "show me nothing" and "never chosen" are different answers, and conflating them
         * would quietly re-enable every row the user had just switched off. A key that was never
         * written returns null from prefs and takes the default; that is the only path to it.
         */
        fun encodePrayers(set: Set<Prayer>): String =
            Prayer.entries.filter { it in set }.joinToString(",") { it.name }

        fun decodePrayers(raw: String?): Set<Prayer>? {
            if (raw == null) return null
            return raw.split(",").mapNotNull { Prayer.of(it.trim()) }.toSet()
        }

        fun encodeAdjustments(map: Map<Prayer, Int>): String =
            map.filterValues { it != 0 }
                .entries
                .sortedBy { it.key.ordinal }
                .joinToString(",") { "${it.key.name}:${it.value}" }

        /**
         * Volumes encode like adjustments, but a 0 is a real setting — "this athan is muted" —
         * and must survive a save, so nothing is dropped here the way a zero adjustment is.
         */
        fun encodeVolumes(map: Map<Prayer, Int>): String =
            map.entries
                .sortedBy { it.key.ordinal }
                .joinToString(",") {
                    "${it.key.name}:${it.value.coerceIn(PrayerSettings.MIN_VOLUME, PrayerSettings.MAX_VOLUME)}"
                }

        fun decodeVolumes(raw: String?): Map<Prayer, Int> {
            if (raw.isNullOrBlank()) return emptyMap()
            return raw.split(",").mapNotNull { entry ->
                val i = entry.indexOf(':')
                if (i <= 0) return@mapNotNull null
                val p = Prayer.of(entry.take(i).trim()) ?: return@mapNotNull null
                val v = entry.substring(i + 1).trim().toIntOrNull() ?: return@mapNotNull null
                p to v.coerceIn(PrayerSettings.MIN_VOLUME, PrayerSettings.MAX_VOLUME)
            }.toMap()
        }

        fun decodeAdjustments(raw: String?): Map<Prayer, Int> {
            if (raw.isNullOrBlank()) return emptyMap()
            return raw.split(",").mapNotNull { entry ->
                val i = entry.indexOf(':')
                if (i <= 0) return@mapNotNull null
                val p = Prayer.of(entry.take(i).trim()) ?: return@mapNotNull null
                val m = entry.substring(i + 1).trim().toIntOrNull() ?: return@mapNotNull null
                p to m.coerceIn(PrayerSettings.MIN_ADJUST, PrayerSettings.MAX_ADJUST)
            }.toMap()
        }
    }
}
