package ru.ite.family.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.ite.family.FamilyApp
import ru.ite.family.data.local.CategoryEntity
import ru.ite.family.data.local.EventEntity
import ru.ite.family.data.local.EventWithParticipants
import ru.ite.family.data.local.MemberEntity
import ru.ite.family.data.local.ShoppingCardWithItems
import ru.ite.family.data.local.SyncConflictEntity
import ru.ite.family.data.local.SyncStateEntity
import ru.ite.family.data.local.TaskEntity
import ru.ite.family.data.local.TaskWithAssignees
import ru.ite.family.data.sync.JoinMember
import ru.ite.family.data.sync.PeekResponse
import ru.ite.family.data.sync.SyncScheduler
import ru.ite.family.ui.theme.ThemeMode
import ru.ite.family.util.endExclusiveMillis
import ru.ite.family.util.startMillis
import ru.ite.family.util.startOfDayMillis

class FamilyViewModel(app: Application) : AndroidViewModel(app) {

    private val container = (app as FamilyApp).container
    private val repo = container.repository
    private val sync = container.syncManager
    private val scope = viewModelScope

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

    private val _syncMessage = MutableStateFlow<String?>(null)
    val syncMessage: StateFlow<String?> = _syncMessage

    private val _syncState = MutableStateFlow<SyncStateEntity?>(null)
    val syncState: StateFlow<SyncStateEntity?> = _syncState

    private val _joinPeek = MutableStateFlow<PeekResponse?>(null)
    val joinPeek: StateFlow<PeekResponse?> = _joinPeek

    private val _peeking = MutableStateFlow(false)
    val peeking: StateFlow<Boolean> = _peeking

    val currentMemberId = MutableStateFlow(container.currentMemberId())

    val themeMode: StateFlow<ThemeMode> = container.themeMode

    fun setThemeMode(mode: ThemeMode) {
        container.setThemeMode(mode)
    }

    val currentMember: StateFlow<MemberEntity?> = combine(currentMemberId, members) { id, list ->
        list?.firstOrNull { it.id == id } ?: list?.firstOrNull { it.kind == "adult" }
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)

    val month = MutableStateFlow(YearMonth.now())
    val selectedDate = MutableStateFlow(LocalDate.now())

    val monthEvents: StateFlow<List<EventWithParticipants>> = month
        .flatMapLatest { repo.eventsBetween(it.startMillis(), it.endExclusiveMillis()) }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val upcomingEvents: StateFlow<List<EventWithParticipants>> = repo
        .upcomingEvents(System.currentTimeMillis(), 8)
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
        scope.launch { repo.ensureCategories() }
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
        scope.launch {
            repo.renameMember(id, name)
            scheduleSync()
        }
    }

    fun setMemberAvatar(id: String, avatar: String?) {
        scope.launch {
            repo.setMemberAvatar(id, avatar)
            scheduleSync()
        }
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
                _syncMessage.value = "Сервер подключён"
            } catch (error: Exception) {
                _syncMessage.value = error.message ?: "Не удалось подключиться"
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
                _syncMessage.value = "Подключено к семье"
            } catch (error: Exception) {
                _syncMessage.value = error.message ?: "Не удалось подключиться"
            } finally {
                _syncing.value = false
                _syncState.value = sync.state()
            }
        }
    }

    /** Шаг перед подключением: показать семью и участников по коду приглашения. */
    fun peekFamily(serverUrl: String, inviteCode: String) {
        scope.launch {
            _peeking.value = true
            _syncMessage.value = null
            try {
                _joinPeek.value = sync.peek(serverUrl, inviteCode)
            } catch (error: Exception) {
                _joinPeek.value = null
                _syncMessage.value = error.message ?: "Не удалось найти семью"
            } finally {
                _peeking.value = false
            }
        }
    }

    fun resetJoinPeek() {
        _joinPeek.value = null
        _syncMessage.value = null
    }

    fun syncNow() {
        if (!sync.isConnected()) {
            _syncMessage.value = "Сервер не подключён"
            return
        }
        scope.launch {
            _syncing.value = true
            try {
                val result = sync.syncNow()
                _syncMessage.value = when {
                    result.conflicts > 0 -> "Есть конфликты: ${result.conflicts}"
                    else -> "Синхронизировано"
                }
            } catch (error: Exception) {
                _syncMessage.value = error.message ?: "Ошибка синхронизации"
            } finally {
                _syncing.value = false
                _syncState.value = sync.state()
            }
        }
    }

    fun resolveConflict(id: String, useMine: Boolean) {
        scope.launch {
            sync.resolveConflict(id, useMine)
            _syncState.value = sync.state()
        }
    }

    fun clearSyncMessage() {
        _syncMessage.value = null
    }

    private fun scheduleSync() {
        if (sync.isConnected()) SyncScheduler.requestNow(getApplication<android.app.Application>())
    }

    fun previousMonth() { month.value = month.value.minusMonths(1) }
    fun nextMonth() { month.value = month.value.plusMonths(1) }
    fun selectDate(date: LocalDate) { selectedDate.value = date }
    fun goToMonth(yearMonth: YearMonth) { month.value = yearMonth }

    fun saveEvent(event: EventEntity, participantIds: List<String>) {
        scope.launch {
            if (event.repeatWeekdays != 0 || event.repeatMonthlyDay > 0) {
                repo.saveEventSeries(event, participantIds)
            } else {
                repo.saveEvent(event, participantIds)
            }
            scheduleSync()
        }
    }

    fun deleteEvent(id: String) {
        scope.launch { repo.deleteEvent(id) }
    }

    fun setEventStatus(id: String, status: String) {
        scope.launch { repo.setEventStatus(id, status) }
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
        scope.launch {
            repo.setTaskDone(id, done)
            scheduleSync()
        }
    }

    fun deleteTask(id: String) {
        scope.launch {
            repo.deleteTask(id)
            scheduleSync()
        }
    }

    fun createCard(title: String, onCreated: (String) -> Unit) {
        scope.launch {
            val id = repo.createCard(title)
            scheduleSync()
            onCreated(id)
        }
    }

    fun renameCard(id: String, title: String) {
        scope.launch {
            repo.renameCard(id, title)
            scheduleSync()
        }
    }

    fun archiveCard(id: String, archived: Boolean) {
        scope.launch {
            repo.archiveCard(id, archived)
            scheduleSync()
        }
    }

    fun deleteCard(id: String) {
        scope.launch {
            repo.deleteCard(id)
            scheduleSync()
        }
    }

    fun addItem(cardId: String, title: String) {
        scope.launch {
            repo.addItem(cardId, title)
            scheduleSync()
        }
    }

    fun setItemChecked(id: String, checked: Boolean) {
        scope.launch {
            repo.setItemChecked(id, checked)
            scheduleSync()
        }
    }

    fun deleteItem(id: String) {
        scope.launch {
            repo.deleteItem(id)
            scheduleSync()
        }
    }

    fun card(id: String): Flow<ShoppingCardWithItems?> = repo.card(id)
}
