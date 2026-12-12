package ru.ite.family.util

import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.ite.family.data.local.MemberEntity
import ru.ite.family.data.local.TaskEntity
import ru.ite.family.data.local.TaskWithAssignees

/** Предикаты задач, вынесенные из композиции (IMP-88). */
class TaskFiltersTest {

    private val today = LocalDate.of(2026, 12, 12)
    private val now = LocalDateTime.of(2026, 12, 12, 15, 0)
    private val me = "member-me"

    private fun task(
        status: String = "open",
        due: LocalDate? = today,
        minutes: Int? = null,
    ) = TaskEntity(
        id = "task-1",
        title = "Задача",
        status = status,
        dueDateEpochDay = due?.toEpochDay(),
        dueTimeMinutes = minutes,
    )

    private fun item(vararg ids: String) = TaskWithAssignees(
        task = task(),
        assignees = ids.map { MemberEntity(id = it, name = it, kind = "adult", color = 0L) },
    )

    @Test
    fun emptyAssigneesMeansEveryone() {
        assertTrue(isTaskMine(item(), me))
    }

    @Test
    fun assignedToMeIsMine() {
        assertTrue(isTaskMine(item(me), me))
    }

    @Test
    fun assignedToSomeoneElseIsNotMine() {
        assertFalse(isTaskMine(item("member-other"), me))
    }

    @Test
    fun overdueWhenDateInPast() {
        assertTrue(taskIsOverdue(task(due = today.minusDays(1)), now))
    }

    @Test
    fun todayWithFutureTimeIsNotOverdue() {
        assertFalse(taskIsOverdue(task(minutes = 16 * 60), now))
    }

    @Test
    fun todayWithPastTimeIsOverdue() {
        assertTrue(taskIsOverdue(task(minutes = 14 * 60), now))
    }

    @Test
    fun todayWithoutTimeIsNotOverdue() {
        assertFalse(taskIsOverdue(task(minutes = null), now))
    }

    @Test
    fun doneTaskIsNeverOverdue() {
        assertFalse(taskIsOverdue(task(status = "done", due = today.minusDays(3)), now))
    }

    @Test
    fun withoutDueDateIsNotOverdue() {
        assertFalse(taskIsOverdue(task(due = null), now))
    }
}
