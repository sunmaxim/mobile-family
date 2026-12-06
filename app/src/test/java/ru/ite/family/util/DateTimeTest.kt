package ru.ite.family.util

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class DateTimeTest {
    private val today = LocalDate.of(2026, 12, 3)

    @Test
    fun todayShowsRelativeAndFullDate() {
        assertEquals("Сегодня, 3 декабря 2026", today.fullRelativeLabel(today))
    }

    @Test
    fun tomorrowShowsRelativeAndFullDate() {
        assertEquals("Завтра, 4 декабря 2026", today.plusDays(1).fullRelativeLabel(today))
    }

    @Test
    fun farDateDoesNotRepeatMonthAndDay() {
        assertEquals("5 декабря 2026", today.plusDays(2).fullRelativeLabel(today))
    }

    @Test
    fun durationReadsInHours() {
        assertEquals("45 мин", 45.durationLabel())
        assertEquals("1 ч", 60.durationLabel())
        assertEquals("1 ч 30 мин", 90.durationLabel())
        assertEquals("9 ч", 540.durationLabel())
    }
}
