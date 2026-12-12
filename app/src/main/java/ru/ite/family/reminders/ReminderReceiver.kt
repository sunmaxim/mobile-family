package ru.ite.family.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import ru.ite.family.FamilyApp

/**
 * Приёмник точных алярмов и системных событий, после которых алярмы теряются
 * (перезагрузка, обновление пакета). Событие перечитывается из БД: к моменту
 * срабатывания его могли отменить или удалить.
 */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ReminderScheduler.ACTION_REMIND -> {
                val eventId = intent.getStringExtra(ReminderScheduler.EXTRA_EVENT_ID) ?: return
                showReminder(context, eventId)
            }
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> reschedule(context)
        }
    }

    private fun showReminder(context: Context, eventId: String) {
        val app = appOf(context) ?: return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
            try {
                val event = app.container.repository.eventForReminder(eventId) ?: return@launch
                if (event.status != "planned" || !event.reminderEnabled) return@launch
                ReminderNotifications.show(
                    app,
                    event,
                    ReminderNotifications.eventTimeText(event),
                )
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun reschedule(context: Context) {
        val app = appOf(context) ?: return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
            try {
                ReminderScheduler.refresh(app, app.container.repository.upcomingForReminders())
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun appOf(context: Context): FamilyApp? =
        (context.applicationContext as? FamilyApp) ?: (context as? FamilyApp)
}
