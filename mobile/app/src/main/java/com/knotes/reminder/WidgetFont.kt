package com.knotes.reminder

import android.content.Context
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
import androidx.annotation.LayoutRes
import androidx.annotation.StringRes
import com.knotes.R
import com.knotes.SettingsStore

/**
 * Text size for the home-screen widgets: one main size for all of them, and a size of its own for
 * any widget that should differ.
 *
 * The size is that of a widget's body text — a list row, a note, a task. Everything else in the
 * widget (title, times, counts) keeps its proportion to it, so the layouts' own sizes, drawn
 * around a [LAYOUT_BODY_SP] body, are scaled rather than replaced. A widget whose layout is sized
 * as a display (prayer times, dates) is scaled from [DEFAULT_SP] instead, so it looks as it always
 * did at the default.
 */
object WidgetFont {
    /** The main size's default: the recent-notes ("Last N days") feed's text. */
    const val DEFAULT_SP = 15
    const val MIN_SP = 10
    const val MAX_SP = 28

    /** The body size the widget layouts are drawn at. */
    private const val LAYOUT_BODY_SP = 13f

    /** Every widget, by the key its override is stored under, with the name Settings shows. */
    enum class Widget(val key: String, @StringRes val labelRes: Int, val displayStyle: Boolean = false) {
        RECENT_NOTES(RecentNotesWidget.SECTION, R.string.widgets_label_recent_notes),
        PLANS("list", R.string.widgets_plans_title),
        TOP_PRIORITY("priority", R.string.widgets_top_priority_title),
        BOOKMARKS("bookmarks", R.string.widgets_bookmarks_title),
        TODAY_TASKS(TodayTasksWidget.SECTION, R.string.widgets_label_today_tasks),
        WORK_INBOX(WorkInboxWidget.SECTION, R.string.widgets_label_work_inbox),
        TASKS_BOARD(TasksBoardWidget.SECTION, R.string.widgets_label_tasks_board),
        TODAY_JOURNAL(TodayJournalWidget.SECTION, R.string.widgets_today_journal_title),
        KPI("kpi", R.string.widgets_kpi_title),
        PHONE_STATUS("phone_status", R.string.widgets_label_phone_status),
        ALARMS("alarms", R.string.widgets_label_alarms_countdown),
        PRAYER("prayer", R.string.widgets_label_prayer_times, displayStyle = true),
        DATES("dates", R.string.widgets_label_dates, displayStyle = true),
        ;

        companion object {
            fun of(key: String): Widget? = entries.firstOrNull { it.key == key }
        }
    }

    /** The body text size of [widget], in sp: its own if set, else the main one. */
    fun sp(context: Context, widget: Widget): Int {
        val s = SettingsStore(context).value
        return (s.widgetTextOverrides[widget.key] ?: s.widgetTextSp).coerceIn(MIN_SP, MAX_SP)
    }

    /** What the layout's own sizes are multiplied by. */
    fun scale(context: Context, widget: Widget): Float =
        sp(context, widget) / if (widget.displayStyle) DEFAULT_SP.toFloat() else LAYOUT_BODY_SP

    /** Scales every text in [views], which was made from [layout], by [scale]. */
    fun apply(context: Context, views: RemoteViews, @LayoutRes layout: Int, scale: Float) {
        if (scale == 1f) return
        sizes(context, layout).forEach { (id, sp) ->
            views.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_SP, sp * scale)
        }
    }

    fun apply(context: Context, views: RemoteViews, @LayoutRes layout: Int, widget: Widget) =
        apply(context, views, layout, scale(context, widget))

    // ---- the layouts' own sizes ------------------------------------------------------------------

    private val cache = HashMap<Int, List<Pair<Int, Float>>>()

    /**
     * (view id, sp) of every text in [layout], read once by inflating it here — RemoteViews cannot
     * be asked, and keeping a second list by hand would drift from the XML.
     */
    private fun sizes(context: Context, @LayoutRes layout: Int): List<Pair<Int, Float>> = synchronized(cache) {
        cache.getOrPut(layout) {
            runCatching {
                val app = context.applicationContext
                @Suppress("DEPRECATION")
                val perSp = app.resources.displayMetrics.scaledDensity
                val root = LayoutInflater.from(app).inflate(layout, FrameLayout(app), false)
                val out = mutableListOf<Pair<Int, Float>>()
                fun walk(v: View) {
                    if (v is TextView && v.id != View.NO_ID) out += v.id to v.textSize / perSp
                    if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
                }
                walk(root)
                out
            }.getOrDefault(emptyList())
        }
    }
}
