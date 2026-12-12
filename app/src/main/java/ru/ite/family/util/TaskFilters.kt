package ru.ite.family.util

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import ru.ite.family.data.local.TaskWithAssignees

/**
 * Предикаты задач, которые нужны сразу трём экранам («Сегодня», «Задачи», бейдж
 * навигации). Раньше были скопированы в UI-композицию и не покрывались тестами.
 */

/** Задача «моя», если исполнителей нет (общая) или я среди них. */
fun isTaskMine(item: TaskWithAssignees, memberId: String?): Boolean =
    item.assignees.isEmpty() || item.assignees.any { it.id == memberId }

/** Просрочена: срок в прошлом, либо сегодня и время уже прошло. */
fun taskIsOverdue(
    task: ru.ite.family.data.local.TaskEntity,
    now: LocalDateTime = LocalDateTime.now(),
): Boolean {
    if (task.status != "open") return false
    val due = task.dueDateEpochDay?.let(LocalDate::ofEpochDay) ?: return false
    val today = now.toLocalDate()
    val minutes = task.dueTimeMinutes
    return due.isBefore(today) ||
        (due == today && minutes != null && minutes < now.toLocalTime().minutesOfDay())
}

private fun LocalTime.minutesOfDay(): Int = hour * 60 + minute
