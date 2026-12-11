package com.knotes.recorder

import android.content.Context
import android.media.MediaRecorder
import android.os.Build

/** Where the sound is taken from — the same mic, processed differently by the phone. */
enum class RecSource(val androidSource: Int, val minSdk: Int) {
    /** The phone's ordinary recording path, with its own gain control. */
    MIC(MediaRecorder.AudioSource.MIC, 1),
    /** Tuned for speech: noise suppression and echo cancelling — good in a car. */
    VOICE_COMMUNICATION(MediaRecorder.AudioSource.VOICE_COMMUNICATION, 1),
    /** Tuned for dictation (what speech recognisers use); little processing. */
    VOICE_RECOGNITION(MediaRecorder.AudioSource.VOICE_RECOGNITION, 1),
    /** No processing at all, where the phone offers it. */
    UNPROCESSED(MediaRecorder.AudioSource.UNPROCESSED, 24),
}

/** The recorder's own settings, kept apart from the app's main ones. */
data class RecorderSettings(
    val format: RecFormat = RecFormat.M4A,
    val quality: RecQuality = RecQuality.STANDARD,
    val source: RecSource = RecSource.VOICE_COMMUNICATION,
    val nameTemplate: String = RecorderFormats.DEFAULT_TEMPLATE,
    /** The session note's type code (N, a plain note, unless changed); blank = the app's default type. */
    val noteType: String = "N",
    /** The session note's category code; blank = the app's default category. */
    val noteCategory: String = "",
    /** A constant session is cut into files this long, so one bad file never loses everything; 0 = one file. */
    val chunkMinutes: Int = 30,
    /** Vibrate briefly when a recording starts and stops — confirmation without looking (driving). */
    val vibrate: Boolean = true,
) {
    /** The format actually used: one this phone can't encode falls back to M4A. */
    val effectiveFormat: RecFormat get() = if (Build.VERSION.SDK_INT >= format.minSdk) format else RecFormat.M4A
    val effectiveSource: RecSource get() = if (Build.VERSION.SDK_INT >= source.minSdk) source else RecSource.MIC

    companion object {
        private const val PREFS = "knotes_recorder"
        const val MAX_CHUNK = 240

        fun load(context: Context): RecorderSettings {
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val d = RecorderSettings()
            return RecorderSettings(
                format = enumOr(p.getString("format", null), d.format),
                quality = enumOr(p.getString("quality", null), d.quality),
                source = enumOr(p.getString("source", null), d.source),
                nameTemplate = p.getString("name_template", null) ?: d.nameTemplate,
                noteType = p.getString("note_type", null) ?: d.noteType,
                noteCategory = p.getString("note_category", "") ?: "",
                chunkMinutes = p.getInt("chunk_minutes", d.chunkMinutes).coerceIn(0, MAX_CHUNK),
                vibrate = p.getBoolean("vibrate", d.vibrate),
            )
        }

        fun save(context: Context, s: RecorderSettings) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("format", s.format.name)
                .putString("quality", s.quality.name)
                .putString("source", s.source.name)
                .putString("name_template", s.nameTemplate.trim())
                .putString("note_type", s.noteType.trim())
                .putString("note_category", s.noteCategory.trim())
                .putInt("chunk_minutes", s.chunkMinutes.coerceIn(0, MAX_CHUNK))
                .putBoolean("vibrate", s.vibrate)
                .apply()
        }

        private inline fun <reified E : Enum<E>> enumOr(name: String?, fallback: E): E =
            name?.let { n -> enumValues<E>().firstOrNull { it.name == n } } ?: fallback
    }
}
