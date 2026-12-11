package com.knotes.recorder

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The containers/codecs offered, all chosen for speech: small files, mono, quick to start.
 *
 * [minSdk] is the Android level the encoder needs; older phones are offered the rest.
 */
enum class RecFormat(val ext: String, val minSdk: Int) {
    /** AAC in an .m4a — plays everywhere, the default. */
    M4A("m4a", 1),
    /** Opus in Ogg — the best voice quality for its size (Android 10+). */
    OPUS("ogg", 29),
    /** AMR wideband — the smallest; telephone-like, fine for dictation. */
    AMR_WB("amr", 1),
}

/** Voice-focused presets: the sample rate and bit rate each format gets at each level. */
enum class RecQuality { LOW, STANDARD, HIGH, MAX }

data class EncodeSpec(val sampleRate: Int, val bitRate: Int)

object RecorderFormats {

    fun spec(format: RecFormat, quality: RecQuality): EncodeSpec = when (format) {
        RecFormat.M4A -> when (quality) {
            RecQuality.LOW -> EncodeSpec(16_000, 32_000)
            RecQuality.STANDARD -> EncodeSpec(32_000, 64_000)
            RecQuality.HIGH -> EncodeSpec(44_100, 96_000)
            RecQuality.MAX -> EncodeSpec(48_000, 128_000)
        }
        // Opus runs at 48 kHz inside whatever is asked; the bit rate is what decides the size.
        RecFormat.OPUS -> when (quality) {
            RecQuality.LOW -> EncodeSpec(48_000, 16_000)
            RecQuality.STANDARD -> EncodeSpec(48_000, 24_000)
            RecQuality.HIGH -> EncodeSpec(48_000, 40_000)
            RecQuality.MAX -> EncodeSpec(48_000, 64_000)
        }
        // AMR-WB is 16 kHz by definition; its modes top out at 23.85 kb/s.
        RecFormat.AMR_WB -> when (quality) {
            RecQuality.LOW -> EncodeSpec(16_000, 12_650)
            RecQuality.STANDARD -> EncodeSpec(16_000, 15_850)
            RecQuality.HIGH, RecQuality.MAX -> EncodeSpec(16_000, 23_850)
        }
    }

    /** About how many megabytes an hour takes — shown beside the quality choice. */
    fun mbPerHour(format: RecFormat, quality: RecQuality): Int =
        (spec(format, quality).bitRate.toLong() * 3600 / 8 / 1_000_000).toInt().coerceAtLeast(1)

    const val DEFAULT_TEMPLATE = "{stamp}_{n}"

    /** Ready-made name patterns offered beside the free field. */
    val TEMPLATES = listOf("{stamp}_{n}", "{date}_{time}", "{n}_{time}", "{session}_{n}", "rec_{date}_{time}")

    private val UNSAFE = Regex("""[~/\\:*?"<>|\x00-\x1F]""")

    /**
     * A recording's file name (without extension) from [template]:
     * `{stamp}` 2026_12_10-143105, `{date}` 2026-12-10, `{time}` 14-31-05, `{n}` its number in the
     * session (01, 02 …), `{session}` the session's label (or "rec"). Anything else is kept as
     * written; characters a file name can't hold are dropped. Never blank.
     */
    fun fileStem(template: String, atMillis: Long, index: Int, sessionLabel: String): String {
        val d = Date(atMillis)
        fun f(p: String) = SimpleDateFormat(p, Locale.US).format(d)
        val label = sessionLabel.trim().replace(Regex("""\s+"""), "-").replace(UNSAFE, "").take(40).ifBlank { "rec" }
        val out = template.ifBlank { DEFAULT_TEMPLATE }
            .replace("{stamp}", f("yyyy_MM_dd-HHmmss"))
            .replace("{date}", f("yyyy-MM-dd"))
            .replace("{time}", f("HH-mm-ss"))
            .replace("{n}", index.toString().padStart(2, '0'))
            .replace("{session}", label)
            .replace(UNSAFE, "")
            .trim().trim('.')
        return out.ifBlank { f("yyyy_MM_dd-HHmmss") + "_" + index.toString().padStart(2, '0') }
    }

    /** 0:42, 12:05, 1:02:09. */
    fun clock(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
    }

    /**
     * One recording's line in the session note: its time, a link into the companion folder, its
     * length. The link is in angle brackets when the name has a space, so it still resolves.
     */
    fun entryLine(atMillis: Long, companionName: String, fileName: String, durationMs: Long): String {
        val time = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(atMillis))
        val target = "$companionName/$fileName"
        val link = if (target.any { it.isWhitespace() }) "<$target>" else target
        return "- $time [$fileName]($link) ${clock(durationMs)}"
    }
}
