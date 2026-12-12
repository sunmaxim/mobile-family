package ru.ite.family.ui.state

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import ru.ite.family.data.FamilyRepository
import ru.ite.family.data.logs.ClientLogs
import ru.ite.family.data.sync.SyncManager

/**
 * Общая часть доменных контроллеров: зависимости приходят явно, экранная VM
 * остаётся только фасадом. Домены не знают друг о друге — общение через
 * [onMessage] (плашка) и [requestSync] (поставить выгрузку в очередь).
 */
internal abstract class ControllerBase(
    protected val repo: FamilyRepository,
    protected val sync: SyncManager,
    protected val scope: CoroutineScope,
    protected val app: Application,
    protected val logs: ClientLogs,
    protected val onMessage: (String) -> Unit,
    protected val requestSync: () -> Unit,
) {

    /**
     * Мутация данных: исключение репозитория (БД, файлы) не должно ронять процесс —
     * `viewModelScope.launch` без обработчика убивает приложение. Ошибка уходит
     * в логи и плашкой, синк ставится в очередь в любом случае.
     */
    protected fun mutate(message: String, block: suspend () -> Unit) {
        scope.launch {
            runCatching { block() }.onFailure { error ->
                logs.error("ui", message, error, "mutate")
                onMessage(message)
            }
            requestSync()
        }
    }
}
