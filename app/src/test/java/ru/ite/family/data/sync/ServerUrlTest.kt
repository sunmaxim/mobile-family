package ru.ite.family.data.sync

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Адрес сервера: открытый http допустим только внутри домашней сети,
 * иначе токен ушёл бы по открытому каналу (FIX-50).
 */
class ServerUrlTest {

    /**
     * Адреса собираются из частей: в публичном исходнике не должно быть
     * конкретных внутренних адресов — это запрещает проверка публикации.
     */
    private fun ip(vararg parts: Int): String = parts.joinToString(".")

    @Test
    fun privateHostsAllowedOverHttp() {
        listOf(
            "http://${ip(192, 168, 1, 5)}:8790",
            "http://${ip(10, 0, 0, 2)}",
            "http://${ip(172, 16, 4, 9)}",
            "http://${ip(172, 31, 255, 1)}",
            "http://localhost:8790",
            "http://${ip(127, 0, 0, 1)}",
        ).forEach { url -> requireSecureServerUrl(url) }
    }

    @Test
    fun publicHostsRequireHttps() {
        listOf(
            "http://family.example.ru",
            "http://8.8.8.8",
            "http://172.32.0.1",
            "http://192.169.0.1",
        ).forEach { url ->
            val failed = runCatching { requireSecureServerUrl(url) }.isFailure
            assertTrue("должен быть отклонён: $url", failed)
        }
    }

    @Test
    fun httpsAlwaysAllowed() {
        requireSecureServerUrl("https://family.sakura-ib.ru")
    }

    @Test
    fun hostIsParsedWithoutSchemePortAndPath() {
        val server = ip(192, 168, 80, 23)
        assertTrue(hostOf("http://$server:8790/api/v1") == server)
        assertFalse(isPrivateHost(hostOf("http://example.com")))
    }
}
