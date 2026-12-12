package ru.ite.family.ui.state

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import ru.ite.family.data.local.SyncStateEntity

/**
 * Состояние подключения, общее для контроллеров: им пользуются синк (обновляет)
 * и участники (решают, спрашивать ли «кто вы»).
 */
internal class SyncStateStore {
    private val _state = MutableStateFlow<SyncStateEntity?>(null)
    val state: StateFlow<SyncStateEntity?> = _state

    fun update(value: SyncStateEntity?) {
        _state.value = value
    }
}
