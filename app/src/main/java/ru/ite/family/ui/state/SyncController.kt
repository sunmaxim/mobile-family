package ru.ite.family.ui.state

import android.app.Application
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.ite.family.AppContainer
import ru.ite.family.data.FamilyRepository
import ru.ite.family.data.local.SyncConflictEntity
import ru.ite.family.data.local.SyncStateEntity
import ru.ite.family.data.logs.ClientLogs
import ru.ite.family.data.sync.JoinMember
import ru.ite.family.data.sync.PeekResponse
import ru.ite.family.data.sync.SyncManager
import ru.ite.family.data.sync.SyncScheduler
import ru.ite.family.data.sync.SyncThrottle
import ru.ite.family.ui.JoinQrState
import ru.ite.family.ui.syncErrorMessage

/**
 * Синхронизация, подключение к серверу и конфликты. Сюда же сходятся общие для
 * экранов вещи: плашка [userMessage] и постановка выгрузки в очередь.
 */
internal class SyncController(
    repo: FamilyRepository,
    sync: SyncManager,
    scope: CoroutineScope,
    app: Application,
    logs: ClientLogs,
    private val container: AppContainer,
    private val stateStore: SyncStateStore,
    private val selectMember: (String) -> Unit,
    private val rebindIfPending: suspend () -> Unit,
    private val refreshReminders: suspend () -> Unit,
) : ControllerBase(
    repo = repo,
    sync = sync,
    scope = scope,
    app = app,
    logs = logs,
    onMessage = { },
    requestSync = { },
) {

    val conflicts: StateFlow<List<SyncConflictEntity>> = sync.conflicts
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val conflictCount: StateFlow<Int> = sync.conflictCount
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), 0)

    private val _syncing = MutableStateFlow(false)
    val syncing: StateFlow<Boolean> = _syncing

    private val autoSyncThrottle = SyncThrottle()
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

    val syncState: StateFlow<SyncStateEntity?> = stateStore.state

    /** Сервер отвечает на health: null — не проверено, true/false — доступен/нет. */
    val serverOnline: StateFlow<Boolean?> = container.serverOnline

    private val _joinPeek = MutableStateFlow<PeekResponse?>(null)
    val joinPeek: StateFlow<PeekResponse?> = _joinPeek

    private val _peeking = MutableStateFlow(false)
    val peeking: StateFlow<Boolean> = _peeking

    private val _joinQr = MutableStateFlow(JoinQrState())
    val joinQr: StateFlow<JoinQrState> = _joinQr

    init {
        scope.launch { sync.stateFlow().collect { stateStore.update(it) } }
    }

    fun showMessage(text: String) {
        _userMessage.tryEmit(text)
    }

    fun clearSyncError() {
        _syncError.value = null
    }

    fun refreshServerStatus() {
        scope.launch { container.refreshServerStatus() }
    }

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

    /** Подключить текущий телефон (с текущим участником) к серверу и выгрузить локальные данные. */
    fun connectServer(member: ru.ite.family.data.local.MemberEntity?, serverUrl: String, inviteCode: String) {
        if (member == null) return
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
                stateStore.update(sync.state())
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
                stateStore.update(sync.state())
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
                stateStore.update(sync.state())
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
                refreshReminders()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                container.setServerOnline(false)
                // Пишем не чаще раза в пять минут: при недоступном сервере
                // переходы по разделам иначе забьют кольцо логов.
                val now = System.currentTimeMillis()
                if (now - lastQuietSyncErrorAt > 5 * 60_000) {
                    lastQuietSyncErrorAt = now
                    logs.error(
                        "sync",
                        "Тихая синхронизация не прошла",
                        error,
                        "trigger=$trigger",
                    )
                }
            } finally {
                quietSyncRunning = false
                stateStore.update(sync.state())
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
                logs.error("sync", "Синхронизация не прошла", error, "syncNow")
                _syncError.value = syncErrorMessage(error)
            } finally {
                _syncing.value = false
                stateStore.update(sync.state())
                refreshReminders()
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
            stateStore.update(sync.state())
        }
    }

    fun resolveConflictMerged(id: String, mergedJson: String) {
        scope.launch {
            runCatching { sync.resolveConflictMerged(id, mergedJson) }
                .onSuccess { _userMessage.tryEmit("Версии объединены") }
                .onFailure {
                    _userMessage.tryEmit(it.message ?: "Не удалось объединить версии")
                }
            stateStore.update(sync.state())
        }
    }

    /**
     * После правки ставим фоновую задачу: она выгрузит изменения, даже если
     * приложение закроют. Накопленное до неё выгрузит и любой тихий синк —
     * он всегда начинается с push.
     */
    fun scheduleSync() {
        if (sync.isConnected()) SyncScheduler.requestNow(app)
    }
}
