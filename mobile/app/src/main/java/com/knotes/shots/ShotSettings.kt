package com.knotes.shots

import android.content.Context
import android.graphics.Bitmap
import android.os.Build

/** The image file a screenshot is saved as. */
enum class ShotFormat(val ext: String, val lossy: Boolean) {
    /** Lossless: text stays sharp, the annotator keeps it PNG. About 0.5–1.5 MB a shot. */
    PNG("png", false),
    JPEG("jpg", true),
    /** Smallest at the same look; lossy WebP needs Android 11, which screenshots need anyway. */
    WEBP("webp", true);

    @Suppress("DEPRECATION")
    fun compressFormat(): Bitmap.CompressFormat = when (this) {
        PNG -> Bitmap.CompressFormat.PNG
        JPEG -> Bitmap.CompressFormat.JPEG
        WEBP -> if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
    }
}

/** What the phone's accessibility button (the person icon in the navigation bar) does. */
enum class A11yButtonAction { TOGGLE_BUTTON, SHOOT }

enum class ButtonShape { SQUARE, ROUND }

/** The screenshot tool's own settings, kept apart from the app's main ones. */
data class ShotSettings(
    val format: ShotFormat = ShotFormat.PNG,
    /** For JPEG and WebP. */
    val quality: Int = 90,
    val nameTemplate: String = DEFAULT_TEMPLATE,
    /** The session note's type code (J, a journal entry, unless changed); blank = the app's default type. */
    val noteType: String = "J",
    /** The session note's category code; blank = the app's default category. */
    val noteCategory: String = "",
    /** Open each screenshot in the annotator right after it is taken. */
    val openAnnotator: Boolean = true,
    /** Show the floating button even with no session open (each shot then gets its own note). */
    val buttonAlways: Boolean = false,
    val buttonShape: ButtonShape = ButtonShape.SQUARE,
    /** The floating button's side, in dp. */
    val buttonSizeDp: Int = 48,
    val a11yButton: A11yButtonAction = A11yButtonAction.TOGGLE_BUTTON,
    val vibrate: Boolean = true,
    /** The activity log: a silent screenshot every [logMinutes] while the phone is in use. */
    val logEnabled: Boolean = false,
    val logMinutes: Int = 5,
    /** "/SLog" is read from the phone's storage root (/storage/emulated/0/SLog). */
    val logDir: String = DEFAULT_LOG_DIR,
) {
    companion object {
        const val DEFAULT_TEMPLATE = "{stamp}_{n}"
        val TEMPLATES = listOf("{stamp}_{n}", "{date}_{time}", "{session}_{n}", "{session}_{stamp}", "shot_{date}_{time}")
        val SIZES = listOf(36, 48, 60, 72)
        val QUALITIES = listOf(80, 90, 100)
        const val DEFAULT_LOG_DIR = "/SLog"
        val LOG_MINUTES = listOf(1, 2, 5, 10, 15, 30)

        private const val PREFS = "knotes_shots"

        fun load(context: Context): ShotSettings {
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val d = ShotSettings()
            return ShotSettings(
                format = enumOr(p.getString("format", null), d.format),
                quality = p.getInt("quality", d.quality).coerceIn(50, 100),
                nameTemplate = p.getString("name_template", null) ?: d.nameTemplate,
                noteType = p.getString("note_type", null) ?: d.noteType,
                noteCategory = p.getString("note_category", null) ?: d.noteCategory,
                openAnnotator = p.getBoolean("open_annotator", d.openAnnotator),
                buttonAlways = p.getBoolean("button_always", d.buttonAlways),
                buttonShape = enumOr(p.getString("button_shape", null), d.buttonShape),
                buttonSizeDp = p.getInt("button_size", d.buttonSizeDp).coerceIn(28, 96),
                a11yButton = enumOr(p.getString("a11y_button", null), d.a11yButton),
                vibrate = p.getBoolean("vibrate", d.vibrate),
                logEnabled = p.getBoolean("log_enabled", d.logEnabled),
                logMinutes = p.getInt("log_minutes", d.logMinutes).coerceIn(1, 240),
                logDir = p.getString("log_dir", null)?.takeIf { it.isNotBlank() } ?: d.logDir,
            )
        }

        fun save(context: Context, s: ShotSettings) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("format", s.format.name)
                .putInt("quality", s.quality)
                .putString("name_template", s.nameTemplate.trim())
                .putString("note_type", s.noteType.trim())
                .putString("note_category", s.noteCategory.trim())
                .putBoolean("open_annotator", s.openAnnotator)
                .putBoolean("button_always", s.buttonAlways)
                .putString("button_shape", s.buttonShape.name)
                .putInt("button_size", s.buttonSizeDp)
                .putString("a11y_button", s.a11yButton.name)
                .putBoolean("vibrate", s.vibrate)
                .putBoolean("log_enabled", s.logEnabled)
                .putInt("log_minutes", s.logMinutes)
                .putString("log_dir", s.logDir.trim())
                .apply()
            Shots.settingsChanged(s)
        }

        private inline fun <reified E : Enum<E>> enumOr(name: String?, fallback: E): E =
            name?.let { n -> enumValues<E>().firstOrNull { it.name == n } } ?: fallback
    }
}
