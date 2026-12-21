package ru.ite.family.util

import org.junit.Assert.assertEquals
import org.junit.Test

/** Ссылки в TXT для режима просмотра. */
class DocumentLinksTest {

    @Test
    fun findsHttpAndHttpsLinks() {
        val text = "Ссылка: https://example.com/a?x=1 и http://test.ru"
        val links = findTextLinks(text)
        assertEquals(2, links.size)
        assertEquals("https://example.com/a?x=1", links[0].url)
        assertEquals("https://example.com/a?x=1", text.substring(links[0].start, links[0].end))
        assertEquals("http://test.ru", links[1].url)
    }

    @Test
    fun stripsTrailingSentencePunctuation() {
        val links = findTextLinks("Смотри https://example.com/page. И ещё https://site.ru/test, ок")
        assertEquals(listOf("https://example.com/page", "https://site.ru/test"), links.map { it.url })
    }

    @Test
    fun keepsBalancedParentheses() {
        val links = findTextLinks("(https://en.wikipedia.org/wiki/Кот_(значения))")
        assertEquals("https://en.wikipedia.org/wiki/Кот_(значения)", links.single().url)
    }

    @Test
    fun ignoresPlainTextAndBrokenScheme() {
        assertEquals(emptyList<TextLink>(), findTextLinks("просто текст, example.com и https://"))
    }
}
