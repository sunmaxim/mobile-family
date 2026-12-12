package ru.ite.family.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.ite.family.FamilyApp
import android.net.Uri
import android.provider.OpenableColumns
import ru.ite.family.data.local.CategoryEntity
import ru.ite.family.data.local.FolderEntity
import ru.ite.family.data.local.DocumentWithTags
import ru.ite.family.data.local.TagEntity
import ru.ite.family.data.local.EventAttachmentEntity
import ru.ite.family.data.local.EventEntity
import ru.ite.family.data.local.EventWithParticipants
import ru.ite.family.data.local.MemberEntity
import ru.ite.family.data.local.ShoppingCardWithItems
import ru.ite.family.data.local.SyncConflictEntity
import ru.ite.family.data.local.SyncStateEntity
import ru.ite.family.data.local.TaskEntity
import ru.ite.family.data.local.TaskWithAssignees
import ru.ite.family.data.sync.ApiException
import ru.ite.family.data.sync.JoinLinkResponse
import ru.ite.family.data.sync.JoinMember
import ru.ite.family.data.sync.PeekResponse
import ru.ite.family.data.sync.SyncScheduler
import ru.ite.family.ui.theme.ThemeMode
import ru.ite.family.util.endExclusiveMillis
import ru.ite.family.util.startMillis
import ru.ite.family.util.startOfDayMillis

/** Состояние окна «QR для подключения телефона». */
data class JoinQrState(
    val loading: Boolean = false,
    val link: JoinLinkResponse? = null,
    val error: String? = null,
)

class FamilyViewModel(app: Application) : AndroidViewModel(app) {

    private val container = (app as FamilyApp).container
    private val repo = container.repository
    private val sync = container.syncManager
    private val scope = viewModelScope

    fun attachmentsFor(eventId: String): kotlinx.coroutines.flow.Flow<List<EventAttachmentEntity>> =
        repo.attachmentsFor(eventId)

