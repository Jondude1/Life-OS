package com.jondude.lifeos.reach

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.jondude.lifeos.MainActivity
import com.jondude.lifeos.R
import com.jondude.lifeos.core.Store
import com.jondude.lifeos.hub.CalendarRepo
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** The home-screen widget: what's next, this week's career step, and Talk, Idea and Find buttons. */
class Widget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) { ids.forEach { mgr.updateAppWidget(it, views(ctx)) } }

    companion object {
        fun refresh(ctx: Context) {
            try {
                val mgr = AppWidgetManager.getInstance(ctx)
                val ids = mgr.getAppWidgetIds(ComponentName(ctx, Widget::class.java))
                if (ids.isNotEmpty()) ids.forEach { mgr.updateAppWidget(it, views(ctx)) }
            } catch (_: Exception) {}
        }

        fun nextLine(ctx: Context, now: Long = System.currentTimeMillis()): String {
            val end = Calendar.getInstance().apply { timeInMillis = now; add(Calendar.DAY_OF_YEAR, 1); set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59) }
            val e = CalendarRepo.events(ctx, now, end.timeInMillis).firstOrNull { !it.allDay && it.end > now }
                ?: return if (CalendarRepo.hasPermission(ctx)) "Nothing else on your calendar" else "Hi, Jon"
            val today = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.DAY_OF_YEAR)
            val day = Calendar.getInstance().apply { timeInMillis = e.start }.get(Calendar.DAY_OF_YEAR)
            val time = SimpleDateFormat("h:mm a", Locale.US).format(Date(e.start))
            return when {
                e.start <= now -> "Now: ${e.title}"
                day == today -> "$time  ${e.title}"
                else -> "Tomorrow $time  ${e.title}"
            }
        }

        private fun pi(ctx: Context, code: Int, i: Intent) =
            PendingIntent.getActivity(ctx, code, i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        fun views(ctx: Context): RemoteViews = RemoteViews(ctx.packageName, R.layout.widget_atlas).apply {
            setTextViewText(R.id.w_next, nextLine(ctx))
            val step = try { Store.currentStep() } catch (_: Exception) { null }
            setTextViewText(R.id.w_step, when {
                step == null -> "No career step picked this week"
                step.done -> "This week's step is done"
                else -> "This week: ${step.text}"
            })
            setOnClickPendingIntent(R.id.w_root, pi(ctx, 400, Intent(ctx, MainActivity::class.java).putExtra("open", "atlas")))
            setOnClickPendingIntent(R.id.w_talk, pi(ctx, 401, Intent(ctx, MainActivity::class.java).putExtra("open", "talk")))
            setOnClickPendingIntent(R.id.w_idea, pi(ctx, 402, Intent(ctx, CaptureActivity::class.java).setAction(CaptureActivity.NEW_IDEA)))
            setOnClickPendingIntent(R.id.w_search, pi(ctx, 403, Intent(ctx, MainActivity::class.java).putExtra("open", "search")))
        }
    }
}
