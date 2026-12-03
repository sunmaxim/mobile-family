package ru.ite.family.data.sync

import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class ApiException(val code: Int, message: String) : IOException(message)

/**
 * HTTP-клиент API семьи. URL сервера хранится без завершающего слэша.
 */
class FamilyApi(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build(),
    val json: Json = Json {
        ignoreUnknownKeys = true
        // null-поля должны уходить на сервер: иначе «Убрать фото» (avatar = null)
        // и очистка дат/времени не доезжают — kotlinx их просто пропускает.
        explicitNulls = true
        encodeDefaults = true
    },
) {
    private val contentType = "application/json".toMediaType()

    suspend fun join(serverUrl: String, request: JoinRequest): JoinResponse =
        post("$serverUrl/api/v1/join", json.encodeToString(request)) { body ->
            json.decodeFromString<JoinResponse>(body)
        }

    suspend fun peek(serverUrl: String, inviteCode: String): PeekResponse =
        post("$serverUrl/api/v1/join/peek", json.encodeToString(PeekRequest(inviteCode))) { body ->
            json.decodeFromString<PeekResponse>(body)
        }

    suspend fun pull(serverUrl: String, token: String, since: Long): PullResponse =
        get("$serverUrl/api/v1/sync?since=$since&limit=200", token)

    suspend fun push(serverUrl: String, token: String, changes: List<ChangeDto>): PushResponse =
        post("$serverUrl/api/v1/sync", json.encodeToString(PushRequest(changes)), token) { body ->
            json.decodeFromString<PushResponse>(body)
        }

    private suspend fun get(url: String, token: String?): PullResponse = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url(url).get()
        if (token != null) builder.header("Authorization", "Bearer $token")
        execute(builder.build()) { body -> json.decodeFromString<PullResponse>(body) }
    }

    private suspend fun <T> post(
        url: String,
        body: String,
        token: String? = null,
        parse: (String) -> T,
    ): T = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url(url).post(body.toRequestBody(contentType))
        if (token != null) builder.header("Authorization", "Bearer $token")
        execute(builder.build(), parse)
    }

    private fun <T> execute(request: Request, parse: (String) -> T): T {
        client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val detail = text.take(300)
                throw ApiException(response.code, "HTTP ${response.code}: $detail")
            }
            return parse(text)
        }
    }
}

fun normalizeServerUrl(raw: String): String {
    var url = raw.trim().trimEnd('/')
    if (url.isEmpty()) return url
    if (!url.startsWith("http://") && !url.startsWith("https://")) url = "http://$url"
    return url
}
