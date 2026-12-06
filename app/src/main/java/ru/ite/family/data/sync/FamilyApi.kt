package ru.ite.family.data.sync

import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class ApiException(val code: Int, message: String) : IOException(message)

/**
 * HTTP-клиент API семьи. URL сервера хранится без завершающего слэша.
 */
class FamilyApi(
    client: OkHttpClient = OkHttpClient.Builder()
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
    deviceKey: String? = null,
    appVersion: String? = null,
) {
    // Ключ установки едет с каждым запросом: сервер привязывает его к текущей
    // сессии, чтобы после обновления приложения телефон стал одним устройством
    // без повторного подключения (Q-27). Версия — для админки (C4).
    private val client: OkHttpClient = client.newBuilder()
        .addInterceptor { chain ->
            val builder = chain.request().newBuilder()
            if (!deviceKey.isNullOrBlank()) builder.header("X-Device-Key", deviceKey)
            if (!appVersion.isNullOrBlank()) builder.header("X-App-Version", appVersion)
            chain.proceed(builder.build())
        }
        .build()

    private val contentType = "application/json".toMediaType()

    suspend fun join(serverUrl: String, request: JoinRequest): JoinResponse =
        post("$serverUrl/api/v1/join", json.encodeToString(request)) { body ->
            json.decodeFromString<JoinResponse>(body)
        }

    suspend fun peek(serverUrl: String, inviteCode: String): PeekResponse =
        post("$serverUrl/api/v1/join/peek", json.encodeToString(PeekRequest(inviteCode))) { body ->
            json.decodeFromString<PeekResponse>(body)
        }

    /** QR для подключения нового телефона: ссылку отдаёт сервер подключённому устройству. */
    suspend fun joinLink(serverUrl: String, token: String): JoinLinkResponse =
        get("$serverUrl/api/v1/join/link", token) { body ->
            json.decodeFromString<JoinLinkResponse>(body)
        }

    /** Сервер отвечает? Короткий запрос без токена — для индикатора «онлайн/офлайн». */
    /** Привязать это устройство к другому участнику: данные на сервере не трогаем. */
    suspend fun rebindDevice(serverUrl: String, token: String, memberId: String): Unit =
        post(
            "$serverUrl/api/v1/device/member",
            json.encodeToString(DeviceMemberRequest(memberId)),
            token,
        ) { }

    suspend fun health(serverUrl: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder().url("$serverUrl/api/v1/health").get().build()
            client.newCall(request).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    suspend fun pull(serverUrl: String, token: String, since: Long): PullResponse =
        get("$serverUrl/api/v1/sync?since=$since&limit=200", token) { body ->
            json.decodeFromString<PullResponse>(body)
        }

    suspend fun push(serverUrl: String, token: String, changes: List<ChangeDto>): PushResponse =
        post("$serverUrl/api/v1/sync", json.encodeToString(PushRequest(changes)), token) { body ->
            json.decodeFromString<PushResponse>(body)
        }

    /** Отправка критичных логов (только ошибки/краши). */
    suspend fun pushClientLogs(
        serverUrl: String,
        token: String,
        logs: List<ClientLogDto>,
    ): ClientLogsResponse =
        post(
            "$serverUrl/api/v1/client-logs",
            json.encodeToString(ClientLogsRequest(logs)),
            token,
        ) { body -> json.decodeFromString<ClientLogsResponse>(body) }

    suspend fun uploadAttachment(
        serverUrl: String,
        token: String,
        eventId: String,
        attachmentId: String,
        filename: String,
        contentType: String,
        bytes: ByteArray,
    ): AttachmentDto = withContext(Dispatchers.IO) {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "file",
                filename,
                bytes.toRequestBody(contentType.toMediaType()),
            )
            .build()
        val request = Request.Builder()
            .url("$serverUrl/api/v1/events/$eventId/attachments?attachment_id=$attachmentId")
            .header("Authorization", "Bearer $token")
            .post(body)
            .build()
        execute(request) { text -> json.decodeFromString<AttachmentDto>(text) }
    }

    suspend fun downloadAttachment(
        serverUrl: String,
        token: String,
        attachmentId: String,
    ): ByteArray = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("$serverUrl/api/v1/attachments/$attachmentId")
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw ApiException(response.code, "HTTP ${response.code}: не удалось скачать файл")
            }
            response.body?.bytes() ?: ByteArray(0)
        }
    }

    suspend fun deleteAttachment(serverUrl: String, token: String, attachmentId: String) =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url("$serverUrl/api/v1/attachments/$attachmentId")
                .header("Authorization", "Bearer $token")
                .delete()
                .build()
            execute(request) { }
        }

    suspend fun uploadDocument(
        serverUrl: String,
        token: String,
        documentId: String,
        folderId: String?,
        name: String,
        mime: String,
        filename: String,
        tags: List<String>,
        bytes: ByteArray,
    ): DocumentDto = withContext(Dispatchers.IO) {
        val builder = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("file", filename, bytes.toRequestBody(mime.toMediaType()))
            .addFormDataPart("document_id", documentId)
            .addFormDataPart("name", name)
        if (folderId != null) builder.addFormDataPart("folder_id", folderId)
        if (tags.isNotEmpty()) builder.addFormDataPart("tags", tags.joinToString(","))
        val request = Request.Builder()
            .url("$serverUrl/api/v1/documents")
            .header("Authorization", "Bearer $token")
            .post(builder.build())
            .build()
        execute(request) { text -> json.decodeFromString<DocumentDto>(text) }
    }

    suspend fun downloadDocument(
        serverUrl: String,
        token: String,
        documentId: String,
    ): ByteArray = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("$serverUrl/api/v1/documents/$documentId/file")
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw ApiException(response.code, "HTTP ${response.code}: не удалось скачать файл")
            }
            response.body?.bytes() ?: ByteArray(0)
        }
    }

    suspend fun restoreDocument(
        serverUrl: String,
        token: String,
        documentId: String,
    ): DocumentDto = post("$serverUrl/api/v1/documents/$documentId/restore", "{}", token) { body ->
        json.decodeFromString<DocumentDto>(body)
    }

    suspend fun restoreFolder(
        serverUrl: String,
        token: String,
        folderId: String,
    ): FolderDto = post("$serverUrl/api/v1/folders/$folderId/restore", "{}", token) { body ->
        json.decodeFromString<FolderDto>(body)
    }

    suspend fun emptyTrash(serverUrl: String, token: String) = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("$serverUrl/api/v1/documents/trash")
            .header("Authorization", "Bearer $token")
            .delete()
            .build()
        execute(request) { }
    }

    private suspend fun <T> get(
        url: String,
        token: String?,
        parse: (String) -> T,
    ): T = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url(url).get()
        if (token != null) builder.header("Authorization", "Bearer $token")
        execute(builder.build(), parse)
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