    val members: StateFlow<List<MemberEntity>?> = repo.members
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)

    val adults: StateFlow<List<MemberEntity>> = repo.adults
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val categories: StateFlow<List<CategoryEntity>> = repo.categories
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val tasks: StateFlow<List<TaskWithAssignees>> = repo.tasks
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val cards: StateFlow<List<ShoppingCardWithItems>> = repo.cards
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val conflicts: StateFlow<List<SyncConflictEntity>> = sync.conflicts
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val conflictCount: StateFlow<Int> = sync.conflictCount
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), 0)

    private val _syncing = MutableStateFlow(false)
    val syncing: StateFlow<Boolean> = _syncing

    private val autoSyncThrottle = ru.ite.family.data.sync.SyncThrottle()
    private var quietSyncRunning = false
    private var lastQuietSyncErrorAt = 0L

    // Ошибки — отдельными потоками: UI не должен угадывать их по тексту
    // сообщения (раньше «Сервер подключён» красился как ошибка).
    private val _syncError = MutableStateFlow<String?>(null)
    val syncError: StateFlow<String?> = _syncError
    private val _connectError = MutableStateFlow<String?>(null)
    val connectError: StateFlow<String?> = _connectError

    private val _userMessage = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val userMessage: SharedFlow<String> = _userMessage.asSharedFlow()

    private val _syncState = MutableStateFlow<SyncStateEntity?>(null)
    val syncState: StateFlow<SyncStateEntity?> = _syncState

    /** Сервер отвечает на health: null — не проверено, true/false — доступен/нет. */
    val serverOnline: StateFlow<Boolean?> = container.serverOnline

    fun refreshServerStatus() {
        scope.launch { container.refreshServerStatus() }
    }

    private val _joinPeek = MutableStateFlow<PeekResponse?>(null)
    val joinPeek: StateFlow<PeekResponse?> = _joinPeek

    private val _peeking = MutableStateFlow(false)
    val peeking: StateFlow<Boolean> = _peeking

    private val _joinQr = MutableStateFlow(JoinQrState())
    val joinQr: StateFlow<JoinQrState> = _joinQr

    /** Загрузить ссылку для QR с сервера (код приглашения в приложении не хранится). */
    fun loadJoinQr() {
        if (_joinQr.value.loading) return
        _joinQr.value = JoinQrState(loading = true)
        scope.launch {
            _joinQr.value = try {
                JoinQrState(link = sync.joinLink())
            } catch (error: Exception) {
                JoinQrState(error = error.message ?: "Не удалось получить QR")
            }
        }
    }

    fun clearJoinQr() {
        _joinQr.value = JoinQrState()
    }

    val currentMemberId = MutableStateFlow(container.currentMemberId())

    val themeMode: StateFlow<ThemeMode> = container.themeMode

    fun setThemeMode(mode: ThemeMode) {
        container.setThemeMode(mode)
    }

    val currentMember: StateFlow<MemberEntity?> = combine(currentMemberId, members) { id, list ->
        list?.firstOrNull { it.id == id } ?: list?.firstOrNull { it.kind == "adult" }
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)

    /**
     * Телефон подключён к серверу, но его участника в семье больше нет
     * (удалили на другом телефоне) — надо дать выбрать себя, иначе приложение
     * подставит первого взрослого в списке.
     */
    val needsMemberPick: StateFlow<Boolean> =
        combine(currentMemberId, members, _syncState) { id, list, state ->
            val ids = list.orEmpty().filter { it.deletedAt == null }.map { it.id }
            needsMemberPick(id, ids, connected = !state?.serverUrl.isNullOrBlank())
        }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), false)

    /** Выбрать себя и перепривязать к этому участнику устройство на сервере. */
    fun bindSelf(memberId: String) {
        selectMember(memberId)
        if (!sync.isConnected()) return
        container.setPendingRebindMemberId(memberId)
        scope.launch { rebindIfPending() }
    }

    /** Привязка могла не пройти без сети — повторяем при следующем запуске. */
    private suspend fun rebindIfPending() {
        val memberId = container.pendingRebindMemberId() ?: return
        if (!sync.isConnected()) return
        runCatching { sync.rebindMember(memberId) }
            .onSuccess { container.setPendingRebindMemberId(null) }
            .onFailure {
                _userMessage.tryEmit("Привязка к участнику не прошла — повторим при связи")
            }
    }

    val month = MutableStateFlow(YearMonth.now())
    val selectedDate = MutableStateFlow(LocalDate.now())

    val monthEvents: StateFlow<List<EventWithParticipants>> = month
        .flatMapLatest { repo.eventsBetween(it.startMillis(), it.endExclusiveMillis()) }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Вложения всех событий — скрепка на карточках в списках. */
    val allAttachments: StateFlow<List<ru.ite.family.data.local.EventAttachmentEntity>> =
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

    init {
        scope.launch { sync.stateFlow().collect { _syncState.value = it } }
        scope.launch { rebindIfPending() }
        scope.launch { repo.ensureCategories() }
        scope.launch { refreshRemindersNow() }
        // Снимок камеры удаляется после загрузки; если загрузку прервали —
        // файл остался бы в cache навсегда. Раз в сутки чистим старое.
        scope.launch(Dispatchers.IO) {
            runCatching {
                val dir = File(getApplication<android.app.Application>().cacheDir, "camera")
                val floor = System.currentTimeMillis() - 24 * 60 * 60 * 1000
                dir.listFiles()?.filter { it.lastModified() < floor }?.forEach { it.delete() }
            }
        }
        scope.launch {
            repo.adults.collect { list ->
                val current = currentMemberId.value
                if (list.isNotEmpty() && list.none { it.id == current }) {
                    selectMember(list.first().id)
                }
            }
        }
    }

    fun selectMember(id: String) {
        container.setCurrentMemberId(id)
        currentMemberId.value = id
    }

    fun createFamily(adultNames: List<String>, childNames: List<String>) {
        scope.launch {
            val ids = repo.addMembers(adultNames, childNames)
            repo.ensureCategories()
            ids.firstOrNull()?.let { selectMember(it) }
        }
    }

    fun addMember(name: String, kind: String) {
        scope.launch {
            repo.addMembers(
                if (kind == "adult") listOf(name) else emptyList(),
                if (kind == "child") listOf(name) else emptyList(),
            )
            scheduleSync()
        }
    }

    fun renameMember(id: String, name: String) {
        mutate("Не удалось сохранить участника") { repo.renameMember(id, name) }
    }

    fun setMemberAvatar(id: String, avatar: String?) {
        mutate("Не удалось сохранить фото") { repo.setMemberAvatar(id, avatar) }
    }

    /** Фото из галереи → 256 px JPEG в base64 (без внешнего хранилища). */
    fun setMemberAvatarFromUri(id: String, uri: android.net.Uri) {
        scope.launch {
            val avatar = withContext(Dispatchers.IO) {
                ru.ite.family.util.avatarToBase64(getApplication(), uri)
            } ?: return@launch
            repo.setMemberAvatar(id, avatar)
            scheduleSync()
        }
    }

    fun deleteMember(id: String) {
        if (id == currentMemberId.value) {
            _userMessage.tryEmit("Себя из семьи убрать нельзя")
            return
        }
        scope.launch {
            repo.deleteMember(id)
            if (currentMemberId.value == id) {
                adults.value.firstOrNull { it.id != id }?.let { selectMember(it.id) }
            }
            scheduleSync()
        }
    }

    /** Подключить текущий телефон (с текущим участником) к серверу и выгрузить локальные данные. */
    fun connectServer(serverUrl: String, inviteCode: String) {
        val member = currentMember.value ?: return
        val join = JoinMember(
            id = member.id,
            name = member.name,
            kind = member.kind,
            color = "#%06X".format(member.color and 0xFFFFFF),
        )
        scope.launch {
            _syncing.value = true
            try {
                sync.connect(serverUrl, inviteCode, join, initialUpload = true)
                _connectError.value = null
            } catch (error: Exception) {
                _connectError.value = error.message ?: "Не удалось подключиться"
            } finally {
                _syncing.value = false
                _syncState.value = sync.state()
            }
        }
    }

    /** Первый запуск на новом телефоне: подключиться к семье по коду. */
    fun joinFamily(
        name: String,
        serverUrl: String,
        inviteCode: String,
        existingMemberId: String? = null,
    ) {
        scope.launch {
            _syncing.value = true
            try {
                val response = if (existingMemberId != null) {
                    sync.connect(
                        serverUrl,
                        inviteCode,
                        existingMemberId = existingMemberId,
                        initialUpload = false,
                    )
                } else {
                    val memberId = java.util.UUID.randomUUID().toString()
                    sync.connect(
                        serverUrl,
                        inviteCode,
                        member = JoinMember(id = memberId, name = name.trim(), kind = "adult"),
                        initialUpload = false,
                    )
                }
                selectMember(response.memberId)
                _joinPeek.value = null
                _connectError.value = null
            } catch (error: Exception) {
                _connectError.value = error.message ?: "Не удалось подключиться"
            } finally {
                _syncing.value = false
                _syncState.value = sync.state()
            }
        }
    }

    /** Семья по коду из настроек: показать, кто уже есть, чтобы подключиться «как я». */
    fun peekServer(serverUrl: String, inviteCode: String) = peekFamily(serverUrl, inviteCode)

    fun resetServerPeek() = resetJoinPeek()

    /**
     * Подключить телефон к семье как существующий участник — без дубля «Настя-2».
     * Локальные данные при этом уезжают на сервер, как и при обычном подключении.
     */
    fun connectServerAs(serverUrl: String, inviteCode: String, memberId: String) {
        scope.launch {
            _syncing.value = true
            try {
                val response = sync.connect(
                    serverUrlRaw = serverUrl,
                    inviteCode = inviteCode,
                    existingMemberId = memberId,
                    initialUpload = true,
                )
                selectMember(response.memberId)
                _connectError.value = null
            } catch (error: Exception) {
                _connectError.value = error.message ?: "Не удалось подключиться"
            } finally {
                _syncing.value = false
                _syncState.value = sync.state()
                _joinPeek.value = null
            }
        }
    }

    /** Шаг перед подключением: показать семью и участников по коду приглашения. */
    fun peekFamily(serverUrl: String, inviteCode: String) {
        scope.launch {
            _peeking.value = true
            _connectError.value = null
            try {
                _joinPeek.value = sync.peek(serverUrl, inviteCode)
            } catch (error: Exception) {
                _joinPeek.value = null
                _connectError.value = error.message ?: "Не удалось найти семью"
            } finally {
                _peeking.value = false
            }
        }
    }

    fun resetJoinPeek() {
        _joinPeek.value = null
        _connectError.value = null
    }

    /**
     * Тихий синк при открытии приложения, возврате в него и переходе в раздел.
     *
     * Идёт сразу в процессе, а не через `WorkManager`: на части прошивок фоновые
     * задачи откладываются на часы, и открытый список остаётся старым до ручного
     * обновления (жалоба 11.12: пункты жены не появились утром, событие —
     * только после pull-to-refresh). WorkManager остаётся фоном на 15 минут.
     *
     * Троттлинг — не чаще раза в минуту (BR-005 R15a): переходы по разделам
     * и повторные resume не дёргают сервер.
     */
    fun syncQuietly(trigger: String) {
        if (!sync.isConnected()) return
        if (_syncing.value || quietSyncRunning) return
        if (!autoSyncThrottle.tryAcquire(android.os.SystemClock.elapsedRealtime())) return
        quietSyncRunning = true
        scope.launch {
            try {
                sync.syncNow()
                container.setServerOnline(true)
                rebindIfPending()
                refreshRemindersNow()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                container.setServerOnline(false)
                // Пишем не чаще раза в пять минут: при недоступном сервере
                // переходы по разделам иначе забьют кольцо логов.
                val now = System.currentTimeMillis()
                if (now - lastQuietSyncErrorAt > 5 * 60_000) {
                    lastQuietSyncErrorAt = now
                    container.clientLogs.error(
                        "sync",
                        "Тихая синхронизация не прошла",
                        error,
                        "trigger=$trigger",
                    )
                }
            } finally {
                quietSyncRunning = false
                _syncState.value = sync.state()
            }
        }
    }

    fun syncOnResume() = syncQuietly("resume")

    fun syncOnScreenOpen(route: String) = syncQuietly("screen:$route")

    fun syncNow() {
        if (!sync.isConnected()) {
            _syncError.value = "Сервер не подключён"
            return
        }
        scope.launch {
            _syncing.value = true
            try {
                val result = sync.syncNow()
                container.setServerOnline(true)
                rebindIfPending()
                _syncError.value = when {
                    result.conflicts > 0 -> "Есть конфликты: ${result.conflicts}"
                    result.rejected > 0 ->
                        "Не синхронизировано: ${result.rejectedReason ?: result.rejected}"
                    else -> null
                }
            } catch (error: Exception) {
                // Синк не прошёл: сервер не ответил — индикатор сразу красный,
                // иначе рядом со «Синхронизировано» висит старая ошибка.
                container.setServerOnline(false)
                container.clientLogs.error("sync", "Синхронизация не прошла", error, "syncNow")
                _syncError.value = syncErrorMessage(error)
            } finally {
                _syncing.value = false
                _syncState.value = sync.state()
                refreshRemindersNow()
            }
        }
    }

    fun resolveConflict(id: String, useMine: Boolean) {
        scope.launch {
            runCatching { sync.resolveConflict(id, useMine) }
                .onSuccess {
                    _userMessage.tryEmit(
                        if (useMine) "Применена ваша версия" else "Применена версия с сервера",
                    )
                }
                .onFailure {
                    _userMessage.tryEmit(it.message ?: "Не удалось применить версию")
                }
            _syncState.value = sync.state()
        }
    }

    fun resolveConflictMerged(id: String, mergedJson: String) {
        scope.launch {
            runCatching { sync.resolveConflictMerged(id, mergedJson) }
                .onSuccess { _userMessage.tryEmit("Версии объединены") }
                .onFailure {
                    _userMessage.tryEmit(it.message ?: "Не удалось объединить версии")
                }
            _syncState.value = sync.state()
        }
    }

    fun showMessage(text: String) {
        _userMessage.tryEmit(text)
    }

    fun clearSyncError() {
        _syncError.value = null
    }

    /**
     * После правки ставим фоновую задачу: она выгрузит изменения, даже если
     * приложение закроют. Накопленное до неё выгрузит и любой тихий синк —
     * он всегда начинается с push.
     */
    private fun scheduleSync() {
        if (sync.isConnected()) SyncScheduler.requestNow(getApplication<android.app.Application>())
    }

    /**
     * Мутация данных: исключение репозитория (БД, файлы) не должно ронять процесс —
     * `viewModelScope.launch` без обработчика убивает приложение. Ошибка уходит
     * в логи и плашкой, синк ставится в очередь в любом случае.
     */
    private fun mutate(message: String, block: suspend () -> Unit) {
        scope.launch {
            runCatching { block() }.onFailure { error ->
                container.clientLogs.error("ui", message, error, "mutate")
                _userMessage.tryEmit(message)
            }
            scheduleSync()
        }
    }

    fun previousMonth() { month.value = month.value.minusMonths(1) }
    fun nextMonth() { month.value = month.value.plusMonths(1) }
    fun selectDate(date: LocalDate) { selectedDate.value = date }
    fun goToMonth(yearMonth: YearMonth) { month.value = yearMonth }

    fun activitiesView(): String? = container.activitiesView()
    fun setActivitiesView(name: String) = container.setActivitiesView(name)

    fun attachFile(eventId: String, uri: android.net.Uri) {
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val resolver = getApplication<android.app.Application>().contentResolver
                    val mime = resolver.getType(uri)?.lowercase().orEmpty()
                    val allowed = setOf("application/pdf", "image/jpeg", "image/jpg", "image/png")
                    if (mime !in allowed) error("Можно прикрепить PDF, JPG или PNG")
                    var displayName = "ticket"
                    var declaredSize = 0L
                    resolver.query(
                        uri,
                        arrayOf(android.provider.OpenableColumns.DISPLAY_NAME, android.provider.OpenableColumns.SIZE),
                        null,
                        null,
                        null,
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                            val sizeIndex = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
                            if (nameIndex >= 0) displayName = cursor.getString(nameIndex) ?: displayName
                            if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) declaredSize = cursor.getLong(sizeIndex)
                        }
                    }
                    val limit = 10L * 1024 * 1024
                    if (declaredSize > limit) error("Файл больше 10 МБ")
                    val id = java.util.UUID.randomUUID().toString()
                    val dir = File(getApplication<android.app.Application>().filesDir, "attachments").apply { mkdirs() }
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
                _userMessage.tryEmit(it.message ?: "Не удалось прикрепить файл")
            }
            scheduleSync()
        }
    }

    fun downloadAttachment(id: String, onReady: (java.io.File) -> Unit) {
        scope.launch {
            val file = withContext(Dispatchers.IO) {
                runCatching {
                    val attachment = repo.attachment(id) ?: error("Вложение не найдено")
                    val existing = attachment.localPath?.let { File(it) }
                    if (existing != null && existing.exists()) return@runCatching existing
                    val bytes = sync.downloadAttachment(id)
                    val dir = File(getApplication<android.app.Application>().filesDir, "attachments").apply { mkdirs() }
                    val target = File(dir, id)
                    target.writeBytes(bytes)
                    repo.setAttachmentPath(id, target.absolutePath)
                    target
                }.onFailure {
                    _userMessage.tryEmit(it.message ?: "Не удалось скачать файл")
                }.getOrNull()
            }
            file?.let(onReady)
        }
    }

    val folders: StateFlow<List<FolderEntity>> = repo.folders
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val trashFolders: StateFlow<List<FolderEntity>> = repo.trashFolders
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val trashDocuments: StateFlow<List<DocumentWithTags>> = repo.trashDocuments
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val allDocuments: StateFlow<List<DocumentWithTags>> = repo.allDocuments
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val tags: StateFlow<List<TagEntity>> = repo.tags
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun documents(folderId: String?): Flow<List<DocumentWithTags>> = repo.documents(folderId)

    fun createFolder(parentId: String?, name: String) {
        scope.launch {
            runCatching { repo.createFolder(parentId, name) }
                .onFailure { _userMessage.tryEmit(it.message ?: "Не удалось создать папку") }
            scheduleSync()
        }
    }

    fun renameFolder(id: String, name: String) {
        mutate("Не удалось переименовать папку") { repo.renameFolder(id, name) }
    }

    fun moveFolder(id: String, parentId: String?) {
        scope.launch {
            runCatching { repo.moveFolder(id, parentId) }
                .onFailure { _userMessage.tryEmit(it.message ?: "Не удалось переместить папку") }
            scheduleSync()
        }
    }

    fun deleteFolder(id: String) {
        mutate("Не удалось удалить папку") { repo.deleteFolder(id) }
    }

    fun folderContentsCount(id: String, onCount: (Int, Int) -> Unit) {
        scope.launch {
            val (folders, files) = repo.folderContentsCount(id)
            onCount(folders, files)
        }
    }

    fun deleteDocument(id: String) {
        mutate("Не удалось удалить файл") { repo.deleteDocument(id) }
    }

    fun renameDocument(id: String, name: String) {
        mutate("Не удалось переименовать файл") { repo.renameDocument(id, name) }
    }

    fun moveDocument(id: String, folderId: String?) {
        mutate("Не удалось переместить файл") { repo.moveDocument(id, folderId) }
    }

    fun setDocumentTags(id: String, tags: List<String>) {
        mutate("Не удалось сохранить теги") { repo.setDocumentTags(id, tags) }
    }

    fun removeDocumentDownload(id: String) {
        scope.launch {
            withContext(Dispatchers.IO) {
                repo.documentItem(id)?.localPath?.let { path ->
                    runCatching { File(path).delete() }
                }
                repo.setDocumentPath(id, null)
            }
        }
    }

    fun uploadDocument(
        uri: Uri,
        folderId: String?,
        suggestedName: String? = null,
        onDone: () -> Unit = { },
    ) {
        scope.launch {
            val error = withContext(Dispatchers.IO) {
                runCatching {
                    val resolver = getApplication<android.app.Application>().contentResolver
                    val displayName = resolver.query(
                        uri,
                        arrayOf(OpenableColumns.DISPLAY_NAME),
                        null,
                        null,
                        null,
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) cursor.getString(0) else null
                    } ?: "Документ"
                    var mime = resolver.getType(uri)
                    if (mime == null || mime == "application/octet-stream") {
                        mime = mimeForName(displayName)
                    }
                    if (mime == null) error("Только PDF, JPG, PNG, DOCX или XLSX")
                    val dir = File(
                        getApplication<android.app.Application>().filesDir,
                        "documents_upload",
                    ).apply { mkdirs() }
                    // Сервер сверяет расширение с MIME — расширение должно дожить до отправки.
                    val extension = displayName.substringAfterLast('.', "")
                        .ifBlank { extensionForMime(mime) }
                    val target = File(
                        dir,
                        java.util.UUID.randomUUID().toString() +
                            if (extension.isBlank()) "" else ".${extension.lowercase()}",
                    )
                    resolver.openInputStream(uri)?.use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    } ?: error("Не удалось прочитать файл")
                    // Снимок камеры лежит во временном каталоге: после копирования
                    // в files он не нужен (иначе cache растёт с каждой съёмкой).
                    val app = getApplication<android.app.Application>()
                    if (uri.authority == "${app.packageName}.files") {
                        uri.path?.let { runCatching { File(it).delete() } }
                    }
                    if (target.length() > 10L * 1024 * 1024) {
                        target.delete()
                        error("Файл больше 10 МБ")
                    }
                    val name = suggestedName
                        ?: displayName.substringBeforeLast('.', displayName).ifBlank {
                            "Документ"
                        }
                    repo.addLocalDocument(
                        folderId = folderId,
                        name = name,
                        mime = mime,
                        size = target.length(),
                        localPath = target.absolutePath,
                    )
                    null
                }.getOrElse { it.message ?: "Не удалось добавить файл" }
            }
            if (error != null) _userMessage.tryEmit(error) else {
                scheduleSync()
                onDone()
            }
        }
    }

    fun downloadDocument(id: String, onReady: (File) -> Unit) {
        scope.launch {
            val file = withContext(Dispatchers.IO) {
                runCatching {
                    val document = repo.documentItem(id) ?: error("Документ не найден")
                    document.localPath?.let { File(it) }?.takeIf { it.exists() }?.let {
                        return@runCatching it
                    }
                    val bytes = sync.downloadDocument(id)
                    val dir = File(
                        getApplication<android.app.Application>().filesDir,
                        "documents",
                    ).apply { mkdirs() }
                    // Расширение обязательно: Word/WPS не открывают DOCX/XLSX
                    // без него, а ACTION_VIEW ориентируется на имя файла.
                    val extension = extensionForMime(document.mime)
                    val target = File(
                        dir,
                        if (extension.isBlank()) id else "$id.$extension",
                    )
                    // Старая копия без расширения больше не нужна.
                    File(dir, id).takeIf { it.exists() && it != target }?.delete()
                    target.writeBytes(bytes)
                    repo.setDocumentPath(id, target.absolutePath)
                    target
                }.onFailure {
                    _userMessage.tryEmit(it.message ?: "Не удалось скачать файл")
                }.getOrNull()
            }
            file?.let(onReady)
        }
    }

    fun restoreDocument(id: String) {
        mutate("Не удалось вернуть файл") { repo.restoreDocument(id) }
    }

    fun restoreFolder(id: String) {
        mutate("Не удалось вернуть папку") { repo.restoreFolder(id) }
    }

    fun emptyTrash() {
        // Очистка — единственная корзина-операция, которую делает сервер (удаляет
        // строки и блобы насовсем). Без связи говорим об этом по-человечески,
        // а не показываем текст исключения.
        if (!sync.isConnected()) {
            _userMessage.tryEmit("Очистка корзины требует связи с сервером")
            return
        }
        scope.launch {
            runCatching { sync.emptyTrash() }
                .onFailure { _userMessage.tryEmit(it.message ?: "Не удалось очистить корзину") }
        }
    }

    private fun extensionForMime(mime: String): String = when (mime) {
        "application/pdf" -> "pdf"
        "image/jpeg" -> "jpg"
        "image/png" -> "png"
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> "xlsx"
        else -> ""
    }

    private fun mimeForName(name: String): String? = when (name.substringAfterLast('.', "").lowercase()) {
        "pdf" -> "application/pdf"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        else -> null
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
                .onFailure { _userMessage.tryEmit(it.message ?: "Не удалось удалить файл") }
            scheduleSync()
        }
    }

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
            scheduleSync()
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
            scheduleSync()
        }
    }

    /** Выдали разрешение на точные алярмы — пересобираем их без задержки. */
    fun rescheduleReminders() {
        scope.launch { refreshRemindersNow() }
    }

    private suspend fun refreshRemindersNow() {
        ru.ite.family.reminders.ReminderScheduler.refresh(
            getApplication(),
            repo.upcomingForReminders(),
        )
    }

    fun saveTask(task: TaskEntity, assigneeIds: List<String>) {
        scope.launch {
            if (task.repeatWeekdays != 0 || task.repeatMonthlyDay > 0) {
                repo.saveTaskSeries(task, assigneeIds)
            } else {
                repo.saveTask(task, assigneeIds)
            }
            scheduleSync()
        }
    }

    fun setTaskDone(id: String, done: Boolean) {
        mutate("Не удалось обновить задачу") { repo.setTaskDone(id, done) }
    }

    fun deleteTask(id: String) {
        mutate("Не удалось удалить задачу") { repo.deleteTask(id) }
    }

    fun createCard(title: String, onCreated: (String) -> Unit) {
        scope.launch {
            val id = repo.createCard(title)
            scheduleSync()
            onCreated(id)
        }
    }

    fun renameCard(id: String, title: String) {
        mutate("Не удалось переименовать список") { repo.renameCard(id, title) }
    }

    fun archiveCard(id: String, archived: Boolean) {
        mutate("Не удалось изменить архив") { repo.archiveCard(id, archived) }
    }

    fun deleteCard(id: String) {
        mutate("Не удалось удалить список") { repo.deleteCard(id) }
    }

    fun addItem(cardId: String, title: String) {
        mutate("Не удалось добавить пункт") { repo.addItem(cardId, title) }
    }

    fun setItemChecked(id: String, checked: Boolean) {
        mutate("Не удалось отметить пункт") { repo.setItemChecked(id, checked) }
    }

    fun renameItem(id: String, title: String) {
        mutate("Не удалось переименовать пункт") { repo.renameItem(id, title) }
    }

    fun deleteItem(id: String) {
        mutate("Не удалось удалить пункт") { repo.deleteItem(id) }
    }

    fun restoreItem(id: String) {
        mutate("Не удалось вернуть пункт") { repo.restoreItem(id) }
    }

    fun card(id: String): Flow<ShoppingCardWithItems?> = repo.card(id)

    // --- Защита приложения (BR-005 R10–R13) ---

    private val appLock = container.appLock

    val locked: StateFlow<Boolean> = container.locked

    private val _lockEnabled = MutableStateFlow(appLock.isEnabled)
    val lockEnabled: StateFlow<Boolean> = _lockEnabled

    private val _biometricEnabled = MutableStateFlow(appLock.biometricEnabled)
    val biometricEnabled: StateFlow<Boolean> = _biometricEnabled

    fun setLockPin(pin: String) {
        appLock.setPin(pin)
        _lockEnabled.value = true
        container.onProtectionChanged()
    }

    fun verifyLockPin(pin: String): Boolean = appLock.verifyPin(pin)

    fun lockAttemptsLeft(): Int = appLock.attemptsLeft

    fun lockBlockedUntil(): Long = appLock.lockUntil

    fun disableLock() {
        appLock.disable()
        _lockEnabled.value = false
        _biometricEnabled.value = false
        container.onProtectionChanged()
    }

    fun setLockBiometric(enabled: Boolean) {
        appLock.setBiometricEnabled(enabled)
        _biometricEnabled.value = appLock.biometricEnabled
    }

    fun lockAppNow() = container.lockNow()

    fun unlockApp() = container.unlock()
}

/**
 * Нужно ли спросить «кто вы»: телефон подключён, участники есть,
 * а сохранённого себя среди них нет.
 */
internal fun needsMemberPick(currentId: String?, memberIds: List<String>, connected: Boolean): Boolean =
    connected && memberIds.isNotEmpty() && (currentId == null || currentId !in memberIds)

/**
 * Текст ошибки синка человеку: 401 значит «устройство отозвали», сетевая ошибка —
 * «нет связи». Технический текст OkHttp в интерфейс не отдаём.
 */
internal fun syncErrorMessage(error: Exception): String = when {
    error is ApiException && error.code == 401 ->
        "Устройство отозвано — подключите телефон заново"
    // ApiException — это IOException, поэтому проверяем его раньше: ответ сервера
    // ≠ отсутствие сети (4.12.2026: 422 показывался как «Нет связи»).
    error is ApiException && error.code == 429 -> "Слишком много запросов — попробуйте позже"
    error is ApiException && error.code >= 500 -> "Ошибка на сервере (${error.code})"
    error is ApiException -> "Сервер отклонил данные (${error.code})"
    error is java.io.IOException -> "Нет связи с сервером"
    else -> error.message ?: "Ошибка синхронизации"
}
