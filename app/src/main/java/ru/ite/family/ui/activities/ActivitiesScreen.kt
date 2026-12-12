package ru.ite.family.ui.activities

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.ZoneId
import java.util.UUID
import ru.ite.family.util.weekdaysToMask
import ru.ite.family.util.ALL_WEEKDAYS
import ru.ite.family.util.maskToWeekdays
import ru.ite.family.ui.components.RepeatPicker
import ru.ite.family.data.local.CategoryEntity
import ru.ite.family.data.local.EventAttachmentEntity
import ru.ite.family.data.local.EventEntity
import ru.ite.family.data.local.EventStatus
import ru.ite.family.data.local.eventStatus
import ru.ite.family.data.local.EventWithParticipants
import ru.ite.family.data.local.MemberEntity
import kotlinx.coroutines.launch
import ru.ite.family.ui.FamilyViewModel
import ru.ite.family.ui.components.FamilyTimePickerDialog
import ru.ite.family.ui.components.FamilySnackbarHost
import ru.ite.family.ui.components.FamilyTextField
import ru.ite.family.ui.components.ScheduleField
import ru.ite.family.ui.components.familyFilterChipColors
import ru.ite.family.ui.components.CategoryIcon
import ru.ite.family.ui.components.DurationWheelDialog
import ru.ite.family.ui.components.ConfirmDialog
import ru.ite.family.ui.components.EmptyHint
import ru.ite.family.ui.components.openFile
import ru.ite.family.ui.components.SwipeEventRow
import ru.ite.family.ui.components.SyncRefreshBox
import ru.ite.family.ui.components.ZoomableImageDialog
import ru.ite.family.ui.components.FamilySwitch
import ru.ite.family.ui.components.MemberAvatar
import ru.ite.family.ui.components.SectionHeader
import ru.ite.family.util.asTimeLabel
import ru.ite.family.util.durationLabel
import ru.ite.family.util.dayMonth
import ru.ite.family.util.dayMonthYear
import ru.ite.family.util.fullRelativeLabel
import ru.ite.family.util.monthGrid
import ru.ite.family.util.monthYearFormatter
import ru.ite.family.util.openAddressInMaps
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
    val attachments by vm.allAttachments.collectAsState()
    val context = LocalContext.current
    val attachmentsByEvent = remember(attachments) { attachments.groupBy { it.eventId } }

    val categoryById = remember(categories) { categories.associateBy { it.id } }
    // Для каждого дня — цвет точки на каждое событие; часть может быть уже «Состоялось».
    val eventDots = remember(events) {
        events.filter { it.event.eventStatus != EventStatus.CANCELLED }
            .groupBy { it.event.startsAt.toLocalDate() }
            .mapValues { (_, dayEvents) ->
                dayEvents.sortedBy { it.event.startsAt }
                    .map { it.event.eventStatus == EventStatus.DONE }
            }
    }
    // Тяжёлые выборки — не в DSL LazyColumn: иначе пересчитываются на каждую
    // рекомпозицию (меню, плашка, свайп) и на каждый день недели.
    val selectedEvents = remember(events, selectedDate) {
        events.filter { it.event.startsAt.toLocalDate() == selectedDate }
            .sortedBy { it.event.startsAt }
    }
    val today = LocalDate.now()
    val weekDays = remember(today) { (0L..6L).map { today.plusDays(it) } }
    val weekItems = remember(weekEvents) { weekEvents.sortedBy { it.event.startsAt } }
    val weekByDay = remember(weekItems) {
        weekItems.groupBy { it.event.startsAt.toLocalDate() }
    }
    val monthByDay = remember(events) {
        events.groupBy { it.event.startsAt.toLocalDate() }.toSortedMap()
    }

    var searchOpen by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    // Лупа сразу ставит курсор в поле и открывает клавиатуру.
    val searchFocus = remember { FocusRequester() }
    val searchKeyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(searchOpen) {
        if (searchOpen) {
            searchFocus.requestFocus()
            searchKeyboard?.show()
        }
    }
    val allEvents by vm.allEvents.collectAsState()
    // Поиск по всей базе: сначала будущее от сегодня, прошедшее — ниже.
    val searchResults = remember(query, allEvents) {
        val text = query.trim().lowercase()
        if (text.isEmpty()) {
            emptyList()
        } else {
            val now = System.currentTimeMillis()
            allEvents
                .filter { item ->
                    listOf(
                        item.event.title,
                        item.event.note,
                        item.event.placeName,
                        item.event.address,
                    ).any { it.lowercase().contains(text) }
                }
                .sortedWith(
                    compareBy(
                        { it.event.startsAt < now },
                        { if (it.event.startsAt >= now) it.event.startsAt else -it.event.startsAt },
                    ),
                )
        }
    }

    var editorOpen by remember { mutableStateOf(false) }
    var editorEvent by remember { mutableStateOf<EventWithParticipants?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // Свайп случайный: показываем «Отменить» и возвращаем прежний статус.
    val changeStatus: (EventWithParticipants, String) -> Unit = { item, status ->
        val previous = item.event.status
        if (previous != status) {
            vm.setEventStatus(item.event.id, status)
            scope.launch {
                val result = snackbarHostState.showSnackbar(
                    message = if (status == EventStatus.DONE.value) {
                        "Отмечено «Состоялось»"
                    } else {
                        "Отменено"
                    },
                    actionLabel = "Отменить",
                    duration = SnackbarDuration.Long,
                )
                if (result == SnackbarResult.ActionPerformed) {
                    vm.setEventStatus(item.event.id, previous)
                }
            }
        }
    }
    var view by remember {
        mutableStateOf(
            vm.activitiesView()
                ?.let { name -> ActivitiesView.entries.firstOrNull { it.name == name } }
                ?: ActivitiesView.DAY,
        )
    }
    val setView: (ActivitiesView) -> Unit = { next ->
        view = next
        vm.setActivitiesView(next.name)
    }

    LaunchedEffect(startCreate) {
        if (startCreate) {
            editorEvent = null
            editorOpen = true
            onCreateHandled()
        }
    }

    Scaffold(
        snackbarHost = { FamilySnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (!searchOpen) {
                FloatingActionButton(onClick = {
                    editorEvent = null
                    editorOpen = true
                }) {
                    Icon(Icons.Default.Add, contentDescription = "Новое событие")
                }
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
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (searchOpen) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(searchFocus),
                            singleLine = true,
                            placeholder = { Text("Поиск событий") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            trailingIcon = {
                                IconButton(onClick = {
                                    query = ""
                                    searchOpen = false
                                }) {
                                    Icon(Icons.Default.Close, contentDescription = "Закрыть поиск")
                                }
                            },
                        )
                    } else {
                        Text(
                            "Активности",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = { searchOpen = true }) {
                            Icon(Icons.Default.Search, contentDescription = "Поиск")
                        }
                    }
                }
            }

            if (searchOpen) {
                if (searchResults.isEmpty()) {
                    item {
                        EmptyHint(
                            if (query.isBlank()) {
                                "Введите название события"
                            } else {
                                "Ничего не найдено"
                            },
                        )
                    }
                } else {
                    items(searchResults, key = { "search-${it.event.id}" }) { item ->
                        SwipeEventRow(
                            item = item,
                            category = categoryById[item.event.categoryId],
                            attachments = attachmentsByEvent[item.event.id].orEmpty(),
                            showDate = true,
                            onStatus = { status -> changeStatus(item, status) },
                            onOpenAttachment = { attachment ->
                                vm.downloadAttachment(attachment.id) { file ->
                                    openFile(context, file, attachment.contentType)
                                }
                            },
                            onOpen = {
                                editorEvent = item
                                editorOpen = true
                            },
                        )
                    }
                }
            } else {
            item { MonthHeader(month, onPrev = vm::previousMonth, onNext = vm::nextMonth) }

            item { WeekdayHeader() }

            item {
                MonthGrid(
                    month = month,
                    selected = selectedDate,
                    today = today,
                    eventDots = eventDots,
                    onSelect = { date ->
                        vm.selectDate(date)
                        setView(ActivitiesView.DAY)
                        if (YearMonth.from(date) != month) vm.goToMonth(YearMonth.from(date))
                    },
                )
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        colors = familyFilterChipColors(),
                        selected = view == ActivitiesView.DAY && selectedDate == today,
                        onClick = {
                            setView(ActivitiesView.DAY)
                            vm.selectDate(today)
                            if (YearMonth.from(today) != month) vm.goToMonth(YearMonth.from(today))
                        },
                        label = { Text("Сегодня") },
                    )
                    FilterChip(
                        colors = familyFilterChipColors(),
                        selected = view == ActivitiesView.WEEK,
                        onClick = { setView(ActivitiesView.WEEK) },
                        label = { Text("Неделя") },
                    )
                    FilterChip(
                        colors = familyFilterChipColors(),
                        selected = view == ActivitiesView.MONTH,
                        onClick = { setView(ActivitiesView.MONTH) },
                        label = { Text("Месяц") },
                    )
                }
            }

            when (view) {
                ActivitiesView.WEEK -> {
                    if (weekItems.isEmpty()) {
                        item { EmptyHint("На этой неделе ничего нет") }
                    } else {
                        weekDays.forEach { date ->
                            val dayEvents = weekByDay[date].orEmpty()
                            if (dayEvents.isNotEmpty()) {
                                item {
                                    Spacer(Modifier.height(8.dp))
                                    SectionHeader(
                                        dayHeader(date, today),
                                        titleStyle = MaterialTheme.typography.titleLarge,
                                    )
                                }
                                items(dayEvents, key = { it.event.id }) { item ->
                                    SwipeEventRow(
                                        item = item,
                                        category = categoryById[item.event.categoryId],
                                        attachments = attachmentsByEvent[item.event.id].orEmpty(),
                                        onStatus = { status -> changeStatus(item, status) },
                                        onOpenAttachment = { attachment ->
                                            vm.downloadAttachment(attachment.id) { file ->
                                                openFile(context, file, attachment.contentType)
                                            }
                                        },
                                        onOpen = {
                                            editorEvent = item
                                            editorOpen = true
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
                ActivitiesView.MONTH -> {
                    if (monthByDay.isEmpty()) {
                        item { EmptyHint("В этом месяце ничего нет") }
                    } else {
                        monthByDay.forEach { (date, dayEvents) ->
                            item {
                                Spacer(Modifier.height(8.dp))
                                SectionHeader(
                                    dayHeader(date, today),
                                    titleStyle = MaterialTheme.typography.titleLarge,
                                )
                            }
                            items(dayEvents.sortedBy { it.event.startsAt }, key = { it.event.id }) { item ->
                                SwipeEventRow(
                                    item = item,
                                    category = categoryById[item.event.categoryId],
                                attachments = attachmentsByEvent[item.event.id].orEmpty(),
                                onStatus = { status -> changeStatus(item, status) },
                                onOpenAttachment = { attachment ->
                                    vm.downloadAttachment(attachment.id) { file ->
                                        openFile(context, file, attachment.contentType)
                                    }
                                },
                                    onOpen = {
                                        editorEvent = item
                                        editorOpen = true
                                    },
                                )
                            }
                        }
                    }
                }
                ActivitiesView.DAY -> {
                    item {
                        Spacer(Modifier.height(8.dp))
                        SectionHeader(
                            selectedDate.fullRelativeLabel(),
                            titleStyle = MaterialTheme.typography.titleLarge,
                        )
                    }

                    if (selectedEvents.isEmpty()) {
                        item { EmptyHint("На этот день ничего нет") }
                    } else {
                        items(selectedEvents, key = { it.event.id }) { item ->
                            SwipeEventRow(
                                item = item,
                                category = categoryById[item.event.categoryId],
                                attachments = attachmentsByEvent[item.event.id].orEmpty(),
                                onStatus = { status -> changeStatus(item, status) },
                                onOpenAttachment = { attachment ->
                                    vm.downloadAttachment(attachment.id) { file ->
                                        openFile(context, file, attachment.contentType)
                                    }
                                },
                                onOpen = {
                                    editorEvent = item
                                    editorOpen = true
                                },
                            )
                        }
                    }
                }
            }
            }
            item { Spacer(Modifier.height(72.dp)) }
        }
        }
    }

    if (editorOpen) {
        val seriesHint = remember(editorEvent, events) {
            editorEvent?.let { detectSeriesHint(it.event, events.map { item -> item.event }) }
        }
        EventEditorDialog(
            vm = vm,
            initial = editorEvent,
            defaultDate = selectedDate,
            categories = categories,
            members = members.orEmpty(),
            seriesHint = seriesHint,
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
    today: LocalDate,
    eventDots: Map<LocalDate, List<Boolean>>,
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
                            .height(40.dp)
                            .padding(horizontal = 2.dp, vertical = 1.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (date != null) {
                            val isSelected = date == selected
                            val isToday = date == today
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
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
                                            date == today -> MaterialTheme.colorScheme.primary
                                            date.dayOfWeek.value >= 6 -> MaterialTheme.colorScheme.error
                                            else -> MaterialTheme.colorScheme.onSurface
                                        },
                                    )
                                }
                            }
                            val dots = eventDots[date].orEmpty()
                            if (dots.isNotEmpty()) {
                                // Несколько событий в день — несколько точек; «Состоялось» — своя.
                                Row(
                                    modifier = Modifier.padding(top = 23.dp),
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    dots.take(4).forEach { isDone ->
                                        Box(
                                            modifier = Modifier
                                                .size(4.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    when {
                                                        isSelected -> MaterialTheme.colorScheme.onPrimary
                                                        isDone -> MaterialTheme.colorScheme.secondary
                                                        else -> MaterialTheme.colorScheme.primary
                                                    },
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
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EventEditorDialog(
    vm: FamilyViewModel,
    initial: EventWithParticipants?,
    defaultDate: LocalDate,
    categories: List<CategoryEntity>,
    members: List<MemberEntity>,
    seriesHint: Set<Int>?,
    onDismiss: () -> Unit,
    onSave: (EventEntity, List<String>) -> Unit,
    onDelete: (String) -> Unit,
    onSetStatus: (String, String) -> Unit,
) {
    val event = initial?.event
    val draftEventId = remember(initial) { event?.id ?: UUID.randomUUID().toString() }
    val context = LocalContext.current
    var previewImage by remember { mutableStateOf<File?>(null) }
    var attachmentToDelete by remember { mutableStateOf<EventAttachmentEntity?>(null) }
    val attachmentsFlow = remember(draftEventId) { vm.attachmentsFor(draftEventId) }
    val attachments by attachmentsFlow.collectAsState(initial = emptyList())
    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            vm.attachFile(draftEventId, uri)
        }
    }
    val locked = event?.eventStatus == EventStatus.DONE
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
    var reminderEnabled by remember(initial) {
        mutableStateOf(event?.reminderEnabled ?: true)
    }
    // null — прежнее поведение: за сутки для события со временем, 09:00 для «весь день».
    var reminderMinutes by remember(initial) {
        mutableStateOf(event?.reminderMinutesBefore)
    }
    var repeatType by remember(initial, seriesHint) {
        mutableStateOf(
            when {
                (event?.repeatMonthlyDay ?: 0) > 0 -> "monthly"
                // Ежедневно — это еженедельно по всем семи дням (маска 0b1111111).
                (event?.repeatWeekdays ?: 0) == ALL_WEEKDAYS -> "daily"
                (event?.repeatWeekdays ?: 0) != 0 -> "weekly"
                seriesHint != null -> "weekly"
                else -> "none"
            },
        )
    }
    var weekdays by remember(initial, seriesHint) {
        val mask = maskToWeekdays(event?.repeatWeekdays ?: 0)
        mutableStateOf(if (mask.isNotEmpty()) mask else seriesHint ?: emptySet())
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
    var showTimePicker by remember { mutableStateOf(false) }
    var showDurationPicker by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var showSeriesChoice by remember { mutableStateOf(false) }
    // Новое событие: курсор сразу в «Название», клавиатура открыта.
    val titleFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        if (event == null && !locked) {
            titleFocus.requestFocus()
            keyboard?.show()
        }
    }

    fun buildEvent(detachFromSeries: Boolean): EventEntity {
        val start = if (allDay) {
            date.startOfDayMillis()
        } else {
            date.atTime(hour, minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }
        return EventEntity(
            id = draftEventId,
            categoryId = categoryId!!,
            title = title.trim(),
            placeName = place.trim(),
            address = address.trim(),
            startsAt = start,
            durationMin = duration.toIntOrNull() ?: 60,
            allDay = allDay,
            note = note.trim(),
            status = event?.status ?: EventStatus.PLANNED.value,
            seriesId = if (detachFromSeries) null else event?.seriesId,
            repeatWeekdays = if (!detachFromSeries) {
                when (repeatType) {
                    "daily" -> ALL_WEEKDAYS
                    "weekly" -> weekdaysToMask(weekdays)
                    else -> 0
                }
            } else {
                0
            },
            repeatMonthlyDay = if (!detachFromSeries && repeatType == "monthly") monthlyDay else 0,
            repeatUntilEpochDay = if (!detachFromSeries && repeatType != "none") {
                date.plusMonths(6).toEpochDay()
            } else {
                null
            },
            reminderEnabled = reminderEnabled,
            reminderMinutesBefore = reminderMinutes,
            revision = event?.revision ?: 0,
            createdAt = event?.createdAt ?: System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis(),
        )
    }

    val isSeries = event != null &&
        repeatType != "none" &&
        (event.seriesId != null || event.repeatWeekdays != 0 ||
            event.repeatMonthlyDay > 0 || seriesHint != null)

    // Флаг «уже сохранено» — в ref: onDispose читает актуальное значение,
    // иначе при повороте после сохранения удалил бы вложения нового события.
    val savedRef = remember { mutableStateOf(false) }
    val save: (EventEntity, List<String>) -> Unit = { entity, ids ->
        savedRef.value = true
        onSave(entity, ids)
    }
    val closeEditor: () -> Unit = {
        if (event == null) vm.discardDraftAttachments(draftEventId)
        onDismiss()
    }
    // Диалог исчез без явного «Отмена» (поворот экрана, уход с вкладки):
    // вложения черновика иначе остаются в БД и в files.
    DisposableEffect(draftEventId) {
        onDispose {
            if (event == null && !savedRef.value) vm.discardDraftAttachments(draftEventId)
        }
    }

    Dialog(
        onDismissRequest = closeEditor,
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
                        if (event == null) "Новое событие" else "Событие",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = closeEditor) { Text("Отмена") }
                }
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                if (locked) {
                    item {
                        Text(
                            "Событие отмечено как состоявшееся — параметры заблокированы. " +
                                "Снимите отметку, чтобы изменить.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                item {
                    FamilyTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Название") },
                        enabled = !locked,
                        modifier = Modifier.fillMaxWidth().focusRequester(titleFocus),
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
                                enabled = !locked,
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
                                enabled = !locked,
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
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ScheduleField(
                            label = "Дата",
                            value = date.relativeDayLabel(),
                            enabled = !locked,
                            modifier = Modifier.weight(1f),
                            onClick = { showDatePicker = true },
                        )
                        if (!allDay) {
                            ScheduleField(
                                label = "Время",
                                value = LocalTime.of(hour, minute)
                                    .format(ru.ite.family.util.timeFormatter),
                                enabled = !locked,
                                modifier = Modifier.weight(1f),
                                onClick = { showTimePicker = true },
                            )
                        }
                    }
                }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Весь день", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                if (allDay) "Время не указывается" else "Без конкретного времени",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        FamilySwitch(
                            checked = allDay,
                            onCheckedChange = { allDay = it },
                            enabled = !locked,
                        )
                    }
                }
                if (!allDay) {
                    item {
                        Text("Длительность", style = MaterialTheme.typography.labelLarge)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            // «Другое» — первым: туда идут, когда пресета не хватает.
                            FilterChip(
                                colors = familyFilterChipColors(),
                                selected = customDuration,
                                enabled = !locked,
                                onClick = { showDurationPicker = true },
                                label = {
                                    Text(
                                        if (customDuration) {
                                            duration.toIntOrNull()
                                                ?.takeIf { it > 0 }
                                                ?.durationLabel()
                                                ?: "Другое"
                                        } else {
                                            "Другое"
                                        },
                                    )
                                },
                            )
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
                                    enabled = !locked,
                                    onClick = {
                                        duration = minutes.toString()
                                        customDuration = false
                                    },
                                    label = { Text(label) },
                                )
                            }
                        }
                    }

                }
                item {
                    RepeatPicker(
                        repeatType = repeatType,
                        onRepeatType = { repeatType = it },
                        weekdays = weekdays,
                        onWeekdays = { weekdays = it },
                        monthlyDay = monthlyDay,
                        onMonthlyDay = { monthlyDay = it },
                        seedWeekday = date.dayOfWeek.value,
                        seedMonthDay = date.dayOfMonth,
                        enabled = !locked,
                        includeDaily = true,
                        hint = if (
                            seriesHint != null && event != null &&
                            event.seriesId == null && event.repeatWeekdays == 0 &&
                            event.repeatMonthlyDay == 0
                        ) {
                            "Похоже, это событие из серии — проверьте дни повтора."
                        } else {
                            null
                        },
                    )
                }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Напомнить", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                reminderSummary(allDay, reminderMinutes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        FamilySwitch(
                            checked = reminderEnabled,
                            onCheckedChange = { reminderEnabled = it },
                            enabled = !locked,
                        )
                    }
                    if (reminderEnabled) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            reminderOptions(allDay).forEach { (value, label) ->
                                // Для тайм-события «по умолчанию» — это те же 24 часа,
                                // поэтому подсвечиваем «1 день», хотя хранится null.
                                val selected = if (value == null) {
                                    reminderMinutes == null && allDay
                                } else {
                                    reminderMinutes == value ||
                                        (value == 1440 && reminderMinutes == null && !allDay)
                                }
                                FilterChip(
                                    colors = familyFilterChipColors(),
                                    selected = selected,
                                    enabled = !locked,
                                    onClick = { reminderMinutes = value },
                                    label = { Text(label) },
                                )
                            }
                        }
                    }
                }
                item {
                    FamilyTextField(
                        value = place,
                        onValueChange = { place = it },
                        label = { Text("Место") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        enabled = !locked,
                    )
                }
                item {
                    FamilyTextField(
                        value = address,
                        onValueChange = { address = it },
                        label = { Text("Адрес (откроется в навигаторе)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        enabled = !locked,
                    )
                    if (address.isNotBlank()) {
                        TextButton(
                            onClick = { openAddressInMaps(context, address) },
                            modifier = Modifier.padding(top = 2.dp),
                        ) {
                            Icon(Icons.Default.Place, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Открыть в навигаторе")
                        }
                    }
                }
                item {
                    FamilyTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("Заметка") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        enabled = !locked,
                    )
                }
                item {
                    Text("Вложения", style = MaterialTheme.typography.labelLarge)
                    if (attachments.isEmpty()) {
                        Text(
                            "Пока нет файлов",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    attachments.forEach { attachment ->
                        AttachmentRow(
                            attachment = attachment,
                            canDelete = !locked,
                            onDownload = {
                                vm.downloadAttachment(attachment.id) { }
                            },
                            onOpen = {
                                vm.downloadAttachment(attachment.id) { file ->
                                    if (attachment.contentType.startsWith("image/")) {
                                        previewImage = file
                                    } else {
                                        openFile(context, file, attachment.contentType)
                                    }
                                }
                            },
                            onDelete = { attachmentToDelete = attachment },
                        )
                    }
                    if (!locked) {
                        TextButton(
                            onClick = {
                                filePicker.launch(
                                    arrayOf("application/pdf", "image/jpeg", "image/png"),
                                )
                            },
                        ) {
                            Icon(Icons.Default.AttachFile, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Прикрепить файл")
                        }
                    }
                }
                if (event != null) {
                    item {
                        when (event.eventStatus) {
                            EventStatus.DONE -> Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "Состоялось",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                            }
                            EventStatus.CANCELLED -> Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "Отменено",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.error,
                                )
                                Spacer(Modifier.weight(1f))
                                TextButton(
                                    onClick = { onSetStatus(event.id, EventStatus.PLANNED.value) },
                                ) { Text("Запланировать") }
                            }
                            else -> Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(
                                    onClick = { onSetStatus(event.id, EventStatus.DONE.value) },
                                ) { Text("Состоялось") }
                                TextButton(
                                    onClick = { onSetStatus(event.id, EventStatus.CANCELLED.value) },
                                ) { Text("Отменить") }
                            }
                        }
                    }
                }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (event != null) {
                        TextButton(onClick = { confirmDelete = true }) {
                            Text("Удалить", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    if (locked && event != null) {
                        Button(onClick = { onSetStatus(event.id, EventStatus.PLANNED.value) }) {
                            Text("Снять отметку")
                        }
                    } else {
                        Button(
                            enabled = title.isNotBlank() && categoryId != null,
                            onClick = {
                                if (isSeries) {
                                    showSeriesChoice = true
                                } else {
                                    save(
                                        buildEvent(
                                            detachFromSeries = event != null && repeatType == "none",
                                        ),
                                        participantIds.value.toList(),
                                    )
                                }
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

    if (showTimePicker) {
        FamilyTimePickerDialog(
            initialHour = hour,
            initialMinute = minute,
            onDismiss = { showTimePicker = false },
            onConfirm = { h, m ->
                hour = h
                minute = m
                showTimePicker = false
            },
        )
    }

    if (showDurationPicker) {
        DurationWheelDialog(
            initialMinutes = duration.toIntOrNull() ?: 60,
            onDismiss = { showDurationPicker = false },
            onConfirm = { minutes ->
                duration = minutes.coerceAtLeast(5).toString()
                customDuration = true
                showDurationPicker = false
            },
        )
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

    previewImage?.let { file ->
        ImagePreviewDialog(file = file, onDismiss = { previewImage = null })
    }

    attachmentToDelete?.let { attachment ->
        ConfirmDialog(
            title = "Удалить вложение?",
            text = "«${attachment.filename}» будет удалено из события.",
            onConfirm = { vm.deleteAttachment(attachment.id) },
            onDismiss = { attachmentToDelete = null },
        )
    }

    if (showSeriesChoice && event != null) {
        AlertDialog(
            onDismissRequest = { showSeriesChoice = false },
            title = { Text("Изменить серию") },
            text = { Text("«${event.title}» повторяется. Что изменить?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSeriesChoice = false
                        save(
                            buildEvent(detachFromSeries = true),
                            participantIds.value.toList(),
                        )
                    },
                ) { Text("Только это") }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            showSeriesChoice = false
                            save(
                                buildEvent(detachFromSeries = false),
                                participantIds.value.toList(),
                            )
                        },
                    ) { Text("Всю серию") }
                    TextButton(onClick = { showSeriesChoice = false }) { Text("Отмена") }
                }
            },
        )
    }
}


/** Подпись под «Напомнить»: что произойдёт, если ничего не менять. */
private fun reminderSummary(allDay: Boolean, minutes: Int?): String = when {
    minutes != null -> "За " + when {
        minutes % 1440 == 0 -> "${minutes / 1440} дн."
        minutes % 60 == 0 -> "${minutes / 60} ч"
        else -> "$minutes мин"
    }
    allDay -> "В 09:00 дня события"
    else -> "За 24 часа до начала"
}

/** Варианты срока: для «весь день» якорь — 09:00, поэтому есть отдельный пункт. */
private fun reminderOptions(allDay: Boolean): List<Pair<Int?, String>> = if (allDay) {
    listOf(
        null to "09:00 дня",
        1440 to "За 1 день",
        2880 to "За 2 дня",
    )
} else {
    listOf(
        15 to "15 мин",
        30 to "30 мин",
        60 to "1 ч",
        120 to "2 ч",
        1440 to "1 день",
        2880 to "2 дня",
    )
}

private enum class ActivitiesView { DAY, WEEK, MONTH }

private fun dayHeader(date: LocalDate, today: LocalDate): String = when (date) {
    today -> "Сегодня, ${date.dayMonth()}"
    today.plusDays(1) -> "Завтра, ${date.dayMonth()}"
    else -> "${date.weekdayShort()}, ${date.dayMonth()}"
}

@Composable
private fun AttachmentRow(
    attachment: EventAttachmentEntity,
    canDelete: Boolean,
    onDownload: () -> Unit,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Default.AttachFile,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(attachment.filename, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
            Text(
                formatSize(attachment.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (attachment.localPath != null) {
                Text(
                    "доступно офлайн",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
        }
        if (attachment.localPath == null) {
            IconButton(onClick = onDownload) {
                Icon(
                    Icons.Default.Download,
                    contentDescription = "Скачать для офлайна",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
        if (canDelete) {
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = "Удалить вложение",
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun ImagePreviewDialog(file: File, onDismiss: () -> Unit) {
    val bitmap = remember(file.path) {
        BitmapFactory.decodeFile(file.path)?.asImageBitmap()
    }
    ZoomableImageDialog(bitmap = bitmap, contentDescription = "Билет", onDismiss = onDismiss)
}

private fun formatSize(bytes: Long): String =
    if (bytes >= 1024 * 1024) {
        "%.1f МБ".format(bytes / (1024.0 * 1024.0))
    } else {
        "${bytes / 1024} КБ"
    }

/** Старые вхождения могли потерять seriesId — узнаём серию по общим названию и времени. */
private fun detectSeriesHint(event: EventEntity, all: List<EventEntity>): Set<Int>? {
    if (event.seriesId != null || event.repeatWeekdays != 0 || event.repeatMonthlyDay > 0) {
        return null
    }
    val time = event.startsAt.toLocalDateTime().toLocalTime()
    val matches = all.filter { other ->
        other.id != event.id &&
            other.title == event.title &&
            other.allDay == event.allDay &&
            other.status != EventStatus.CANCELLED.value &&
            (event.allDay || other.startsAt.toLocalDateTime().toLocalTime() == time)
    }
    if (matches.size < 2) return null
    return (matches + event)
        .map { it.startsAt.toLocalDateTime().dayOfWeek.value }
        .toSet()
}

