package ru.ite.family.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.ite.family.data.sync.ApiException

class NeedsMemberPickTest {

    @Test
    fun `свой участник на месте — спрашивать нечего`() {
        assertFalse(needsMemberPick("a", listOf("a", "b"), connected = true))
    }

    @Test
    fun `участника удалили — надо выбрать себя`() {
        assertTrue(needsMemberPick("a", listOf("b", "c"), connected = true))
    }

    @Test
    fun `без подключения к серверу диалог не нужен`() {
        assertFalse(needsMemberPick(null, listOf("a"), connected = false))
    }

    @Test
    fun `пустая семья — это экран настройки, а не выбор себя`() {
        assertFalse(needsMemberPick(null, emptyList(), connected = true))
    }

    @Test
    fun `себя ещё не выбрали, но семья есть — спросить`() {
        assertTrue(needsMemberPick(null, listOf("a"), connected = true))
    }
}

class SyncErrorMessageTest {

    @Test
    fun `отозванный токен — говорим про устройство, а не про HTTP 401`() {
        assertEquals(
            "Устройство отозвано — подключите телефон заново",
            syncErrorMessage(ApiException(401, "HTTP 401: token revoked")),
        )
    }

    @Test
    fun `сетевая ошибка — нет связи с сервером`() {
        assertEquals("Нет связи с сервером", syncErrorMessage(java.io.IOException("timeout")))
    }

    @Test
    fun `прочая ошибка показывается своим текстом`() {
        assertEquals("Есть конфликты", syncErrorMessage(RuntimeException("Есть конфликты")))
    }
}
