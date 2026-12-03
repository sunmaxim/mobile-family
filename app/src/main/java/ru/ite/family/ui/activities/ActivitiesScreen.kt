package ru.ite.family.ui.activities

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.ZoneId
import java.util.UUID
import ru.ite.family.data.local.CategoryEntity
import ru.ite.family.data.local.EventEntity
import ru.ite.family.data.local.EventWithParticipants
import ru.ite.family.data.local.MemberEntity
import ru.ite.family.ui.FamilyViewModel
import ru.ite.family.ui.components.FamilyTextField
import ru.ite.family.ui.components.familyFilterChipColors
import ru.ite.family.ui.components.CategoryIcon
import ru.ite.family.ui.components.EmptyHint
import ru.ite.family.ui.components.EventRow
import ru.ite.family.ui.components.FamilySwitch
import ru.ite.family.ui.components.MemberAvatar
import ru.ite.family.ui.components.SectionHeader
import ru.ite.family.util.asTimeLabel
import ru.ite.family.util.dayMonth
import ru.ite.family.util.dayMonthYear
import ru.ite.family.util.fullRelativeLabel
import ru.ite.family.util.monthGrid
import ru.ite.family.util.monthYearFormatter
import ru.ite.family.util.relativeDayLabel
import ru.ite.family.util.startOfDayMillis
import ru.ite.family.util.toLocalDate
import ru.ite.family.util.toLocalDateTime
import ru.ite.family.util.weekdayShort

@Composable
fun ActivitiesScreen(
    vm: FamilyViewModel,
    startCreate: Boolean = false,
    onCreateHandled: () -> Unit = {},
) {
    val month by vm.month.collectAsState()
    val selectedDate by vm.selectedDate.collectAsState()
    val events by vm.monthEvents.collectAsState()
    val weekEvents by vm.weekEvents.collectAsState()
    val categories by vm.categories.collectAsState()
    val members by vm.members.collectAsState()

    val categoryById = remember(categories) { categories.associateBy { it.id } }
    val eventDates = remember(events) {
        events.filter { it.event.status != "cancelled" }
            .map { it.event.startsAt.toLocalDate() }
            .toSet()
    }
    val selectedEvents = events.filter { it.event.startsAt.toLocalDate() == selectedDate }
        .sortedBy { it.event.startsAt }
    val today = LocalDate.now()
    val weekDays = (0L..6L).map { today.plusDays(it) }

    var editorOpen by remember { mutableStateOf(false) }
    var editorEvent by remember { mutableStateOf<EventWithParticipants?>(null) }
    var weekView by remember { mutableStateOf(false) }

    LaunchedEffect(startCreate) {
        if (startCreate) {
            editorEvent = null
            editorOpen = true
            onCreateHandled()
        }
    }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = {
                editorEvent = null
                editorOpen = true
            }) {
                Icon(Icons.Default.Add, contentDescription = "Новое событие")
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item {
                Spacer(Modifier.height(8.dp))
                Text(
                    "Активности",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            item { MonthHeader(month, onPrev = vm::previousMonth, onNext = vm::nextMonth) }

            item { WeekdayHeader() }

            item {
                MonthGrid(
                    month = month,
                    selected = selectedDate,
                    eventDates = eventDates,
                    onSelect = { date ->
                        vm.selectDate(date)
                        weekView = false
                        if (YearMonth.from(date) != month) vm.goToMonth(YearMonth.from(date))
                    },
                )
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        colors = familyFilterChipColors(),
                        selected = !weekView && selectedDate == today,
                        onClick = {
                            weekView = false
                            vm.selectDate(today)
                            if (YearMonth.from(today) != month) vm.goToMonth(YearMonth.from(today))
                        },
                        label = { Text("Сегодня") },
                    )
                    FilterChip(
                        colors = familyFilterChipColors(),
                        selected = weekView,
                        onClick = { weekView = true },
                        label = { Text("Неделя") },
                    )
                }
            }

            if (weekView) {
                val weekItems = weekEvents.sortedBy { it.event.startsAt }
                if (weekItems.isEmpty()) {
                    item { EmptyHint("На этой неделе ничего нет") }
                } else {
                    weekDays.forEach { date ->
                        val dayEvents = weekItems.filter { it.event.startsAt.toLocalDate() == date }
                        if (dayEvents.isNotEmpty()) {
                            item {
                                Spacer(Modifier.height(8.dp))
                                SectionHeader(
                                    when (date) {
                                        today -> "Сегодня, ${date.dayMonth()}"
                                        today.plusDays(1) -> "Завтра, ${date.dayMonth()}"
                                        else -> "${date.weekdayShort()}, ${date.dayMonth()}"
                                    },
                                )
                            }
                            items(dayEvents, key = { it.event.id }) { item ->
                                EventRow(
                                    event = item.event,
                                    category = categoryById[item.event.categoryId],
                                    participants = item.participants,
                                    onClick = {
                                        editorEvent = item
                                        editorOpen = true
                                    },
                                )
                            }
                        }
                    }
                }
            } else {
                item {
                    Spacer(Modifier.height(8.dp))
                    SectionHeader(selectedDate.fullRelativeLabel())
                }

                if (selectedEvents.isEmpty()) {
                    item { EmptyHint("На этот день ничего нет") }
                } else {
                    items(selectedEvents, key = { it.event.id }) { item ->
                        EventRow(
                            event = item.event,
                            category = categoryById[item.event.categoryId],
                            participants = item.participants,
                            onClick = {
                                editorEvent = item
                                editorOpen = true
                            },
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(72.dp)) }
        }
    }

    if (editorOpen) {
        EventEditorDialog(
            initial = editorEvent,
            defaultDate = selectedDate,
            categories = categories,
            members = members.orEmpty(),
            onDismiss = { editorOpen = false },
            onSave = { event, participantIds ->
                vm.saveEvent(event, participantIds)
                editorOpen = false
            },
            onDelete = { id ->
                vm.deleteEvent(id)
                editorOpen = false
            },
            onSetStatus = { id, status ->
                vm.setEventStatus(id, status)
                editorOpen = false
            },
        )
    }
}

