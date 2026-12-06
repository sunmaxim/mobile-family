package ru.ite.family.data.logs

import android.content.Context
import java.io.File
import org.json.JSONObject

data class ClientLogEntry(
    val level: String,
    val tag: String,
    val message: String,
    val stacktrace: String?,
    val context: String?,
    val createdAt: Long,
)

/**
 * Критичные логи приложения: только ошибки и краши.
 *
 * Пишем в файл, а не в Room: обработчик необработанного исключения должен успеть
 * сохранить запись до смерти процесса, без корутин и блокировок БД. Файл — кольцо
 * на 200 записей / 512 КБ; успешно отправленное удаляем.
 */
class ClientLogs(context: Context) {
    private val file = File(context.filesDir, FILE_NAME)
    private val lock = Any()

    fun error(tag: String, message: String, throwable: Throwable? = null, context: String? = null) {
        append(
            ClientLogEntry(
                level = "error",
                tag = tag.take(80),
                message = message.ifBlank { throwable?.message ?: "Ошибка" }.take(4000),
                stacktrace = throwable?.stackTraceToString()?.take(20000),
                context = context?.take(20000),
                createdAt = System.currentTimeMillis(),
            ),
        )
    }

    fun crash(thread: Thread, throwable: Throwable) {
        append(
            ClientLogEntry(
                level = "crash",
                tag = "crash",
                message = (throwable.message ?: throwable.javaClass.simpleName).take(4000),
                stacktrace = throwable.stackTraceToString().take(20000),
                context = "thread=${thread.name}",
                createdAt = System.currentTimeMillis(),
            ),
        )
    }

    fun pending(limit: Int = 50): List<ClientLogEntry> = synchronized(lock) {
        readLines().take(limit)
    }

    fun ack(count: Int) = synchronized(lock) {
        if (count <= 0) return@synchronized
        val keep = readLines().drop(count)
        rewrite(keep)
    }

    private fun append(entry: ClientLogEntry) = synchronized(lock) {
        runCatching {
            file.parentFile?.mkdirs()
            val json = JSONObject()
                .put("level", entry.level)
                .put("tag", entry.tag)
                .put("message", entry.message)
                .put("stacktrace", entry.stacktrace)
                .put("context", entry.context)
                .put("createdAt", entry.createdAt)
            file.appendText(json.toString() + "\n")
            trimIfNeeded()
        }
    }

    private fun trimIfNeeded() {
        val lines = readLines()
        if (lines.size <= MAX_ENTRIES && file.length() <= MAX_BYTES) return
        rewrite(lines.takeLast(MAX_ENTRIES / 2))
    }

    private fun readLines(): List<ClientLogEntry> {
        if (!file.exists()) return emptyList()
        return runCatching {
            file.readLines().mapNotNull { line ->
                if (line.isBlank()) return@mapNotNull null
                runCatching {
                    val json = JSONObject(line)
                    ClientLogEntry(
                        level = json.optString("level", "error"),
                        tag = json.optString("tag", ""),
                        message = json.optString("message", ""),
                        stacktrace = json.optString("stacktrace").takeIf { it.isNotBlank() },
                        context = json.optString("context").takeIf { it.isNotBlank() },
                        createdAt = json.optLong("createdAt", System.currentTimeMillis()),
                    )
                }.getOrNull()
            }
        }.getOrDefault(emptyList())
    }

    private fun rewrite(lines: List<ClientLogEntry>) {
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(
                lines.joinToString("\n") { entry ->
                    JSONObject()
                        .put("level", entry.level)
                        .put("tag", entry.tag)
                        .put("message", entry.message)
                        .put("stacktrace", entry.stacktrace)
                        .put("context", entry.context)
                        .put("createdAt", entry.createdAt)
                        .toString()
                } + if (lines.isEmpty()) "" else "\n",
            )
        }
    }

    private companion object {
        const val FILE_NAME = "client_logs.jsonl"
        const val MAX_ENTRIES = 200
        const val MAX_BYTES = 512 * 1024L
    }
}
