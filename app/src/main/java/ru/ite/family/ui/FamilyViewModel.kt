package ru.ite.family.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import ru.ite.family.FamilyApp
import ru.ite.family.data.local.DocumentWithTags
import ru.ite.family.data.local.EventAttachmentEntity
import ru.ite.family.data.local.EventEntity
import ru.ite.family.data.local.EventWithParticipants
import ru.ite.family.data.local.FolderEntity
import ru.ite.family.data.local.MemberEntity
import ru.ite.family.data.local.ShoppingCardWithItems
import ru.ite.family.data.local.TagEntity
import ru.ite.family.data.local.TaskEntity
import ru.ite.family.data.local.TaskWithAssignees
import ru.ite.family.ui.state.CalendarController
import ru.ite.family.ui.state.DocumentsController
import ru.ite.family.ui.state.MembersController
import ru.ite.family.ui.state.ShoppingController
import ru.ite.family.ui.state.SyncController
import ru.ite.family.ui.state.SyncStateStore
import ru.ite.family.ui.state.TasksController
import ru.ite.family.ui.theme.ThemeMode

/**
 * Фасад экранного состояния: экраны по-прежнему обращаются к одной VM, а работа
 * разложена по доменным контроллерам (`ui/state`). Здесь только делегирование
 * и то, что не относится ни к одному домену (защита приложения, инициализация).
 */
class FamilyViewModel(app: Application) : AndroidViewModel(app) {

    private val container = (app as FamilyApp).container
    private val repo = container.repository
    private val sync = container.syncManager
    private val scope = viewModelScope
    private val syncStateStore = SyncStateStore()

    private val shopping: ShoppingController = ShoppingController(
        repo = repo, sync = sync, scope = scope, app = getApplication(), logs = container.clientLogs,
        onMessage = { showMessage(it) }, requestSync = { syncCtl.scheduleSync() },
    )

    private val docs: DocumentsController = DocumentsController(
        repo = repo, sync = sync, scope = scope, app = getApplication(), logs = container.clientLogs,
        onMessage = { showMessage(it) }, requestSync = { syncCtl.scheduleSync() },
    )

    private val tasksCtl: TasksController = TasksController(
        repo = repo, sync = sync, scope = scope, app = getApplication(), logs = container.clientLogs,
        onMessage = { showMessage(it) }, requestSync = { syncCtl.scheduleSync() },
    )

    private val membersCtl: MembersController = MembersController(
        repo = repo, sync = sync, scope = scope, app = getApplication(), logs = container.clientLogs,
        onMessage = { showMessage(it) }, requestSync = { syncCtl.scheduleSync() },
        container = container, syncState = syncStateStore.state,
    )

    private val calendarCtl: CalendarController = CalendarController(
        repo = repo, sync = sync, scope = scope, app = getApplication(), logs = container.clientLogs,
        onMessage = { showMessage(it) }, requestSync = { syncCtl.scheduleSync() },
        container = container,
    )

    private val syncCtl: SyncController = SyncController(
        repo = repo, sync = sync, scope = scope, app = getApplication(), logs = container.clientLogs,
        container = container, stateStore = syncStateStore,
        selectMember = { membersCtl.selectMember(it) },
        rebindIfPending = { membersCtl.rebindIfPending() },
        refreshReminders = { calendarCtl.refreshRemindersNow() },
    )

    // --- Семья ---

    val members: StateFlow<List<MemberEntity>?> = membersCtl.members
    val adults: StateFlow<List<MemberEntity>> = membersCtl.adults
    val categories = membersCtl.categories
    val currentMemberId = membersCtl.currentMemberId
    val currentMember: StateFlow<MemberEntity?> = membersCtl.currentMember
    val needsMemberPick: StateFlow<Boolean> = membersCtl.needsMemberPick
    val themeMode: StateFlow<ThemeMode> = membersCtl.themeMode

    fun setThemeMode(mode: ThemeMode) = membersCtl.setThemeMode(mode)
    fun selectMember(id: String) = membersCtl.selectMember(id)
    fun createFamily(adultNames: List<String>, childNames: List<String>) =
        membersCtl.createFamily(adultNames, childNames)
    fun addMember(name: String, kind: String) = membersCtl.addMember(name, kind)
    fun renameMember(id: String, name: String) = membersCtl.renameMember(id, name)
    fun setMemberAvatar(id: String, avatar: String?) = membersCtl.setMemberAvatar(id, avatar)

    fun setMemberAvatarFromUri(id: String, uri: android.net.Uri) =
        membersCtl.setMemberAvatarFromUri(id, uri)

    fun deleteMember(id: String) = membersCtl.deleteMember(id)

    fun bindSelf(memberId: String) = membersCtl.bindSelf(memberId)

    // --- Активности ---

