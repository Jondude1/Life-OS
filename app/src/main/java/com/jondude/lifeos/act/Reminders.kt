package com.jondude.lifeos.act

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.jondude.lifeos.core.Msg
import com.jondude.lifeos.core.Store
import com.jondude.lifeos.work.Proactive
import java.util.concurrent.TimeUnit

/** "Remind me at 4 to..." as a notification from Atlas. Cancelled by undo. */
object Reminders {
    fun set(ctx: Context, id: String, text: String, at: Long): Boolean {
        val delay = at - System.currentTimeMillis()
        if (delay < 0) return false
        val req = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setInputData(workDataOf("text" to text, "id" to id))
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("remind:$id", ExistingWorkPolicy.REPLACE, req)
        return true
    }

    fun cancel(ctx: Context, id: String) {
        WorkManager.getInstance(ctx).cancelUniqueWork("remind:$id")
    }
}

class ReminderWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val text = inputData.getString("text").orEmpty()
        val id = inputData.getString("id").orEmpty()
        Store.addChat(Msg(role = "atlas", text = "Reminder: $text"))
        Proactive.notify(applicationContext, 1000 + (id.hashCode() and 0xfff), "Atlas reminder", text, "atlas")
        return Result.success()
    }
}
