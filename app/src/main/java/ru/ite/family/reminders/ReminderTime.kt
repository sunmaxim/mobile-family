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
        val minutes = event.reminderMinutesBefore
        val before = minutes?.let { it * 60_000L }
        return if (event.allDay) {
            // «Весь день» напоминает в 09:00; выбранный срок сдвигает эту точку
            // назад на N суток — «за день» = 09:00 предыдущего дня.
            val date = Instant.ofEpochMilli(event.startsAt).atZone(zone).toLocalDate()
            val nine = date.atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
            if (before == null) nine else nine - before
        } else if (before == null) {
            // Прежнее поведение по умолчанию — за сутки.
            event.startsAt - DAY_MS
        } else {
            event.startsAt - before
        }
    }
}
