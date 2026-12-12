package ru.ite.family.ui.state

import android.app.Application
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.ite.family.AppContainer
import ru.ite.family.data.FamilyRepository
import ru.ite.family.data.local.EventAttachmentEntity
import ru.ite.family.data.local.EventEntity
import ru.ite.family.data.local.EventWithParticipants
import ru.ite.family.data.logs.ClientLogs
import ru.ite.family.data.sync.SyncManager
import ru.ite.family.reminders.ReminderScheduler
import ru.ite.family.util.endExclusiveMillis
import ru.ite.family.util.startMillis
import ru.ite.family.util.startOfDayMillis

/** Активности: месяц, выбранная дата, списки событий, вложения и напоминания. */
internal class CalendarController(
    repo: FamilyRepository,
    sync: SyncManager,
    scope: CoroutineScope,
    app: Application,
    logs: ClientLogs,
    onMessage: (String) -> Unit,
    requestSync: () -> Unit,
    private val container: AppContainer,
) : ControllerBase(repo, sync, scope, app, logs, onMessage, requestSync) {

    val month = MutableStateFlow(YearMonth.now())
    val selectedDate = MutableStateFlow(LocalDate.now())

    val monthEvents: StateFlow<List<EventWithParticipants>> = month
        .flatMapLatest { repo.eventsBetween(it.startMillis(), it.endExclusiveMillis()) }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Вложения всех событий — скрепка на карточках в списках. */
    val allAttachments: StateFlow<List<EventAttachmentEntity>> =
        repo.allAttachments.stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Все события — поиск в «Активностях» идёт по всей базе. */
    val allEvents: StateFlow<List<EventWithParticipants>> = repo.allEvents
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // «Ближайшие» считаются от текущего момента, а не от момента создания VM:
    // иначе прошедшее событие продолжает висеть до перезапуска процесса.
    val upcomingEvents: StateFlow<List<EventWithParticipants>> = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(60_000)
        }
    }
        .flatMapLatest { now ->
            val dayStart = java.time.Instant.ofEpochMilli(now)
                .atZone(java.time.ZoneId.systemDefault())
                .toLocalDate()
                .atStartOfDay(java.time.ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli()
            repo.upcomingEvents(now, dayStart, 8)
        }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** События на сегодня — для бейджа на нижней навигации. */
    val todayEvents: StateFlow<List<EventWithParticipants>> = run {
        val today = LocalDate.now()
        repo.eventsBetween(today.startOfDayMillis(), today.plusDays(1).startOfDayMillis())
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Ближайшие 7 дней — вид «Неделя» на экране активностей. */
    val weekEvents: StateFlow<List<EventWithParticipants>> = run {
        val today = LocalDate.now()
        repo.eventsBetween(today.startOfDayMillis(), today.plusDays(7).startOfDayMillis())
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun attachmentsFor(eventId: String): Flow<List<EventAttachmentEntity>> =
        repo.attachmentsFor(eventId)

    fun previousMonth() { month.value = month.value.minusMonths(1) }
    fun nextMonth() { month.value = month.value.plusMonths(1) }
    fun selectDate(date: LocalDate) { selectedDate.value = date }
    fun goToMonth(yearMonth: YearMonth) { month.value = yearMonth }

    fun activitiesView(): String? = container.activitiesView()
    fun setActivitiesView(name: String) = container.setActivitiesView(name)

    fun saveEvent(
        event: EventEntity,
        participantIds: List<String>,
    ) {
        scope.launch {
            if (event.repeatWeekdays != 0 || event.repeatMonthlyDay > 0) {
                repo.saveEventSeries(event, participantIds)
            } else {
                repo.saveEvent(event, participantIds)
            }
            refreshRemindersNow()
            requestSync()
        }
    }

    fun deleteEvent(id: String) {
        scope.launch {
            repo.deleteEvent(id)
            refreshRemindersNow()
        }
    }

    fun setEventStatus(id: String, status: String) {
        scope.launch {
            repo.setEventStatus(id, status)
            refreshRemindersNow()
            requestSync()
        }
    }

    /** Выдали разрешение на точные алярмы — пересобираем их без задержки. */
    fun rescheduleReminders() {
        scope.launch { refreshRemindersNow() }
    }

    internal suspend fun refreshRemindersNow() {
        ReminderScheduler.refresh(app, repo.upcomingForReminders())
    }

    fun attachFile(eventId: String, uri: android.net.Uri) {
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val resolver = app.contentResolver
                    val mime = resolver.getType(uri)?.lowercase().orEmpty()
                    val allowed = setOf("application/pdf", "image/jpeg", "image/jpg", "image/png")
                    if (mime !in allowed) error("Можно прикрепить PDF, JPG или PNG")
                    var displayName = "ticket"
                    var declaredSize = 0L
                    resolver.query(
                        uri,
                        arrayOf(
                            android.provider.OpenableColumns.DISPLAY_NAME,
                            android.provider.OpenableColumns.SIZE,
                        ),
                        null,
                        null,
                        null,
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val nameIndex =
                                cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                            val sizeIndex =
                                cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
                            if (nameIndex >= 0) displayName = cursor.getString(nameIndex) ?: displayName
                            if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                                declaredSize = cursor.getLong(sizeIndex)
                            }
                        }
                    }
                    val limit = 10L * 1024 * 1024
                    if (declaredSize > limit) error("Файл больше 10 МБ")
                    val id = java.util.UUID.randomUUID().toString()
                    val dir = File(app.filesDir, "attachments").apply { mkdirs() }
                    val file = File(dir, id)
                    resolver.openInputStream(uri)?.use { input ->
                        file.outputStream().use { output -> input.copyTo(output) }
                    } ?: error("Не удалось прочитать файл")
                    if (file.length() > limit) {
                        file.delete()
                        error("Файл больше 10 МБ")
                    }
                    val attachment = EventAttachmentEntity(
                        id = id,
                        eventId = eventId,
                        filename = displayName.take(255),
                        contentType = mime,
                        size = file.length(),
                        localPath = file.absolutePath,
                        pendingUpload = true,
                    )
                    repo.saveAttachment(attachment)
                    runCatching { sync.uploadPendingAttachments() }
                }
            }
            result.exceptionOrNull()?.let {
                onMessage(it.message ?: "Не удалось прикрепить файл")
            }
            requestSync()
        }
    }

    fun downloadAttachment(id: String, onReady: (File) -> Unit) {
        scope.launch {
            val file = withContext(Dispatchers.IO) {
                runCatching {
                    val attachment = repo.attachment(id) ?: error("Вложение не найдено")
                    val existing = attachment.localPath?.let { File(it) }
                    if (existing != null && existing.exists()) return@runCatching existing
                    val bytes = sync.downloadAttachment(id)
                    val dir = File(app.filesDir, "attachments").apply { mkdirs() }
                    val target = File(dir, id)
                    target.writeBytes(bytes)
                    repo.setAttachmentPath(id, target.absolutePath)
                    target
                }.onFailure {
                    onMessage(it.message ?: "Не удалось скачать файл")
                }.getOrNull()
            }
            file?.let(onReady)
        }
    }

    /** Отмена создания события: убираем локальные вложения черновика. */
    fun discardDraftAttachments(eventId: String) {
        scope.launch {
            withContext(Dispatchers.IO) {
                repo.attachmentsForEvent(eventId).forEach { attachment ->
                    attachment.localPath?.let { runCatching { File(it).delete() } }
                    repo.hardDeleteAttachment(attachment.id)
                }
            }
        }
    }

    fun deleteAttachment(id: String) {
        scope.launch {
            runCatching { sync.deleteAttachment(id) }
                .onFailure { onMessage(it.message ?: "Не удалось удалить файл") }
            requestSync()
        }
    }
}
