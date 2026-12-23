package com.knotes.shots

import android.app.KeyguardManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Environment
import android.os.PowerManager
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * The activity log: while it is on, the screenshot service takes a silent screenshot every few
 * minutes, but only while the phone is in use — screen on, unlocked, and either touched since the
 * last one or showing something new (a video counts, a screen left on untouched does not).
 *
 * Saved as `<folder>/<yyyy-MM-dd>/<HHmmss>_<app>.webp` (half size, lossy, about 30–60 KB), and
 * one line per shot in that day's `log.tsv` (time, app package, app name, file). A `.nomedia`
 * file keeps them out of the gallery.
 */
object ActivityLog {
    private const val TAG = "ActivityLog"
    private const val MAX_WIDTH = 540
    private const val QUALITY = 60
    /** Mean difference (0–255) under which two screens count as the same: the clock ticking is not a change. */
    private const val SAME_SCREEN = 1.5

    /** "/SLog" (or "SLog") is under the phone's storage root; a full /storage/… or /sdcard/… path is kept. */
    fun folder(raw: String): File {
        val p = raw.trim().ifBlank { ShotSettings.DEFAULT_LOG_DIR }
        val root = Environment.getExternalStorageDirectory()
        return when {
            p.startsWith("/storage/") || p.startsWith("/sdcard/") || p == "/sdcard" -> File(p)
            else -> File(root, p.trimStart('/'))
        }
    }

    /** Screen on and unlocked: the only time a shot can show what the phone is used for. */
    fun inUse(context: Context): Boolean {
        val pm = context.getSystemService(PowerManager::class.java) ?: return false
        val km = context.getSystemService(KeyguardManager::class.java)
        return pm.isInteractive && km?.isKeyguardLocked != true
    }

    /** A tiny grey thumbnail, to tell a new screen from the same one left on. */
    fun signature(bmp: Bitmap): IntArray {
        val small = Bitmap.createScaledBitmap(bmp, 24, 48, true)
        val px = IntArray(24 * 48)
        small.getPixels(px, 0, 24, 0, 0, 24, 48)
        if (small !== bmp) small.recycle()
        return IntArray(px.size) { val c = px[it]; ((c shr 16 and 0xff) * 3 + (c shr 8 and 0xff) * 6 + (c and 0xff)) / 10 }
    }

    fun sameScreen(a: IntArray?, b: IntArray): Boolean {
        if (a == null || a.size != b.size) return false
        var sum = 0L
        for (i in a.indices) sum += abs(a[i] - b[i])
        return sum.toDouble() / a.size < SAME_SCREEN
    }

    fun appName(context: Context, pkg: String?): String {
        if (pkg.isNullOrBlank()) return ""
        return runCatching {
            val pm = context.packageManager
            @Suppress("DEPRECATION")
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        }.getOrDefault("")
    }

    private fun dayDir(base: File, now: Long): File {
        val day = File(base, SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now)))
        if (!day.isDirectory) day.mkdirs()
        runCatching { File(base, ".nomedia").takeIf { !it.exists() }?.createNewFile() }
        return day
    }

    private fun safe(pkg: String?) = pkg.orEmpty().ifBlank { "unknown" }.replace(Regex("[^A-Za-z0-9._-]"), "_")

    /** Saves [bmp] and its log line; returns the file, or null when it could not be written. */
    fun save(context: Context, dirSetting: String, bmp: Bitmap, pkg: String?): File? {
        val now = System.currentTimeMillis()
        return runCatching {
            val day = dayDir(folder(dirSetting), now)
            val stamp = SimpleDateFormat("HHmmss", Locale.US).format(Date(now))
            val file = File(day, "${stamp}_${safe(pkg)}.webp")
            val scaled = if (bmp.width > MAX_WIDTH)
                Bitmap.createScaledBitmap(bmp, MAX_WIDTH, bmp.height * MAX_WIDTH / bmp.width, true) else bmp
            try {
                file.outputStream().use { scaled.compress(ShotFormat.WEBP.compressFormat(), QUALITY, it) }
            } finally { if (scaled !== bmp) scaled.recycle() }
            line(day, now, pkg, appName(context, pkg), file.name)
            file
        }.onFailure { Log.w(TAG, "activity shot not saved", it) }.getOrNull()
    }

    /** A line with no picture (an app that blocks screenshots, a failed shot). */
    fun note(context: Context, dirSetting: String, pkg: String?, what: String) {
        val now = System.currentTimeMillis()
        runCatching { line(dayDir(folder(dirSetting), now), now, pkg, appName(context, pkg), "($what)") }
            .onFailure { Log.w(TAG, "activity line not written", it) }
    }

    private fun line(day: File, now: Long, pkg: String?, name: String, file: String) {
        val log = File(day, "log.tsv")
        val head = if (log.exists()) "" else "time\tpackage\tapp\tfile\n"
        val time = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(now))
        log.appendText(head + listOf(time, pkg.orEmpty(), name, file).joinToString("\t") { it.replace('\t', ' ') } + "\n")
    }
}
