package com.jondude.lifeos.reach

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import androidx.work.CoroutineWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.jondude.lifeos.LifeOsApp
import com.jondude.lifeos.MainActivity
import com.jondude.lifeos.R
import com.jondude.lifeos.brain.Brain

/**
 * Talk to Atlas from the notification shade: Atlas's notifications carry a Reply box, the answer comes back as
 * another notification with its own Reply box, so a whole exchange can happen without opening the app.
 */
object Reply {
    const val KEY = "atlas_reply"
    const val ACTION = "com.jondude.lifeos.REPLY"
    const val NOTE_ID = 7

    fun action(ctx: Context, notifId: Int): NotificationCompat.Action {
        val input = RemoteInput.Builder(KEY).setLabel("Reply to Atlas").build()
        val pi = PendingIntent.getBroadcast(ctx, 300 + notifId,
            Intent(ctx, ReplyReceiver::class.java).setAction(ACTION).putExtra("notif", notifId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
        return NotificationCompat.Action.Builder(R.drawable.ic_fg, "Reply", pi).addRemoteInput(input).setAllowGeneratedReplies(true).build()
    }

    /** Atlas's answer, with its own reply box. */
    fun post(ctx: Context, you: String, atlas: String, working: Boolean = false) {
        if (ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val open = PendingIntent.getActivity(ctx, NOTE_ID,
            Intent(ctx, MainActivity::class.java).putExtra("open", "chat").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val style = NotificationCompat.MessagingStyle(androidx.core.app.Person.Builder().setName("You").build())
            .addMessage(you, System.currentTimeMillis() - 1, null as androidx.core.app.Person?)
            .addMessage(atlas, System.currentTimeMillis(), androidx.core.app.Person.Builder().setName("Atlas").build())
        val b = NotificationCompat.Builder(ctx, LifeOsApp.CHANNEL_ATLAS)
            .setSmallIcon(R.drawable.ic_fg)
            .setStyle(style)
            .setContentIntent(open)
            .setOnlyAlertOnce(working)
            .setAutoCancel(!working)
        if (working) b.setProgress(0, 0, true) else b.addAction(action(ctx, NOTE_ID))
        try { NotificationManagerCompat.from(ctx).notify(NOTE_ID, b.build()) } catch (_: SecurityException) {}
    }
}

class ReplyReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(Reply.KEY)?.toString()?.trim().orEmpty()
        if (text.isBlank()) return
        val from = intent.getIntExtra("notif", 0)
        if (from != Reply.NOTE_ID) NotificationManagerCompat.from(ctx).cancel(from)
        Reply.post(ctx, text, "Thinking…", working = true)
        val req = OneTimeWorkRequestBuilder<ReplyWorker>()
            .setInputData(workDataOf("text" to text))
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        WorkManager.getInstance(ctx).enqueue(req)
    }
}

class ReplyWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val text = inputData.getString("text").orEmpty()
        if (text.isBlank()) return Result.success()
        val r = Brain.chat(applicationContext, text)
        val waiting = r.actions.count { it.state == "pending" }
        val extra = if (waiting > 0) "\n\n$waiting thing${if (waiting == 1) "" else "s"} need${if (waiting == 1) "s" else ""} your OK in the app." else ""
        Reply.post(applicationContext, text, r.text + extra)
        Widget.refresh(applicationContext)
        return Result.success()
    }

    override suspend fun getForegroundInfo(): androidx.work.ForegroundInfo {
        val n = NotificationCompat.Builder(applicationContext, LifeOsApp.CHANNEL_ATLAS)
            .setSmallIcon(R.drawable.ic_fg).setContentTitle("Atlas is thinking").setProgress(0, 0, true).build()
        return androidx.work.ForegroundInfo(Reply.NOTE_ID + 1, n)
    }
}
