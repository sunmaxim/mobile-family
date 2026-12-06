package ru.ite.family.ui.tasks

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.util.UUID
import ru.ite.family.data.local.MemberEntity
import ru.ite.family.data.local.TaskEntity
import ru.ite.family.data.local.TaskWithAssignees
import ru.ite.family.ui.FamilyViewModel
import ru.ite.family.ui.components.FamilySwitch
import ru.ite.family.ui.components.FamilyTimePickerDialog
import ru.ite.family.ui.components.ScheduleField
import ru.ite.family.ui.components.FamilyTextField
import ru.ite.family.ui.components.familyFilterChipColors
import ru.ite.family.ui.components.EmptyHint
import ru.ite.family.ui.components.MemberAvatar
import ru.ite.family.ui.components.SyncRefreshBox
import ru.ite.family.ui.components.TaskRow
import ru.ite.family.ui.components.taskIsOverdue
import ru.ite.family.util.relativeDayLabel
import ru.ite.family.util.timeFormatter

private enum class TaskFilter(val label: String) {
    MY("Мои"),
    ALL("Все"),
    OVERDUE("Просроченные"),
    NO_DATE("Без срока"),
    ARCHIVE("Архив"),
}

@Composable
fun TasksScreen(
    vm: FamilyViewModel,
    startCreate: Boolean = false,
    onCreateHandled: () -> Unit = {},
) {
    val tasks by vm.tasks.collectAsState()
    val adults by vm.adults.collectAsState()
    val member by vm.currentMember.collectAsState()
    var filter by remember { mutableStateOf(TaskFilter.MY) }
    var editorOpen by remember { mutableStateOf(false) }
    var editorTask by remember { mutableStateOf<TaskWithAssignees?>(null) }
    var memberMenu by remember { mutableStateOf(false) }

    LaunchedEffect(startCreate) {
        if (startCreate) {
            editorTask = null
            editorOpen = true
            onCreateHandled()
        }
    }

    val today = LocalDate.now()
    val filtered = remember(tasks, filter, member?.id, today) {
        val active = tasks.filter { it.task.status == "open" }
        when (filter) {
            TaskFilter.MY -> active.filter { item ->
                item.assignees.isEmpty() || item.assignees.any { it.id == member?.id }
            }
            TaskFilter.ALL -> active
            TaskFilter.OVERDUE -> active.filter { taskIsOverdue(it.task) }
            TaskFilter.NO_DATE -> active.filter { it.task.dueDateEpochDay == null }
            TaskFilter.ARCHIVE -> tasks.filter { it.task.status == "done" }
        }
    }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = {
                editorTask = null
                editorOpen = true
            }) {
                Icon(Icons.Default.Add, contentDescription = "Новая задача")
            }
        },
    ) { padding ->
        SyncRefreshBox(
            vm = vm,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        "Задачи",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    androidx.compose.foundation.layout.Box {
                        TextButton(onClick = { memberMenu = true }) {
                            if (member != null) {
                                MemberAvatar(member!!, size = 24.dp)
                                Spacer(Modifier.width(6.dp))
                                Text(member!!.name)
                            } else {
                                Icon(Icons.Default.Person, contentDescription = null)
                                Text("Я")
                            }
                        }
                        DropdownMenu(expanded = memberMenu, onDismissRequest = { memberMenu = false }) {
                            adults.forEach { adult ->
                                DropdownMenuItem(
                                    text = { Text(adult.name) },
                                    onClick = {
                                        vm.selectMember(adult.id)
                                        memberMenu = false
                                    },
                                )
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TaskFilter.entries.forEach { item ->
                        FilterChip(
                            colors = familyFilterChipColors(),
                            selected = filter == item,
                            onClick = { filter = item },
                            label = { Text(item.label) },
                        )
                    }
                }
            }

            if (filtered.isEmpty()) {
                item { EmptyHint(if (filter == TaskFilter.ARCHIVE) "Архив пуст" else "Задач нет") }
            } else {
                items(filtered, key = { it.task.id }) { item ->
                    TaskRow(
                        item = item,
                        onClick = {
                            editorTask = item
                            editorOpen = true
                        },
                        onToggle = { done -> vm.setTaskDone(item.task.id, done) },
                        compact = true,
                    )
                }
            }
            item { Spacer(Modifier.height(72.dp)) }
        }
        }
    }

    if (editorOpen) {
        TaskEditorDialog(
            initial = editorTask,
            adults = adults,
            defaultAssignee = member?.id,
            onDismiss = { editorOpen = false },
            onSave = { task, assigneeIds ->
                vm.saveTask(task, assigneeIds)
                editorOpen = false
            },
            onDelete = { id ->
                vm.deleteTask(id)
                editorOpen = false
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskEditorDialog(
    initial: TaskWithAssignees?,
    adults: List<MemberEntity>,
    defaultAssignee: String?,
    onDismiss: () -> Unit,
    onSave: (TaskEntity, List<String>) -> Unit,
    onDelete: (String) -> Unit,
) {
    val task = initial?.task
    var title by remember(initial) { mutableStateOf(task?.title.orEmpty()) }
    var description by remember(initial) { mutableStateOf(task?.description.orEmpty()) }
    var hasDue by remember(initial) { mutableStateOf(task?.dueDateEpochDay != null) }
    var dueDate by remember(initial) {
        mutableStateOf(
            task?.dueDateEpochDay?.let { LocalDate.ofEpochDay(it) } ?: LocalDate.now(),
        )
    }
    var dueTime by remember(initial) {
        mutableStateOf(task?.dueTimeMinutes?.let { LocalTime.of(it / 60, it % 60) })
    }
    var priority by remember(initial) { mutableStateOf(task?.priority ?: "normal") }
    var repeatType by remember(initial) {
        mutableStateOf(
            when {
                (task?.repeatMonthlyDay ?: 0) > 0 -> "monthly"
                (task?.repeatWeekdays ?: 0) != 0 -> "weekly"
                else -> "none"
            },
        )
    }
    var weekdays by remember(initial) {
        mutableStateOf(maskToWeekdays(task?.repeatWeekdays ?: 0))
    }
    var monthlyDay by remember(initial) {
        mutableIntStateOf((task?.repeatMonthlyDay ?: 0).takeIf { it > 0 } ?: dueDate.dayOfMonth)
    }
    val assigneeIds = remember(initial, defaultAssignee) {
        mutableStateOf(
            initial?.assignees?.map { it.id }?.toSet()
                ?: setOfNotNull(defaultAssignee ?: adults.firstOrNull()?.id),
        )
    }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    // Новая задача: курсор сразу в «Что сделать», клавиатура уже открыта.
    val titleFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        if (initial == null) {
            titleFocus.requestFocus()
            keyboard?.show()
        }
    }

    // Полноэкранно, как редактор события: клавиатура не перекрывает поля,
    // «Сохранить» закреплено снизу (IMP-23, инбокс 04.12).
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (initial == null) "Новая задача" else "Задача",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onDismiss) { Text("Отмена") }
                }
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                item {
                    FamilyTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Что сделать") },
                        modifier = Modifier.fillMaxWidth().focusRequester(titleFocus),
                        singleLine = true,
                    )
                }
                item {
                    FamilyTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text("Описание") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                    )
                }
                item {
                    Text("Исполнители", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        adults.forEach { adult ->
                            FilterChip(
                            colors = familyFilterChipColors(),
                                selected = adult.id in assigneeIds.value,
                                onClick = {
                                    assigneeIds.value = if (adult.id in assigneeIds.value) {
                                        assigneeIds.value - adult.id
                                    } else {
                                        assigneeIds.value + adult.id
                                    }
                                },
                                label = { Text(adult.name) },
                                leadingIcon = { MemberAvatar(adult, size = 20.dp) },
                            )
                        }
                    }
                }
                // Срок — тоглом, как «Весь день» в событии: не чип, который меняет подпись.
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Срок", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                if (hasDue) "С датой" else "Без срока",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        FamilySwitch(
                            checked = hasDue,
                            onCheckedChange = { on ->
                                hasDue = on
                                // Без срока не бывает повтора: правило требует дату.
                                if (!on) repeatType = "none"
                            },
                        )
                    }
                }
                if (hasDue) {
                    // Как в событии: поля «Дата» и «Время» + быстрые часы.
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ScheduleField(
                                label = "Дата",
                                value = dueDate.relativeDayLabel(),
                                enabled = true,
                                modifier = Modifier.weight(1f),
                                onClick = { showDatePicker = true },
                            )
                            ScheduleField(
                                label = "Время",
                                value = dueTime?.format(timeFormatter) ?: "Не задано",
                                enabled = true,
                                modifier = Modifier.weight(1f),
                                onClick = { showTimePicker = true },
                            )
                        }
                    }
                    item {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf(9, 10, 12, 15, 18, 20).forEach { presetHour ->
                                FilterChip(
                                    colors = familyFilterChipColors(),
                                    selected = dueTime == LocalTime.of(presetHour, 0),
                                    onClick = { dueTime = LocalTime.of(presetHour, 0) },
                                    label = { Text("%02d:00".format(presetHour)) },
                                )
                            }
                            // Для задачи время необязательно — в отличие от события.
                            FilterChip(
                                colors = familyFilterChipColors(),
                                selected = dueTime == null,
                                onClick = { dueTime = null },
                                label = { Text("Без времени") },
                            )
                        }
                    }
                }
                item {
                    Text("Повтор", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(
                            "none" to "Нет",
                            "weekly" to "Еженедельно",
                            "monthly" to "Ежемесячно",
                        ).forEach { (value, label) ->
                            FilterChip(
                                colors = familyFilterChipColors(),
                                selected = repeatType == value,
                                onClick = {
                                    repeatType = value
                                    if (value != "none") hasDue = true
                                    if (value == "weekly" && weekdays.isEmpty()) {
                                        weekdays = setOf(dueDate.dayOfWeek.value)
                                    }
                                    if (value == "monthly") monthlyDay = dueDate.dayOfMonth
                                },
                                label = { Text(label) },
                            )
                        }
                    }
                }
                if (repeatType == "weekly") {
                    item {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")
                                .forEachIndexed { index, label ->
                                    val day = index + 1
                                    FilterChip(
                                        colors = familyFilterChipColors(),
                                        selected = day in weekdays,
                                        onClick = {
                                            weekdays = if (day in weekdays) {
                                                weekdays - day
                                            } else {
                                                weekdays + day
                                            }
                                        },
                                        label = { Text(label) },
                                    )
                                }
                        }
                    }
                }
                if (repeatType == "monthly") {
                    item {
                        FamilyTextField(
                            value = monthlyDay.toString(),
                            onValueChange = { value ->
                                val parsed = value.filter { it.isDigit() }.take(2).toIntOrNull()
                                if (parsed != null) monthlyDay = parsed.coerceIn(1, 31)
                            },
                            label = { Text("День месяца") },
                            modifier = Modifier.width(160.dp),
                            singleLine = true,
                        )
                    }
                }
                if (repeatType != "none") {
                    item {
                        Text(
                            "Вхождения создаются на 6 месяцев вперёд",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                item {
                    Text("Приоритет", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("low" to "Низкий", "normal" to "Обычный", "high" to "Высокий").forEach { (value, label) ->
                            FilterChip(
                            colors = familyFilterChipColors(),
                                selected = priority == value,
                                onClick = { priority = value },
                                label = { Text(label) },
                            )
                        }
                    }
                }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (initial != null) {
                        TextButton(onClick = { confirmDelete = true }) {
                            Text("Удалить", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Button(
                        enabled = title.isNotBlank(),
                        onClick = {
                            onSave(
                                TaskEntity(
                                    id = task?.id ?: UUID.randomUUID().toString(),
                                    title = title.trim(),
                                    description = description.trim(),
                                    dueDateEpochDay = if (hasDue) dueDate.toEpochDay() else null,
                                    dueTimeMinutes = if (hasDue && dueTime != null) {
                                        dueTime!!.hour * 60 + dueTime!!.minute
                                    } else {
                                        null
                                    },
                                    priority = priority,
                                    status = task?.status ?: "open",
                                    seriesId = task?.seriesId,
                                    repeatWeekdays = if (repeatType == "weekly") {
                                        weekdaysToMask(weekdays)
                                    } else {
                                        0
                                    },
                                    repeatMonthlyDay = if (repeatType == "monthly") monthlyDay else 0,
                                    repeatUntilEpochDay = if (repeatType != "none") {
                                        dueDate.plusMonths(6).toEpochDay()
                                    } else {
                                        null
                                    },
                                    revision = task?.revision ?: 0,
                                    createdAt = task?.createdAt ?: System.currentTimeMillis(),
                                    updatedAt = System.currentTimeMillis(),
                                ),
                                assigneeIds.value.toList(),
                            )
                        },
                    ) {
                        Text("Сохранить")
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = dueDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let {
                        dueDate = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
                    }
                    showDatePicker = false
                }) { Text("Ок") }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Отмена") } },
        ) {
            DatePicker(state = state)
        }
    }

    if (showTimePicker) {
        FamilyTimePickerDialog(
            initialHour = dueTime?.hour ?: 12,
            initialMinute = dueTime?.minute ?: 0,
            onDismiss = { showTimePicker = false },
            onConfirm = { h, m ->
                dueTime = LocalTime.of(h, m)
                showTimePicker = false
            },
        )
    }

    if (confirmDelete && task != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Удалить задачу?") },
            text = { Text("«${task.title}» будет удалена.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete(task.id) }) { Text("Удалить") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Отмена") } },
        )
    }
}


private fun maskToWeekdays(mask: Int): Set<Int> =
    (1..7).filter { mask and (1 shl (it - 1)) != 0 }.toSet()

private fun weekdaysToMask(days: Set<Int>): Int =
    days.sumOf { 1 shl (it - 1) }
