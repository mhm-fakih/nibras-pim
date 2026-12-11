package com.knotes.shots

import android.accessibilityservice.AccessibilityButtonController
import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import androidx.annotation.RequiresApi
import com.knotes.MainActivity
import com.knotes.R
import com.knotes.ui.SHOTS_DEST
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import kotlin.math.abs

/**
 * Takes screenshots with Android's accessibility screenshot (Android 11+): no "start recording the
 * screen?" prompt for each shot, and no screen-capture service kept running. It reads nothing on the
 * screen otherwise (no window content, no events of interest).
 *
 * Draws the floating button as an accessibility overlay (so no "draw over other apps" permission),
 * hidden while the picture is taken; and answers the navigation bar's accessibility button.
 */
class ShotService : AccessibilityService() {

    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private var scope: CoroutineScope? = null
    private var bubble: View? = null
    private var params: WindowManager.LayoutParams? = null
    private var busy = false
    private var a11yCallback: Any? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Shots.init(this)
        val sc = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope = sc
        sc.launch {
            Shots.state.map { Triple(it.buttonWanted, it.settings.buttonShape, it.settings.buttonSizeDp) }
                .distinctUntilChanged()
                .collect { (wanted, _, _) -> removeBubble(); if (wanted) addBubble() }
        }
        if (Build.VERSION.SDK_INT >= 26) registerA11yButton()
    }

    @RequiresApi(26)
    private fun registerA11yButton() {
        val cb = object : AccessibilityButtonController.AccessibilityButtonCallback() {
            override fun onClicked(controller: AccessibilityButtonController) {
                when (Shots.state.value.settings.a11yButton) {
                    A11yButtonAction.TOGGLE_BUTTON -> Shots.toggleButton()
                    A11yButtonAction.SHOOT -> capture(fromShade = false)
                }
            }
        }
        runCatching { accessibilityButtonController.registerAccessibilityButtonCallback(cb, main) }
        a11yCallback = cb
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        teardown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        teardown()
        super.onDestroy()
    }

    private fun teardown() {
        if (instance === this) instance = null
        removeBubble()
        scope?.cancel()
        scope = null
        if (Build.VERSION.SDK_INT >= 26) {
            (a11yCallback as? AccessibilityButtonController.AccessibilityButtonCallback)?.let {
                runCatching { accessibilityButtonController.unregisterAccessibilityButtonCallback(it) }
            }
        }
        a11yCallback = null
    }

    // ---- floating button -----------------------------------------------------------------------

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    @SuppressLint("ClickableViewAccessibility")
    private fun addBubble() {
        if (bubble != null) return
        val wm = getSystemService(WindowManager::class.java) ?: return
        val ss = Shots.state.value.settings
        val size = dp(ss.buttonSizeDp)
        val pos = getSharedPreferences(POS_PREFS, Context.MODE_PRIVATE)
        val lp = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = pos.getInt("x", resources.displayMetrics.widthPixels - size - dp(8))
            y = pos.getInt("y", resources.displayMetrics.heightPixels / 3)
        }
        val view = ShutterView(this, round = ss.buttonShape == ButtonShape.ROUND).apply {
            contentDescription = getString(R.string.shots_take)
        }
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        val longPress = ViewConfiguration.getLongPressTimeout().toLong()
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0
        var moved = false; var longFired = false
        val onLong = Runnable { longFired = true; vibrate(longArrayOf(0, 40)); openPage() }
        view.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; startX = lp.x; startY = lp.y
                    moved = false; longFired = false
                    main.postDelayed(onLong, longPress)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (!moved && (abs(dx) > slop || abs(dy) > slop)) { moved = true; main.removeCallbacks(onLong) }
                    if (moved) {
                        lp.x = startX + dx.toInt(); lp.y = startY + dy.toInt()
                        runCatching { wm.updateViewLayout(v, lp) }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    main.removeCallbacks(onLong)
                    if (moved) pos.edit().putInt("x", lp.x).putInt("y", lp.y).apply()
                    else if (!longFired) capture(fromShade = false)
                }
                MotionEvent.ACTION_CANCEL -> main.removeCallbacks(onLong)
            }
            true
        }
        runCatching { wm.addView(view, lp) }.onSuccess { bubble = view; params = lp }
            .onFailure { Log.w(TAG, "floating button not shown", it) }
    }

    private fun removeBubble() {
        val v = bubble ?: return
        runCatching { getSystemService(WindowManager::class.java)?.removeView(v) }
        bubble = null
        params = null
    }

    private fun openPage() {
        startActivity(Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(MainActivity.EXTRA_DEST, SHOTS_DEST))
    }

    // ---- capture -------------------------------------------------------------------------------

    /** Takes a screenshot. [fromShade]: asked from the notification or a tile, so the shade is closed first. */
    fun capture(fromShade: Boolean) {
        if (Build.VERSION.SDK_INT < 30) {
            Toast.makeText(this, R.string.shots_needs_android11, Toast.LENGTH_LONG).show()
            return
        }
        if (busy) return
        busy = true
        if (fromShade && Build.VERSION.SDK_INT >= 31) performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
        bubble?.visibility = View.INVISIBLE
        // Long enough for the button (or the shade) to be gone from the next frame.
        main.postDelayed({ takeNow() }, if (fromShade) 650L else 180L)
        // A safety net: whatever happens, the button comes back.
        main.postDelayed({ if (busy) done() }, 6_000L)
    }

    @RequiresApi(30)
    private fun takeNow() {
        runCatching {
            takeScreenshot(Display.DEFAULT_DISPLAY, io, object : TakeScreenshotCallback {
                override fun onSuccess(result: ScreenshotResult) {
                    val bmp = runCatching {
                        result.hardwareBuffer.use { hb ->
                            Bitmap.wrapHardwareBuffer(hb, result.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false)
                        }
                    }.getOrNull()
                    main.post { bubble?.visibility = View.VISIBLE }
                    if (bmp == null) { main.post { fail(-1) }; return }
                    val file = Shots.save(this@ShotService, bmp)
                    bmp.recycle()
                    main.post {
                        done()
                        if (file == null) { Toast.makeText(this@ShotService, R.string.shots_toast_not_saved, Toast.LENGTH_LONG).show(); return@post }
                        vibrate(longArrayOf(0, 35))
                        if (Shots.state.value.settings.openAnnotator) openAnnotator(file)
                        else Toast.makeText(this@ShotService, R.string.shots_toast_saved, Toast.LENGTH_SHORT).show()
                    }
                }

                override fun onFailure(errorCode: Int) { main.post { fail(errorCode) } }
            })
        }.onFailure { Log.w(TAG, "takeScreenshot", it); main.post { fail(-2) } }
    }

    private fun fail(code: Int) {
        done()
        Log.w(TAG, "screenshot failed: $code")
        val msg = if (code == ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT) R.string.shots_toast_too_soon else R.string.shots_toast_failed
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun done() {
        busy = false
        bubble?.visibility = View.VISIBLE
    }

    private fun openAnnotator(file: java.io.File) {
        Shots.setAnnotating(true)
        runCatching {
            startActivity(Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(MainActivity.EXTRA_VIEW_FILE, file.absolutePath)
                .putExtra(MainActivity.EXTRA_RETURN_ON_CLOSE, true))
        }.onFailure { Log.w(TAG, "annotator not opened", it) }
    }

    private fun vibrate(pattern: LongArray) {
        if (!Shots.state.value.settings.vibrate) return
        runCatching {
            val v = getSystemService(Vibrator::class.java) ?: return
            if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createWaveform(pattern, -1))
            else @Suppress("DEPRECATION") v.vibrate(pattern, -1)
        }
    }

    /**
     * The floating button: a viewfinder — four corner brackets (arcs when round) and a small dot in
     * the middle, nothing else, so what is under it stays readable.
     */
    private class ShutterView(context: Context, private val round: Boolean) : View(context) {
        private val d = context.resources.displayMetrics.density
        /** Dark brackets over a thin white edge: readable on light and dark pages alike. */
        private val edge = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE
            strokeCap = android.graphics.Paint.Cap.ROUND
            strokeJoin = android.graphics.Paint.Join.ROUND
            color = 0xE6FFFFFF.toInt()
            strokeWidth = 3.4f * d
        }
        private val line = android.graphics.Paint(edge).apply { color = 0xF2202124.toInt(); strokeWidth = 2f * d }
        private val edgeDot = android.graphics.Paint(edge).apply { style = android.graphics.Paint.Style.FILL }
        private val dot = android.graphics.Paint(line).apply { style = android.graphics.Paint.Style.FILL }

        override fun onDraw(canvas: android.graphics.Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            val side = minOf(w, h)
            val i = 4f * d
            val l = i; val t = i; val r = w - i; val b = h - i
            if (round) {
                val oval = android.graphics.RectF(l, t, r, b)
                for (p in listOf(edge, line)) for (start in listOf(200f, 290f, 20f, 110f)) canvas.drawArc(oval, start, 50f, false, p)
            } else {
                val arm = side * 0.26f
                val path = android.graphics.Path().apply {
                    moveTo(l, t + arm); lineTo(l, t); lineTo(l + arm, t)
                    moveTo(r - arm, t); lineTo(r, t); lineTo(r, t + arm)
                    moveTo(r, b - arm); lineTo(r, b); lineTo(r - arm, b)
                    moveTo(l + arm, b); lineTo(l, b); lineTo(l, b - arm)
                }
                canvas.drawPath(path, edge)
                canvas.drawPath(path, line)
            }
            canvas.drawCircle(w / 2, h / 2, side * 0.11f + 0.7f * d, edgeDot)
            canvas.drawCircle(w / 2, h / 2, side * 0.11f, dot)
        }
    }

    companion object {
        private const val TAG = "ShotService"
        private const val POS_PREFS = "knotes_shots_button"

        @Volatile var instance: ShotService? = null
            private set

        fun component(context: Context) = ComponentName(context, ShotService::class.java)

        /** Whether the accessibility service is switched on in Android's settings. */
        fun isEnabled(context: Context): Boolean {
            val list = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            val me = component(context)
            return list.split(':').any { ComponentName.unflattenFromString(it) == me }
        }

        /** From the notification or the tile; when the service is off, opens the page that explains it. */
        fun shoot(context: Context, fromShade: Boolean) {
            val s = instance
            if (s != null) s.capture(fromShade)
            else context.startActivity(Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(MainActivity.EXTRA_DEST, SHOTS_DEST))
        }
    }
}
