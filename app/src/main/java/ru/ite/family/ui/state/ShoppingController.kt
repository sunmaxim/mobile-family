package ru.ite.family.ui.state

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.ite.family.data.FamilyRepository
import ru.ite.family.data.local.ShoppingCardWithItems
import ru.ite.family.data.logs.ClientLogs
import ru.ite.family.data.sync.SyncManager

/** Покупки: списки и пункты. */
internal class ShoppingController(
    repo: FamilyRepository,
    sync: SyncManager,
    scope: CoroutineScope,
    app: Application,
    logs: ClientLogs,
    onMessage: (String) -> Unit,
    requestSync: () -> Unit,
) : ControllerBase(repo, sync, scope, app, logs, onMessage, requestSync) {

    val cards: StateFlow<List<ShoppingCardWithItems>> = repo.cards
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun card(id: String): Flow<ShoppingCardWithItems?> = repo.card(id)

    fun createCard(title: String, onCreated: (String) -> Unit) {
        scope.launch {
            val id = repo.createCard(title)
            requestSync()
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
}
