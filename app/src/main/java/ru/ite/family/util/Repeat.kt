package ru.ite.family.util

/** Все семь дней: «ежедневно» хранится той же маской, что и еженедельно. */
const val ALL_WEEKDAYS = 0b1111111

fun maskToWeekdays(mask: Int): Set<Int> =
    (1..7).filter { mask and (1 shl (it - 1)) != 0 }.toSet()

fun weekdaysToMask(days: Set<Int>): Int =
    days.sumOf { 1 shl (it - 1) }
