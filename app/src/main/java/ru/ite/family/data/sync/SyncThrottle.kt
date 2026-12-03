package ru.ite.family.data.sync

/**
 * Не чаще одного запроса за интервал: экран может несколько раз подряд
 * уйти в фон и вернуться (диалоги, поворот), а сервер дёргать незачем.
 */
class SyncThrottle(private val intervalMs: Long = 60_000L) {
    private var lastAllowedAt: Long? = null

    fun tryAcquire(now: Long): Boolean {
        val last = lastAllowedAt
        if (last != null && now - last < intervalMs) return false
        lastAllowedAt = now
        return true
    }
}
