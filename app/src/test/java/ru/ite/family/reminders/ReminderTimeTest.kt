package ru.ite.family.reminders

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.ite.family.data.local.EventEntity

class ReminderTimeTest {
    private val zone = ZoneId.of("Europe/Moscow")

    private fun event(
        startsAt: Long,
        allDay: Boolean = false,
        status: String = "planned",
        enabled: Boolean = true,
        minutesBefore: Int? = null,
    ) = EventEntity(
        id = "e1",
        categoryId = "c1",
        title = "Событие",
        startsAt = startsAt,
        allDay = allDay,
        status = status,
        reminderEnabled = enabled,
        reminderMinutesBefore = minutesBefore,
    )

    @Test
    fun timedEventRemindsDayBefore() {
        val start = LocalDate.of(2026, 12, 5).atTime(18, 0).atZone(zone).toInstant().toEpochMilli()
        val trigger = ReminderTime.triggerAt(event(start), zone)
        assertEquals(start - 24L * 60 * 60 * 1000, trigger)
    }

    @Test
    fun allDayEventRemindsAtNine() {
        val start = LocalDate.of(2026, 12, 5).atStartOfDay(zone).toInstant().toEpochMilli()
        val trigger = ReminderTime.triggerAt(event(start, allDay = true), zone)
        assertEquals(
            LocalDate.of(2026, 12, 5).atTime(LocalTime.of(9, 0)).atZone(zone).toInstant().toEpochMilli(),
            trigger,
        )
    }

    @Test
    fun disabledDoneAndCancelledHaveNoReminder() {
        val start = LocalDate.of(2026, 12, 5).atTime(18, 0).atZone(zone).toInstant().toEpochMilli()
        assertNull(ReminderTime.triggerAt(event(start, enabled = false), zone))
        assertNull(ReminderTime.triggerAt(event(start, status = "done"), zone))
        assertNull(ReminderTime.triggerAt(event(start, status = "cancelled"), zone))
    }

    @Test
    fun lateCreatedEventIsNotScheduled() {
        val now = System.currentTimeMillis()
        assertFalse(ReminderTime.shouldSchedule(event(now + 10L * 60 * 60 * 1000), now, zone))
        assertTrue(ReminderTime.shouldSchedule(event(now + 30L * 60 * 60 * 1000), now, zone))
    }

    @Test
    fun customMinutesBeforeForTimedEvent() {
        val start = LocalDate.of(2026, 12, 5).atTime(18, 0).atZone(zone).toInstant().toEpochMilli()
        assertEquals(
            start - 15 * 60_000L,
            ReminderTime.triggerAt(event(start, minutesBefore = 15), zone),
        )
        assertEquals(
            start - 120 * 60_000L,
            ReminderTime.triggerAt(event(start, minutesBefore = 120), zone),
        )
        assertEquals(
            start - 2 * 24 * 60 * 60_000L,
            ReminderTime.triggerAt(event(start, minutesBefore = 2 * 1440), zone),
        )
    }

    @Test
    fun customMinutesShiftNineOClockForAllDay() {
        val start = LocalDate.of(2026, 12, 5).atStartOfDay(zone).toInstant().toEpochMilli()
        val dayBeforeNine = LocalDate.of(2026, 12, 4)
            .atTime(LocalTime.of(9, 0)).atZone(zone).toInstant().toEpochMilli()
        assertEquals(
            dayBeforeNine,
            ReminderTime.triggerAt(event(start, allDay = true, minutesBefore = 1440), zone),
        )
    }
}
