package ru.ite.family.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.os.Build
import android.util.Log
import androidx.work.WorkManager
import ru.ite.family.data.local.EventEntity

/**
 * Напоминания планируются точными алярмами: `WorkManager` в Doze сдвигал запуск
 * на десятки минут (IMP-85). Каждое событие — свой `PendingIntent`; requestCode —
 * хэш id, чтобы отмена попадала ровно в тот же алярм.
 */
object ReminderScheduler {
    const val ACTION_REMIND = "ru.ite.family.action.REMIND"
    const val EXTRA_EVENT_ID = "eventId"

    private const val TAG = "family-reminder"
    private const val PREFS = "family_reminders"
    private const val KEY_SCHEDULED_IDS = "scheduled_ids"

    /**
     * Планируем только ближайшие две недели: серии разворачиваются на 6 месяцев,
     * и алярм на каждое вхождение упирался в лимит Android (500 на приложение).
     * Дальние подхватывает пересборка из `SyncWorker` (каждые 15 минут) и при
     * открытии приложения — к моменту события оно уже в горизонте.
     */
    private const val HORIZON_MILLIS = 14L * 24 * 60 * 60 * 1000

    fun refresh(context: Context, events: List<EventEntity>, now: Long = System.currentTimeMillis()) {
        val appContext = context.applicationContext
        cancelLegacyWork(appContext)
        val manager = appContext.getSystemService(AlarmManager::class.java)
        cancelScheduled(appContext, manager)
        if (manager == null) return
        val scheduled = events
            .filter { isWithinHorizon(it.startsAt, now) }
            .filter { schedule(appContext, manager, it, now) }
            .map { it.id }
        prefs(appContext).edit()
            .putStringSet(KEY_SCHEDULED_IDS, scheduled.toSet())
            .apply()
    }

    /** Ближайшие две недели — то, что реально ставим алярмами. */
    internal fun isWithinHorizon(startsAt: Long, now: Long): Boolean =
        startsAt > now && startsAt - now <= HORIZON_MILLIS

    /** RequestCode алярма: стабильный (одинаковый в любом процессе) хэш id события. */
    fun requestCode(eventId: String): Int = eventId.hashCode()

    /** Разрешены ли точные алярмы (Android 12+ требует отдельного доступа). */
    fun canScheduleExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val manager = context.getSystemService(AlarmManager::class.java) ?: return false
        return manager.canScheduleExactAlarms()
    }

    /** Системный экран «Будильники и напоминания» для этого приложения. */
    fun requestExactAlarmPermission(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                    .setData(Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    private fun schedule(
        context: Context,
        manager: AlarmManager,
        event: EventEntity,
        now: Long,
    ): Boolean {
        if (!ReminderTime.shouldSchedule(event, now)) return false
        val triggerAt = ReminderTime.triggerAt(event) ?: return false
        val pending = pendingIntent(context, event.id)
        runCatching {
            if (canScheduleExact(manager)) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
            } else {
                // Без разрешения SCHEDULE_EXACT_ALARM система может сдвинуть алярм,
                // но напоминание всё равно придёт — лучше, чем ничего.
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
            }
        }.onFailure { error ->
            // Отказ будильника не должен ронять обновление напоминаний.
            Log.w(TAG, "Алярм для ${event.id} не поставлен", error)
        }
        return true
    }

    private fun canScheduleExact(manager: AlarmManager): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()

    private fun cancelScheduled(context: Context, manager: AlarmManager) {
        val ids = prefs(context).getStringSet(KEY_SCHEDULED_IDS, emptySet()).orEmpty().toList()
        ids.forEach { id ->
            val pending = pendingIntent(context, id)
            runCatching { manager?.cancel(pending) }
            pending.cancel()
        }
        prefs(context).edit().remove(KEY_SCHEDULED_IDS).apply()
    }

    /** Алярмы прошлых версий (`WorkManager`): иначе старое напоминание сработает повторно. */
    private fun cancelLegacyWork(context: Context) {
        runCatching { WorkManager.getInstance(context).cancelAllWorkByTag(TAG) }
    }

    private fun pendingIntent(context: Context, eventId: String): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java)
            .setAction(ACTION_REMIND)
            .putExtra(EXTRA_EVENT_ID, eventId)
        return PendingIntent.getBroadcast(
            context,
            requestCode(eventId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
