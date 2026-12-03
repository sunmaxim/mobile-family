package ru.ite.family.reminders

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import ru.ite.family.FamilyApp

class ReminderWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getString("eventId") ?: return Result.success()
        val container = (applicationContext as FamilyApp).container
        val event = container.repository.eventForReminder(id) ?: return Result.success()
        if (event.status != "planned" || !event.reminderEnabled) return Result.success()
        ReminderNotifications.show(
            applicationContext,
            event,
            ReminderNotifications.eventTimeText(event),
        )
        return Result.success()
    }
}