@Composable
private fun MonthHeader(month: YearMonth, onPrev: () -> Unit, onNext: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        IconButton(onClick = onPrev) { Icon(Icons.Default.ArrowBack, contentDescription = "Предыдущий месяц") }
        Text(
            month.format(monthYearFormatter).replaceFirstChar { it.uppercase() },
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        IconButton(onClick = onNext) { Icon(Icons.Default.ArrowForward, contentDescription = "Следующий месяц") }
    }
}

@Composable
private fun WeekdayHeader() {
    Row(Modifier.fillMaxWidth()) {
        listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс").forEach { day ->
            Text(
                text = day,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

@Composable
private fun MonthGrid(
    month: YearMonth,
    selected: LocalDate,
    eventDates: Set<LocalDate>,
    onSelect: (LocalDate) -> Unit,
) {
    val cells = remember(month) { monthGrid(month) }
    Column {
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { date ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .padding(2.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (date != null) {
                            val isSelected = date == selected
                            val isToday = date == LocalDate.now()
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .then(
                                        when {
                                            isSelected -> Modifier.background(MaterialTheme.colorScheme.primary)
                                            isToday -> Modifier.border(1.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                            else -> Modifier
                                        },
                                    )
                                    .clickable { onSelect(date) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = date.dayOfMonth.toString(),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = when {
                                            isSelected -> MaterialTheme.colorScheme.onPrimary
                                            date == LocalDate.now() -> MaterialTheme.colorScheme.primary
                                            date.dayOfWeek.value >= 6 -> MaterialTheme.colorScheme.error
                                            else -> MaterialTheme.colorScheme.onSurface
                                        },
                                    )
                                }
                            }
                            if (date in eventDates) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 26.dp)
                                        .size(4.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isSelected) MaterialTheme.colorScheme.onPrimary
                                            else MaterialTheme.colorScheme.primary,
                                        ),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EventEditorDialog(
    initial: EventWithParticipants?,
    defaultDate: LocalDate,
    categories: List<CategoryEntity>,
    members: List<MemberEntity>,
    onDismiss: () -> Unit,
    onSave: (EventEntity, List<String>) -> Unit,
    onDelete: (String) -> Unit,
    onSetStatus: (String, String) -> Unit,
) {
    val event = initial?.event
    val context = LocalContext.current
    val initialDateTime = event?.let { it.startsAt.toLocalDateTime() }
    val startDate = initialDateTime?.toLocalDate() ?: defaultDate
    val startTime = initialDateTime?.toLocalTime() ?: LocalTime.of(10, 0)

    var title by remember(initial) { mutableStateOf(event?.title.orEmpty()) }
    var categoryId by remember(initial, categories) {
        mutableStateOf(event?.categoryId ?: categories.firstOrNull()?.id)
    }
    var date by remember(initial) { mutableStateOf(startDate) }
    var hour by remember(initial) { mutableIntStateOf(startTime.hour) }
    var minute by remember(initial) { mutableIntStateOf(startTime.minute) }
    var duration by remember(initial) { mutableStateOf((event?.durationMin ?: 60).toString()) }
    var customDuration by remember(initial) {
        val minutes = event?.durationMin ?: 60
        mutableStateOf(minutes !in listOf(30, 60, 90, 120, 180))
    }
    var allDay by remember(initial) { mutableStateOf(event?.allDay ?: false) }
    var repeatType by remember(initial) {
        mutableStateOf(
            when {
                (event?.repeatMonthlyDay ?: 0) > 0 -> "monthly"
                (event?.repeatWeekdays ?: 0) != 0 -> "weekly"
                else -> "none"
            },
        )
    }
    var weekdays by remember(initial) {
        mutableStateOf(maskToWeekdays(event?.repeatWeekdays ?: 0))
    }
    var monthlyDay by remember(initial) {
        mutableIntStateOf((event?.repeatMonthlyDay ?: 0).takeIf { it > 0 } ?: startDate.dayOfMonth)
    }
    var place by remember(initial) { mutableStateOf(event?.placeName.orEmpty()) }
    var address by remember(initial) { mutableStateOf(event?.address.orEmpty()) }
    var note by remember(initial) { mutableStateOf(event?.note.orEmpty()) }
    val participantIds = remember(initial) {
        mutableStateOf(initial?.participants?.map { it.id }?.toSet() ?: emptySet())
    }
    var showDatePicker by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            shape = RoundedCornerShape(24.dp),
        ) {
            LazyColumn(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    Text(
                        if (event == null) "Новое событие" else "Событие",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                item {
                    FamilyTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Название") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                }
                item {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        categories.forEach { category ->
                            FilterChip(
                            colors = familyFilterChipColors(),
                                selected = categoryId == category.id,
                                onClick = { categoryId = category.id },
                                label = { Text(category.name) },
                                leadingIcon = {
                                    CategoryIcon(
                                        emoji = category.emoji,
                                        tint = Color(category.color.toInt()),
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                            )
                        }
                    }
                }
                item {
                    Text("Участники", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        members.forEach { member ->
                            FilterChip(
                                colors = familyFilterChipColors(),
                                selected = member.id in participantIds.value,
                                onClick = {
                                    participantIds.value = if (member.id in participantIds.value) {
                                        participantIds.value - member.id
                                    } else {
                                        participantIds.value + member.id
                                    }
                                },
                                label = { Text(member.name) },
                                leadingIcon = { MemberAvatar(member, size = 20.dp) },
                            )
                        }
                    }
                }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { showDatePicker = true }) {
                            Text("Дата: ${date.fullRelativeLabel()}")
                        }
                    }
                }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Весь день", modifier = Modifier.weight(1f))
                        FamilySwitch(checked = allDay, onCheckedChange = { allDay = it })
                    }
                }
                if (!allDay) {
                    item {
                        TextButton(onClick = {
                            android.app.TimePickerDialog(
                                context,
                                { _, h, m -> hour = h; minute = m },
                                hour,
                                minute,
                                true,
                            ).show()
                        }) {
                            Text("Время: ${LocalTime.of(hour, minute).format(ru.ite.family.util.timeFormatter)}")
                        }
                    }
                    item {
                        Text("Длительность", style = MaterialTheme.typography.labelLarge)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val presets = listOf(
                                30 to "30 мин",
                                60 to "1 ч",
                                90 to "1,5 ч",
                                120 to "2 ч",
                                180 to "3 ч",
                            )
                            presets.forEach { (minutes, label) ->
                                FilterChip(
                                    colors = familyFilterChipColors(),
                                    selected = !customDuration && duration.toIntOrNull() == minutes,
                                    onClick = {
                                        duration = minutes.toString()
                                        customDuration = false
                                    },
                                    label = { Text(label) },
                                )
                            }
                            FilterChip(
                                colors = familyFilterChipColors(),
                                selected = customDuration,
                                onClick = { customDuration = true },
                                label = { Text("Другое") },
                            )
                        }
                    }
                    if (customDuration) {
                        item {
                            FamilyTextField(
                                value = duration,
                                onValueChange = { value -> duration = value.filter { it.isDigit() }.take(4) },
                                label = { Text("Минут") },
                                modifier = Modifier.width(140.dp),
                                singleLine = true,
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
                                    if (value == "weekly" && weekdays.isEmpty()) {
                                        weekdays = setOf(date.dayOfWeek.value)
                                    }
                                    if (value == "monthly") monthlyDay = date.dayOfMonth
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
                    FamilyTextField(
                        value = place,
                        onValueChange = { place = it },
                        label = { Text("Место") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                }
                item {
                    FamilyTextField(
                        value = address,
                        onValueChange = { address = it },
                        label = { Text("Адрес (откроется в навигаторе)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                }
                item {
                    FamilyTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("Заметка") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                    )
                }
                if (event != null) {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { onSetStatus(event.id, "done") }) { Text("Состоялось") }
                            TextButton(onClick = { onSetStatus(event.id, "cancelled") }) { Text("Отменить") }
                            TextButton(onClick = { onSetStatus(event.id, "planned") }) { Text("Запланировать") }
                        }
                    }
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (event != null) {
                            TextButton(onClick = { confirmDelete = true }) {
                                Text("Удалить", color = MaterialTheme.colorScheme.error)
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = onDismiss) { Text("Отмена") }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            enabled = title.isNotBlank() && categoryId != null,
                            onClick = {
                                val start = if (allDay) {
                                    date.startOfDayMillis()
                                } else {
                                    date.atTime(hour, minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                                }
                                onSave(
                                    EventEntity(
                                        id = event?.id ?: UUID.randomUUID().toString(),
                                        categoryId = categoryId!!,
                                        title = title.trim(),
                                        placeName = place.trim(),
                                        address = address.trim(),
                                        startsAt = start,
                                        durationMin = duration.toIntOrNull() ?: 60,
                                        allDay = allDay,
                                        note = note.trim(),
                                        status = event?.status ?: "planned",
                                        seriesId = event?.seriesId,
                                        repeatWeekdays = if (repeatType == "weekly") {
                                            weekdaysToMask(weekdays)
                                        } else {
                                            0
                                        },
                                        repeatMonthlyDay = if (repeatType == "monthly") monthlyDay else 0,
                                        repeatUntilEpochDay = if (repeatType != "none") {
                                            date.plusMonths(6).toEpochDay()
                                        } else {
                                            null
                                        },
                                        createdAt = event?.createdAt ?: System.currentTimeMillis(),
                                        updatedAt = System.currentTimeMillis(),
                                    ),
                                    participantIds.value.toList(),
                                )
                            },
                        ) {
                            Text("Сохранить")
                        }
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let {
                        date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
                    }
                    showDatePicker = false
                }) { Text("Ок") }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Отмена") } },
        ) {
            DatePicker(state = state)
        }
    }

    if (confirmDelete && event != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Удалить событие?") },
            text = { Text("«${event.title}» будет удалено.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete(event.id) }) { Text("Удалить") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Отмена") } },
        )
    }
}


private fun maskToWeekdays(mask: Int): Set<Int> =
    (1..7).filter { mask and (1 shl (it - 1)) != 0 }.toSet()

private fun weekdaysToMask(days: Set<Int>): Int =
    days.sumOf { 1 shl (it - 1) }
