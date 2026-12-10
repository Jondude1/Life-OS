package com.jondude.lifeos.work

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.jondude.lifeos.LifeOsApp
import com.jondude.lifeos.MainActivity
import com.jondude.lifeos.R
import com.jondude.lifeos.core.LifeLogic
import com.jondude.lifeos.core.Logic
import com.jondude.lifeos.core.Prefs
import com.jondude.lifeos.core.Store
import com.jondude.lifeos.hub.CalendarRepo
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Atlas speaks first: a morning brief and an evening check-in, as notifications. */
object Proactive {
    fun schedule(ctx: Context) {
        val req = PeriodicWorkRequestBuilder<ProactiveWorker>(1, TimeUnit.HOURS).build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("atlas-proactive", ExistingPeriodicWorkPolicy.KEEP, req)
    }

    fun brief(ctx: Context): String {
        val now = System.currentTimeMillis()
        val c = Calendar.getInstance().apply {
            timeInMillis = now; set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59)
        }
        val events = CalendarRepo.events(ctx, now, c.timeInMillis)
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val hello = when { hour < 12 -> "Morning, Jon."; hour < 17 -> "Afternoon, Jon."; else -> "Evening, Jon." }
        val parts = mutableListOf(hello)
        parts += when {
            !CalendarRepo.hasPermission(ctx) -> "I can't see your calendar yet."
            events.isEmpty() -> "Nothing else on your calendar today."
            else -> {
                val first = events.first()
                val t = if (first.allDay) "all day" else SimpleDateFormat("h:mm", Locale.US).format(Date(first.start))
                "${events.size} thing${if (events.size == 1) "" else "s"} on your calendar, starting with ${first.title} at $t."
            }
        }
        val step = Store.currentStep()
        parts += when {
            step == null -> "We haven't picked this week's career step yet. Want to choose one together?"
            step.done -> "This week's career step is done. Nice."
            else -> "This week's career step: ${step.text}"
        }
        val big3 = Store.big3Today()
        parts += if (big3.items.isEmpty()) "Want to pick today's top three?"
        else "Today's top three: ${big3.items.joinToString(", ")}."
        val habits = Store.habits.all.filter { !it.archived }
        habits.maxByOrNull { LifeLogic.streak(it) }?.let { h ->
            val s = LifeLogic.streak(h)
            if (s >= 3) parts += "You're on a $s-day streak with ${h.name.lowercase()}."
        }
        com.jondude.lifeos.core.PeopleLogic.due(Store.people.all, Store.today()).firstOrNull()?.let {
            parts += "You planned to follow up with ${it.name}${if (it.company.isNotBlank()) " at ${it.company}" else ""}."
        }
        Logic.pickResurface(Store.ideas.all, now)?.let { parts += "An idea from your inbox: ${it.text.take(120)}" }
        return parts.joinToString(" ")
    }

    /** The evening nudge: how the day went, plus whatever of today's plan is still open. */
    fun checkIn(): String {
        val parts = mutableListOf("How did today go? Tell me one thing that gave you energy and one that drained you.")
        val today = Store.today()
        val b = Store.big3Today()
        val open = b.items.filterIndexed { i, _ -> !b.isDone(i) }
        if (b.items.isNotEmpty()) parts += if (open.isEmpty()) "All three of today's top three are done." else "Still open from your top three: ${open.joinToString(", ")}."
        val habits = Store.habits.all.filter { !it.archived }
        val left = habits.filter { today !in it.days }
        if (left.isNotEmpty())
            parts += "Habits not ticked yet: ${left.take(4).joinToString(", ") { it.name.lowercase() }}."
        val due = com.jondude.lifeos.core.PeopleLogic.due(Store.people.all, today)
        if (due.isNotEmpty()) parts += "Follow-up due with ${due.first().name}${if (due.size > 1) " and ${due.size - 1} more" else ""}."
        return parts.joinToString(" ")
    }

    fun notify(ctx: Context, id: Int, title: String, text: String, open: String) {
        if (ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val pi = PendingIntent.getActivity(ctx, id,
            Intent(ctx, MainActivity::class.java).putExtra("open", open).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(ctx, LifeOsApp.CHANNEL_ATLAS)
            .setSmallIcon(R.drawable.ic_fg)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .addAction(com.jondude.lifeos.reach.Reply.action(ctx, id))
            .build()
        try { NotificationManagerCompat.from(ctx).notify(id, n) } catch (_: SecurityException) {}
    }
}

class ProactiveWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val today = Logic.dayId(System.currentTimeMillis())
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        if (hour >= Prefs.briefHour && hour < Prefs.checkInHour && Prefs.lastDay("brief") != today) {
            Prefs.markDay("brief", today)
            Proactive.notify(ctx, 1, "Atlas", Proactive.brief(ctx), "atlas")
        }
        if (hour >= Prefs.checkInHour && hour < 23 && Prefs.lastDay("checkin") != today) {
            Prefs.markDay("checkin", today)
            Proactive.notify(ctx, 2, "Atlas check-in", Proactive.checkIn(), "checkin")
        }
        // Once a day: a copy of everything on the phone goes to the vault.
        if (Prefs.lastDay("backup") != today) com.jondude.lifeos.core.BackupSync.toVault(ctx)?.let { if (it) Prefs.markDay("backup", today) }
        // Sunday evening: the weekly review, once a week.
        val dow = Calendar.getInstance().get(Calendar.DAY_OF_WEEK)
        val week = Logic.weekId(System.currentTimeMillis())
        if (dow == Calendar.SUNDAY && hour >= 17 && hour < 22 && Prefs.lastDay("review") != week &&
            Store.reviews.get(week) == null) {
            Prefs.markDay("review", week)
            Proactive.notify(ctx, 3, "Weekly review",
                "Ten minutes to look back on the week: rate each part of life, note the wins, and pick three things to focus on next week.", "review")
        }
        com.jondude.lifeos.reach.Widget.refresh(ctx)
        return Result.success()
    }
}
