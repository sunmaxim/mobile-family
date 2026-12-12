package ru.ite.family.ui.state

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.ite.family.data.FamilyRepository
import ru.ite.family.data.local.TaskEntity
import ru.ite.family.data.local.TaskWithAssignees
import ru.ite.family.data.logs.ClientLogs
import ru.ite.family.data.sync.SyncManager

/** Задачи: список и сохранение (в том числе серии повторов). */
internal class TasksController(
    repo: FamilyRepository,
    sync: SyncManager,
    scope: CoroutineScope,
    app: Application,
    logs: ClientLogs,
    onMessage: (String) -> Unit,
    requestSync: () -> Unit,
) : ControllerBase(repo, sync, scope, app, logs, onMessage, requestSync) {

    val tasks: StateFlow<List<TaskWithAssignees>> = repo.tasks
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun saveTask(task: TaskEntity, assigneeIds: List<String>) {
        scope.launch {
            if (task.repeatWeekdays != 0 || task.repeatMonthlyDay > 0) {
                repo.saveTaskSeries(task, assigneeIds)
            } else {
                repo.saveTask(task, assigneeIds)
            }
            requestSync()
        }
    }

    fun setTaskDone(id: String, done: Boolean) {
        mutate("Не удалось обновить задачу") { repo.setTaskDone(id, done) }
    }

    fun deleteTask(id: String) {
        mutate("Не удалось удалить задачу") { repo.deleteTask(id) }
    }
}
