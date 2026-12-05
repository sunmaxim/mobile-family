package ru.ite.family

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Правило блокировки при возврате в приложение (BR-005 R11): запираем, если экран
 * гас, телефон заблокировали. Возврат из системного пикера файлов экран не гасит —
 * сеанс работы не прерывается (FIX-15). Гашение по таймеру должно вести себя так же,
 * как кнопкой питания (FIX-32).
 */
class LockPolicyTest {

    @Test
    fun `экран гас — при возврате просим PIN`() {
        assertTrue(shouldLockOnForeground(protectionEnabled = true, alreadyLocked = false, screenWasOff = true))
    }

    @Test
    fun `вернулись из пикера файлов — не блокируем`() {
        assertFalse(shouldLockOnForeground(protectionEnabled = true, alreadyLocked = false, screenWasOff = false))
    }

    @Test
    fun `защита выключена — не блокируем`() {
        assertFalse(shouldLockOnForeground(protectionEnabled = false, alreadyLocked = false, screenWasOff = true))
    }

    @Test
    fun `уже заблокировано — повторно не трогаем`() {
        assertFalse(shouldLockOnForeground(protectionEnabled = true, alreadyLocked = true, screenWasOff = true))
    }
}
