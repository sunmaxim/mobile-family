package ru.ite.family.reminders

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit
import ru.ite.family.data.local.EventEntity

object ReminderScheduler {
    private const val TAG = "family-reminder"

    fun refresh(context: Context, events: List<EventEntity>, now: Long = System.currentTimeMillis()) {
        val manager = WorkManager.getInstance(context)
        manager.cancelAllWorkByTag(TAG)
        events.forEach { event -> schedule(context, event, now) }
    }

    private fun schedule(context: Context, event: EventEntity, now: Long) {
        if (!ReminderTime.shouldSchedule(event, now)) return
        val triggerAt = ReminderTime.triggerAt(event) ?: return
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(triggerAt - now, TimeUnit.MILLISECONDS)
            .setInputData(workDataOf("eventId" to event.id))
            .addTag(TAG)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "family-reminder-${event.id}",
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }
}
