package ru.ite.family.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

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
