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
        explicitNulls = false
        encodeDefaults = true
    },
) {
    private val contentType = "application/json".toMediaType()

    suspend fun join(serverUrl: String, request: JoinRequest): JoinResponse =
        postJoin("$serverUrl/api/v1/join", json.encodeToString(request))

    suspend fun pull(serverUrl: String, token: String, since: Long): PullResponse =
        get("$serverUrl/api/v1/sync?since=$since&limit=200", token)

    suspend fun push(serverUrl: String, token: String, changes: List<ChangeDto>): PushResponse =
        postPush("$serverUrl/api/v1/sync", token, json.encodeToString(PushRequest(changes)))

    private suspend fun get(url: String, token: String?): PullResponse = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url(url).get()
        if (token != null) builder.header("Authorization", "Bearer $token")
        execute(builder.build()) { body -> json.decodeFromString<PullResponse>(body) }
    }

    private suspend fun postJoin(url: String, body: String): JoinResponse =
        withContext(Dispatchers.IO) {
            val builder = Request.Builder().url(url).post(body.toRequestBody(contentType))
            execute(builder.build()) { text -> json.decodeFromString<JoinResponse>(text) }
        }

    private suspend fun postPush(url: String, token: String, body: String): PushResponse =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .post(body.toRequestBody(contentType))
                .build()
            execute(request) { text -> json.decodeFromString<PushResponse>(text) }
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
