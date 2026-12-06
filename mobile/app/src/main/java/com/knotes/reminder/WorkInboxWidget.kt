package com.knotes.reminder

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.RemoteViews
import com.knotes.MainActivity
import com.knotes.R
import com.knotes.nibras.WorkCapture
import com.knotes.nibras.WorkInbox
import com.knotes.ui.QuickTaskActivity
import com.knotes.ui.WORK_INBOX_DEST

/**
 * Home-screen widget: the work inbox's open captures (state raw), newest first, with a bar for
 * adding another — the same frame as [TodayTasksWidget], and the same floating input
 * ([QuickTaskActivity], told it is the inbox by [QuickTaskActivity.EXTRA_TYPE] = [TYPE]).
 *
 * What it lists is the phone's copy of the server's list with the actions not yet sent applied
 * ([WorkInbox.view]), so an item added offline shows at once, marked as waiting. Tapping the title
 * sends what is waiting and fetches the list again; tapping a row opens the Work inbox screen.
 */
class WorkInboxWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { id ->
            manager.updateAppWidget(id, build(context, id))
            manager.notifyAppWidgetViewDataChanged(id, R.id.tt_list)
        }
    }

    companion object {
        /** The section segment [PlansWidgetService] switches on for these rows. */
        const val SECTION = "work_inbox"

        /** [QuickTaskActivity.EXTRA_TYPE] for an inbox capture (not a note type). */
        const val TYPE = "work_inbox"

        /** The open captures, newest first: the saved list with the unsent actions applied. */
        fun openCaptures(context: Context): List<WorkCapture> {
            WorkInbox.seed(context)
            val saved = runCatching { WorkInbox.cached(context) }.getOrNull().orEmpty()
            return WorkInbox.view(saved, WorkInbox.sent.value + WorkInbox.pending.value)
                .filter { it.state == WorkInbox.RAW }
                // Unsent ones carry -(time added), so they sort as the newest; the rest by id.
                .sortedByDescending { if (it.id < 0) Long.MAX_VALUE + it.id else it.id }
        }

        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            manager.getAppWidgetIds(ComponentName(context, WorkInboxWidget::class.java)).forEach { id ->
                manager.updateAppWidget(id, build(context, id))
                manager.notifyAppWidgetViewDataChanged(id, R.id.tt_list)
            }
        }

        private fun build(context: Context, widgetId: Int): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_today_tasks)
            WidgetFont.apply(context, views, R.layout.widget_today_tasks, WidgetFont.Widget.WORK_INBOX)
            val count = runCatching { openCaptures(context).size }.getOrDefault(0)
            views.setTextViewText(R.id.tt_title, context.getString(R.string.widgets_label_work_inbox))
            WidgetCounts.apply(views, WidgetCounts.plain(count), R.id.tt_badge)
            views.setTextViewText(R.id.tt_add, context.getString(R.string.widgets_work_inbox_add))
            views.setTextViewText(R.id.tt_empty, context.getString(R.string.widgets_work_inbox_empty))
            views.setRemoteAdapter(R.id.tt_list, sectionIntent(context, widgetId))
            views.setEmptyView(R.id.tt_list, R.id.tt_empty)

            views.setOnClickPendingIntent(
                R.id.tt_add,
                PendingIntent.getActivity(
                    context, "work_inbox_add".hashCode(),
                    Intent(context, QuickTaskActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        .putExtra(QuickTaskActivity.EXTRA_TYPE, TYPE),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            // The list is the server's: the title sends what is waiting and fetches it again.
            views.setOnClickPendingIntent(
                R.id.tt_title,
                WidgetTapReceiver.pendingIntent(context, "work_inbox_refresh".hashCode(), sync = true),
            )
            val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            views.setPendingIntentTemplate(
                R.id.tt_list,
                PendingIntent.getActivity(
                    context, SECTION.hashCode(),
                    Intent(context, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        .putExtra(MainActivity.EXTRA_DEST, WORK_INBOX_DEST),
                    PendingIntent.FLAG_UPDATE_CURRENT or mutable,
                ),
            )
            return views
        }

        private fun sectionIntent(context: Context, widgetId: Int): Intent =
            Intent(context, PlansWidgetService::class.java).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                data = Uri.parse("widget://plans/$SECTION/$widgetId")
            }
    }
}