    val month = calendarCtl.month
    val selectedDate = calendarCtl.selectedDate
    val monthEvents: StateFlow<List<EventWithParticipants>> = calendarCtl.monthEvents
    val allEvents: StateFlow<List<EventWithParticipants>> = calendarCtl.allEvents
    val upcomingEvents: StateFlow<List<EventWithParticipants>> = calendarCtl.upcomingEvents
    val todayEvents: StateFlow<List<EventWithParticipants>> = calendarCtl.todayEvents
    val weekEvents: StateFlow<List<EventWithParticipants>> = calendarCtl.weekEvents

    /** Вложения всех событий — скрепка на карточках в списках. */
    val allAttachments: StateFlow<List<EventAttachmentEntity>> = calendarCtl.allAttachments

    fun attachmentsFor(eventId: String): Flow<List<EventAttachmentEntity>> =
        calendarCtl.attachmentsFor(eventId)

    fun previousMonth() = calendarCtl.previousMonth()
    fun nextMonth() = calendarCtl.nextMonth()
    fun selectDate(date: LocalDate) = calendarCtl.selectDate(date)
    fun goToMonth(yearMonth: YearMonth) = calendarCtl.goToMonth(yearMonth)
    fun activitiesView(): String? = calendarCtl.activitiesView()
    fun setActivitiesView(name: String) = calendarCtl.setActivitiesView(name)
    fun saveEvent(event: EventEntity, participantIds: List<String>) =
        calendarCtl.saveEvent(event, participantIds)
    fun deleteEvent(id: String) = calendarCtl.deleteEvent(id)
    fun setEventStatus(id: String, status: String) = calendarCtl.setEventStatus(id, status)

    /** Выдали разрешение на точные алярмы — пересобираем их без задержки. */
    fun rescheduleReminders() = calendarCtl.rescheduleReminders()

    fun attachFile(eventId: String, uri: android.net.Uri) = calendarCtl.attachFile(eventId, uri)
    fun downloadAttachment(id: String, onReady: (File) -> Unit) =
        calendarCtl.downloadAttachment(id, onReady)

    /** Отмена создания события: убираем локальные вложения черновика. */
    fun discardDraftAttachments(eventId: String) = calendarCtl.discardDraftAttachments(eventId)

    fun deleteAttachment(id: String) = calendarCtl.deleteAttachment(id)

    // --- Задачи ---

    val tasks: StateFlow<List<TaskWithAssignees>> = tasksCtl.tasks

    fun saveTask(task: TaskEntity, assigneeIds: List<String>) = tasksCtl.saveTask(task, assigneeIds)
    fun setTaskDone(id: String, done: Boolean) = tasksCtl.setTaskDone(id, done)
    fun deleteTask(id: String) = tasksCtl.deleteTask(id)

    // --- Покупки ---

    val cards: StateFlow<List<ShoppingCardWithItems>> = shopping.cards

    fun card(id: String): Flow<ShoppingCardWithItems?> = shopping.card(id)
    fun createCard(title: String, onCreated: (String) -> Unit) = shopping.createCard(title, onCreated)
    fun renameCard(id: String, title: String) = shopping.renameCard(id, title)
    fun archiveCard(id: String, archived: Boolean) = shopping.archiveCard(id, archived)
    fun deleteCard(id: String) = shopping.deleteCard(id)
    fun addItem(cardId: String, title: String) = shopping.addItem(cardId, title)
    fun setItemChecked(id: String, checked: Boolean) = shopping.setItemChecked(id, checked)
    fun renameItem(id: String, title: String) = shopping.renameItem(id, title)
    fun deleteItem(id: String) = shopping.deleteItem(id)
    fun restoreItem(id: String) = shopping.restoreItem(id)

    // --- Документы ---

    val folders: StateFlow<List<FolderEntity>> = docs.folders
    val trashFolders: StateFlow<List<FolderEntity>> = docs.trashFolders
    val trashDocuments: StateFlow<List<DocumentWithTags>> = docs.trashDocuments
    val allDocuments: StateFlow<List<DocumentWithTags>> = docs.allDocuments
    val tags: StateFlow<List<TagEntity>> = docs.tags

    fun documents(folderId: String?): Flow<List<DocumentWithTags>> = docs.documents(folderId)
    fun createFolder(parentId: String?, name: String) = docs.createFolder(parentId, name)
    fun renameFolder(id: String, name: String) = docs.renameFolder(id, name)
    fun moveFolder(id: String, parentId: String?) = docs.moveFolder(id, parentId)
    fun deleteFolder(id: String) = docs.deleteFolder(id)
    fun folderContentsCount(id: String, onCount: (Int, Int) -> Unit) =
        docs.folderContentsCount(id, onCount)
    fun deleteDocument(id: String) = docs.deleteDocument(id)
    fun renameDocument(id: String, name: String) = docs.renameDocument(id, name)
    fun moveDocument(id: String, folderId: String?) = docs.moveDocument(id, folderId)
    fun setDocumentTags(id: String, tags: List<String>) = docs.setDocumentTags(id, tags)
    fun removeDocumentDownload(id: String) = docs.removeDocumentDownload(id)
    fun downloadFolderOffline(id: String) = docs.downloadFolderOffline(id)
    fun removeFolderDownload(id: String) = docs.removeFolderDownload(id)
    fun exportFolder(id: String) = docs.exportFolder(id)
    fun uploadDocument(
        uri: android.net.Uri,
        folderId: String?,
        suggestedName: String? = null,
        onDone: () -> Unit = { },
    ) = docs.uploadDocument(uri, folderId, suggestedName, onDone)

