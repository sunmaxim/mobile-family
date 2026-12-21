package ru.ite.family.util

/** Ссылка в тексте TXT: диапазон [start, end) и сам адрес. */
data class TextLink(val start: Int, val end: Int, val url: String)

private val URL_REGEX = Regex("""https?://[^\s<>"'`]+""")
private const val TRAILING_ALWAYS = ".,;:!?»”…]}'\""

/**
 * Находит http(s)-ссылки в обычном тексте для режима просмотра.
 * Хвостовая пунктуация предложения в адрес не входит; закрывающая скобка
 * отбрасывается, только если парной открывающей в ссылке нет.
 */
internal fun findTextLinks(text: String): List<TextLink> {
    if (text.isEmpty()) return emptyList()
    val result = mutableListOf<TextLink>()
    for (match in URL_REGEX.findAll(text)) {
        val start = match.range.first
        var end = match.range.last + 1
        while (end > start) {
            val ch = text[end - 1]
            val drop = when {
                ch in TRAILING_ALWAYS -> true
                ch == ')' -> {
                    val slice = text.substring(start, end)
                    slice.count { it == ')' } > slice.count { it == '(' }
                }
                else -> false
            }
            if (!drop) break
            end -= 1
        }
        val url = text.substring(start, end)
        val scheme = url.indexOf("://")
        if (scheme <= 0) continue
        val host = url.substring(scheme + 3)
        if (host.isEmpty()) continue
        result += TextLink(start, end, url)
    }
    return result
}
