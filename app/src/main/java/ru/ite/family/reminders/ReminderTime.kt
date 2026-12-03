package ru.ite.family.reminders

import java.time.Instant
import java.time.ZoneId
import ru.ite.family.data.local.EventEntity

object ReminderTime {
    private const val DAY_MS = 24L * 60 * 60 * 1000

    /**
     * Когда показывать напоминание: за сутки до обычного события или в 09:00
     * дня события для «весь день». null — напоминание не нужно.
     */
    fun shouldSchedule(
        event: EventEntity,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Boolean {
        val triggerAt = triggerAt(event, zone) ?: return false
        // Событие создано позже точки напоминания — не беспокоим (BR-001 R19).
        return triggerAt > now + 1_000
    }

    fun triggerAt(event: EventEntity, zone: ZoneId = ZoneId.systemDefault()): Long? {
        if (!event.reminderEnabled || event.status != "planned") return null
        return if (event.allDay) {
            val date = Instant.ofEpochMilli(event.startsAt).atZone(zone).toLocalDate()
            date.atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
        } else {
            event.startsAt - DAY_MS
        }
    }
}
