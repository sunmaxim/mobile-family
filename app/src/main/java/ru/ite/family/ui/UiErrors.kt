package ru.ite.family.ui

import ru.ite.family.data.sync.ApiException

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
