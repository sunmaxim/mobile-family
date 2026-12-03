package ru.ite.family.data.sync

import java.net.URI
import java.net.URLDecoder

/** Данные из QR страницы подключения: family://join?server=…&code=…[&member=…]. */
data class JoinQr(
    val serverUrl: String,
    val inviteCode: String,
    val memberId: String? = null,
)

object JoinQrParser {
    private const val SCHEME = "family"
    private const val HOST = "join"

    fun parse(raw: String): JoinQr? {
        val uri = runCatching { URI(raw.trim()) }.getOrNull() ?: return null
        if (!uri.scheme.equals(SCHEME, ignoreCase = true)) return null
        if (!uri.host.equals(HOST, ignoreCase = true)) return null
        val params = parseQuery(uri.rawQuery ?: return null)
        val server = normalizeServerUrl(params["server"].orEmpty())
        if (server.isEmpty()) return null
        val code = params["code"]?.trim().orEmpty()
        if (code.isEmpty()) return null
        val member = params["member"]?.trim()?.takeIf { it.isNotEmpty() }
        return JoinQr(serverUrl = server, inviteCode = code, memberId = member)
    }

    private fun parseQuery(query: String): Map<String, String> =
        query.split('&').mapNotNull { part ->
            if (part.isEmpty()) return@mapNotNull null
            val index = part.indexOf('=')
            if (index < 0) return@mapNotNull null
            val key = decode(part.substring(0, index))
            val value = decode(part.substring(index + 1))
            key to value
        }.toMap()

    private fun decode(value: String): String =
        runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
}
