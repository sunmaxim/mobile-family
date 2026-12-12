package ru.ite.family.ui.state

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.ite.family.AppContainer
import ru.ite.family.data.FamilyRepository
import ru.ite.family.data.local.CategoryEntity
import ru.ite.family.data.local.MemberEntity
import ru.ite.family.data.local.SyncStateEntity
import ru.ite.family.data.logs.ClientLogs
import ru.ite.family.data.sync.SyncManager
import ru.ite.family.ui.needsMemberPick
import ru.ite.family.ui.theme.ThemeMode

/** Семья: участники, «кто я», категории и тема оформления. */
internal class MembersController(
    repo: FamilyRepository,
    sync: SyncManager,
    scope: CoroutineScope,
    app: Application,
    logs: ClientLogs,
    onMessage: (String) -> Unit,
    requestSync: () -> Unit,
    private val container: AppContainer,
    private val syncState: StateFlow<SyncStateEntity?>,
) : ControllerBase(repo, sync, scope, app, logs, onMessage, requestSync) {

    val members: StateFlow<List<MemberEntity>?> = repo.members
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)

    val adults: StateFlow<List<MemberEntity>> = repo.adults
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val categories: StateFlow<List<CategoryEntity>> = repo.categories
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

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
        combine(currentMemberId, members, syncState) { id, list, state ->
            val ids = list.orEmpty().filter { it.deletedAt == null }.map { it.id }
            needsMemberPick(id, ids, connected = !state?.serverUrl.isNullOrBlank())
        }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), false)

    init {
        // Удалили текущего участника на другом телефоне — выбираем первого взрослого.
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
            requestSync()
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
                ru.ite.family.util.avatarToBase64(app, uri)
            } ?: return@launch
            repo.setMemberAvatar(id, avatar)
            requestSync()
        }
    }

    fun deleteMember(id: String) {
        if (id == currentMemberId.value) {
            onMessage("Себя из семьи убрать нельзя")
            return
        }
        scope.launch {
            repo.deleteMember(id)
            if (currentMemberId.value == id) {
                adults.value.firstOrNull { it.id != id }?.let { selectMember(it.id) }
            }
            requestSync()
        }
    }

    /** Выбрать себя и перепривязать к этому участнику устройство на сервере. */
    fun bindSelf(memberId: String) {
        selectMember(memberId)
        if (!sync.isConnected()) return
        container.setPendingRebindMemberId(memberId)
        scope.launch { rebindIfPending() }
    }

    /** Привязка могла не пройти без сети — повторяем при следующем запуске. */
    internal suspend fun rebindIfPending() {
        val memberId = container.pendingRebindMemberId() ?: return
        if (!sync.isConnected()) return
        runCatching { sync.rebindMember(memberId) }
            .onSuccess { container.setPendingRebindMemberId(null) }
            .onFailure {
                onMessage("Привязка к участнику не прошла — повторим при связи")
            }
    }
}