    fun createTextDocument(folderId: String?, name: String, onCreated: (String) -> Unit) =
        docs.createTextDocument(folderId, name, onCreated)

    fun loadTextDocument(
        id: String,
        onLoaded: (String) -> Unit,
        onError: (String) -> Unit = { },
    ) = docs.loadTextDocument(id, onLoaded, onError)

    fun saveTextDocument(
        id: String,
        text: String,
        onSaved: () -> Unit,
        onError: (String) -> Unit = { },
    ) = docs.saveTextDocument(id, text, onSaved, onError)

    fun downloadDocument(id: String, onReady: (File) -> Unit) = docs.downloadDocument(id, onReady)
    fun restoreDocument(id: String) = docs.restoreDocument(id)
    fun restoreFolder(id: String) = docs.restoreFolder(id)
    fun emptyTrash() = docs.emptyTrash()

    // --- Синхронизация и подключение ---

    val conflicts = syncCtl.conflicts
    val conflictCount = syncCtl.conflictCount
    val syncing: StateFlow<Boolean> = syncCtl.syncing
    val syncState = syncCtl.syncState
    val syncError = syncCtl.syncError
    val connectError = syncCtl.connectError
    val userMessage = syncCtl.userMessage
    val joinPeek = syncCtl.joinPeek
    val joinQr = syncCtl.joinQr
    val peeking: StateFlow<Boolean> = syncCtl.peeking

    /** Сервер отвечает на health: null — не проверено, true/false — доступен/нет. */
    val serverOnline: StateFlow<Boolean?> = syncCtl.serverOnline

    fun refreshServerStatus() = syncCtl.refreshServerStatus()
    fun loadJoinQr() = syncCtl.loadJoinQr()
    fun clearJoinQr() = syncCtl.clearJoinQr()

    fun connectServer(serverUrl: String, inviteCode: String) =
        syncCtl.connectServer(currentMember.value, serverUrl, inviteCode)

    /** Первый запуск на новом телефоне: подключиться к семье по коду. */
    fun joinFamily(
        name: String,
        serverUrl: String,
        inviteCode: String,
        existingMemberId: String? = null,
    ) = syncCtl.joinFamily(name, serverUrl, inviteCode, existingMemberId)

    /** Семья по коду из настроек: показать, кто уже есть, чтобы подключиться «как я». */
    fun peekServer(serverUrl: String, inviteCode: String) = syncCtl.peekServer(serverUrl, inviteCode)
    fun resetServerPeek() = syncCtl.resetServerPeek()
    fun peekFamily(serverUrl: String, inviteCode: String) = syncCtl.peekFamily(serverUrl, inviteCode)
    fun resetJoinPeek() = syncCtl.resetJoinPeek()

    fun connectServerAs(serverUrl: String, inviteCode: String, memberId: String) =
        syncCtl.connectServerAs(serverUrl, inviteCode, memberId)

    fun syncQuietly(trigger: String) = syncCtl.syncQuietly(trigger)
    fun syncOnResume() = syncCtl.syncOnResume()
    fun syncOnScreenOpen(route: String) = syncCtl.syncOnScreenOpen(route)
    fun syncNow() = syncCtl.syncNow()
    fun resolveConflict(id: String, useMine: Boolean) = syncCtl.resolveConflict(id, useMine)
    fun resolveConflictMerged(id: String, mergedJson: String) =
        syncCtl.resolveConflictMerged(id, mergedJson)

    fun showMessage(text: String) = syncCtl.showMessage(text)
    fun clearSyncError() = syncCtl.clearSyncError()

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

    init {
        scope.launch { membersCtl.rebindIfPending() }
        scope.launch { repo.ensureCategories() }
        scope.launch { calendarCtl.refreshRemindersNow() }
        // Снимок камеры удаляется после загрузки; если загрузку прервали —
        // файл остался бы в cache навсегда. Раз в сутки чистим старое.
        scope.launch(Dispatchers.IO) {
            runCatching {
                val dir = File(getApplication<android.app.Application>().cacheDir, "camera")
                val floor = System.currentTimeMillis() - 24 * 60 * 60 * 1000
                dir.listFiles()?.filter { it.lastModified() < floor }?.forEach { it.delete() }
            }
        }
    }
}
