package ru.ite.family.util

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val RU = Locale("ru", "RU")
private val zone: ZoneId = ZoneId.systemDefault()

val dayMonthFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM", RU)
val dayMonthYearFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM yyyy", RU)
val timeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", RU)
val shortWeekdayFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("EE", RU)
val monthYearFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("LLLL yyyy", RU)
val dayNumberFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("d", RU)

fun Long.toLocalDate(): LocalDate = Instant.ofEpochMilli(this).atZone(zone).toLocalDate()

fun Long.toLocalDateTime(): LocalDateTime = Instant.ofEpochMilli(this).atZone(zone).toLocalDateTime()

fun LocalDate.startOfDayMillis(): Long =
    atStartOfDay(zone).toInstant().toEpochMilli()

fun LocalDate.toEpochDayLong(): Long = toEpochDay()

fun Long.epochDayToLocalDate(): LocalDate = LocalDate.ofEpochDay(this)

fun YearMonth.startMillis(): Long = atDay(1).startOfDayMillis()

fun YearMonth.endExclusiveMillis(): Long = plusMonths(1).atDay(1).startOfDayMillis()

fun monthGrid(yearMonth: YearMonth): List<LocalDate?> {
    val first = yearMonth.atDay(1)
    val shift = first.dayOfWeek.value - 1
    val length = yearMonth.lengthOfMonth()
    val cells = mutableListOf<LocalDate?>()
    repeat(shift) { cells += null }
    for (day in 1..length) cells += yearMonth.atDay(day)
    while (cells.size % 7 != 0) cells += null
    return cells
}

fun LocalDate.weekdayShort(): String =
    dayOfWeek.getDisplayName(TextStyle.SHORT, RU).replaceFirstChar { it.uppercase() } + "."

fun LocalDate.dayMonth(): String = format(dayMonthFormatter)

fun LocalDate.dayMonthYear(): String = format(dayMonthYearFormatter)

fun LocalDate.isWeekend(): Boolean = dayOfWeek.value >= 6

fun LocalDate.relativeDayLabel(today: LocalDate = LocalDate.now()): String = when (this) {
    today -> "Сегодня"
    today.plusDays(1) -> "Завтра"
    today.minusDays(1) -> "Вчера"
    else -> this.dayMonth()
}

/** «Сегодня, 3 декабря 2026» для ближних дат, иначе «5 декабря 2026» без дубля. */
fun LocalDate.fullRelativeLabel(today: LocalDate = LocalDate.now()): String {
    val relative = relativeDayLabel(today)
    return if (relative == dayMonth()) dayMonthYear() else "$relative, ${dayMonthYear()}"
}

fun Int.asTimeLabel(): String = "%02d:%02d".format(this / 60, this % 60)

/** Минуты по-человечески: 540 → «9 ч», 90 → «1 ч 30 мин», 45 → «45 мин». */
fun Int.durationLabel(): String {
    val minutes = coerceAtLeast(0)
    if (minutes < 60) return "$minutes мин"
    val hours = minutes / 60
    val rest = minutes % 60
    return if (rest == 0) "$hours ч" else "$hours ч $rest мин"
}
