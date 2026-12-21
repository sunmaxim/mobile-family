package ru.ite.family.ui.state

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.ite.family.data.FamilyRepository
import ru.ite.family.data.local.DocumentEntity
import ru.ite.family.data.local.DocumentWithTags
import ru.ite.family.data.local.FolderEntity
import ru.ite.family.data.local.TagEntity
import ru.ite.family.data.logs.ClientLogs
import ru.ite.family.data.sync.SyncManager
import ru.ite.family.util.EXPORT_ROOT
import ru.ite.family.util.exportFileName
import ru.ite.family.util.exportSubtree
import ru.ite.family.util.extensionForMime
import ru.ite.family.util.isPlainText
import ru.ite.family.util.mimeForName
import ru.ite.family.util.saveDocumentToDownloads

/** Документы: папки, корзина, теги, загрузка и скачивание файлов. */
internal class DocumentsController(
    repo: FamilyRepository,
    sync: SyncManager,
    scope: CoroutineScope,
    app: Application,
    logs: ClientLogs,
    onMessage: (String) -> Unit,
    requestSync: () -> Unit,
) : ControllerBase(repo, sync, scope, app, logs, onMessage, requestSync) {

    val folders: StateFlow<List<FolderEntity>> = repo.folders
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val trashFolders: StateFlow<List<FolderEntity>> = repo.trashFolders
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val trashDocuments: StateFlow<List<DocumentWithTags>> = repo.trashDocuments
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val allDocuments: StateFlow<List<DocumentWithTags>> = repo.allDocuments
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val tags: StateFlow<List<TagEntity>> = repo.tags
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun documents(folderId: String?): Flow<List<DocumentWithTags>> = repo.documents(folderId)

    fun createFolder(parentId: String?, name: String) {
        scope.launch {
            runCatching { repo.createFolder(parentId, name) }
                .onFailure { onMessage(it.message ?: "Не удалось создать папку") }
            requestSync()
        }
    }

    fun renameFolder(id: String, name: String) {
        mutate("Не удалось переименовать папку") { repo.renameFolder(id, name) }
    }

    fun moveFolder(id: String, parentId: String?) {
        scope.launch {
            runCatching { repo.moveFolder(id, parentId) }
                .onFailure { onMessage(it.message ?: "Не удалось переместить папку") }
            requestSync()
        }
    }

    fun deleteFolder(id: String) {
        mutate("Не удалось удалить папку") { repo.deleteFolder(id) }
    }

    fun folderContentsCount(id: String, onCount: (Int, Int) -> Unit) {
        scope.launch {
            val (folders, files) = repo.folderContentsCount(id)
            onCount(folders, files)
        }
    }

    fun deleteDocument(id: String) {
        mutate("Не удалось удалить файл") { repo.deleteDocument(id) }
    }

    fun renameDocument(id: String, name: String) {
        mutate("Не удалось переименовать файл") { repo.renameDocument(id, name) }
    }

    fun moveDocument(id: String, folderId: String?) {
        mutate("Не удалось переместить файл") { repo.moveDocument(id, folderId) }
    }

    fun setDocumentTags(id: String, tags: List<String>) {
        mutate("Не удалось сохранить теги") { repo.setDocumentTags(id, tags) }
    }

    fun removeDocumentDownload(id: String) {
        scope.launch {
            withContext(Dispatchers.IO) {
                repo.documentItem(id)?.localPath?.let { path ->
                    runCatching { File(path).delete() }
                }
                repo.setDocumentPath(id, null)
            }
        }
    }

    /**
     * Скачать папку (со вложенными) для офлайна: каждый файл кладём во внутренний
     * каталог приложения и помечаем `localPath`, как при «Скачать для офлайна» у файла.
     * Уже скачанные пропускаем, ошибка одного файла не отменяет остальные.
     */
    fun downloadFolderOffline(folderId: String) {
        scope.launch {
            onMessage("Скачиваю папку для офлайна…")
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val subtree = exportSubtree(repo.activeFolders(), folderId)
                        ?: error("Папка не найдена")
                    var total = 0
                    var ready = 0
                    var downloaded = 0
                    var lastError: String? = null
                    for ((id, _) in subtree) {
                        for (document in repo.documentsInFolder(id)) {
                            total++
                            val cached = document.localPath
                                ?.let { File(it) }
                                ?.takeIf { it.exists() }
                            if (cached != null) {
                                ready++
                                continue
                            }
                            runCatching { cacheDocumentLocally(document) }
                                .onSuccess {
                                    ready++
                                    downloaded++
                                }
                                .onFailure { error ->
                                    lastError = error.message
                                    logs.error(
                                        "documents",
                                        "Не удалось скачать файл ${document.name} для офлайна",
                                        error,
                                        "folderOffline",
                                    )
                                }
                        }
                    }
                    FolderOfflineOutcome(total, ready, downloaded, lastError)
                }
            }
            result.onFailure { error ->
                logs.error("documents", "Не удалось скачать папку для офлайна", error, "folderOffline")
                onMessage(error.message ?: "Не удалось скачать папку для офлайна")
            }.onSuccess { outcome ->
                when {
                    outcome.total == 0 -> onMessage("В папке нет файлов")
                    outcome.ready == outcome.total && outcome.downloaded == 0 ->
                        onMessage("Все файлы папки уже доступны офлайн")
                    outcome.ready == outcome.total ->
                        onMessage("Папка доступна офлайн: файлов — ${outcome.downloaded}")
                    outcome.ready > 0 -> onMessage(
                        "Скачано для офлайна ${outcome.ready} из ${outcome.total}; " +
                            "остальные не скачались" +
                            (outcome.lastError?.let { ": $it" } ?: ""),
                    )
                    else -> onMessage(
                        "Не удалось скачать папку" +
                            (outcome.lastError?.let { ": $it" } ?: ""),
                    )
                }
            }
        }
    }

    /** Убрать офлайн-копии всех файлов папки (невыгруженные правки не трогаем). */
    fun removeFolderDownload(folderId: String) {
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val subtree = exportSubtree(repo.activeFolders(), folderId)
                        ?: error("Папка не найдена")
                    var removed = 0
                    var kept = 0
                    for ((id, _) in subtree) {
                        for (document in repo.documentsInFolder(id)) {
                            val path = document.localPath ?: continue
                            if (document.pendingUpload) {
                                kept++
                                continue
                            }
                            runCatching { File(path).delete() }
                            repo.setDocumentPath(document.id, null)
                            removed++
                        }
                    }
                    removed to kept
                }
            }
            result.onSuccess { (removed, kept) ->
                when {
                    removed > 0 && kept > 0 -> onMessage(
                        "Удалено с устройства файлов: $removed; ждут отправки — $kept",
                    )
                    removed > 0 -> onMessage("Удалено с устройства файлов: $removed")
                    kept > 0 -> onMessage("Невыгруженные файлы оставлены на устройстве: $kept")
                    else -> onMessage("На устройстве нет копий файлов папки")
                }
            }.onFailure { error ->
                logs.error(
                    "documents",
                    "Не удалось удалить офлайн-копии папки",
                    error,
                    "folderOffline",
                )
                onMessage(error.message ?: "Не удалось удалить копии папки")
            }
        }
    }

    /** Локальная копия документа: существующая или скачанная с сервера. */
    private suspend fun cacheDocumentLocally(document: DocumentEntity): File {
        document.localPath?.let { File(it) }?.takeIf { it.exists() }?.let { return it }
        val bytes = sync.downloadDocument(document.id)
        val dir = File(app.filesDir, "documents").apply { mkdirs() }
        // Расширение обязательно: Word/WPS не открывают DOCX/XLSX
        // без него, а ACTION_VIEW ориентируется на имя файла.
        val extension = extensionForMime(document.mime)
        val target = File(
            dir,
            if (extension.isBlank()) document.id else "${document.id}.$extension",
        )
        // Старая копия без расширения больше не нужна.
        File(dir, document.id).takeIf { it.exists() && it != target }?.delete()
        target.writeBytes(bytes)
        repo.setDocumentPath(document.id, target.absolutePath)
        return target
    }

    /**
     * Выгрузить папку (с вложенными) в `Downloads/Семья/<путь>`: файлы с расширением
     * по mime, без перезаписи одноимённых внутри выгрузки. Локальные копии берём с диска,
     * остальное — с сервера; ошибка одного файла не отменяет остальные.
     */
    fun exportFolder(folderId: String) {
        scope.launch {
            onMessage("Скачиваю папку…")
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val subtree = exportSubtree(repo.activeFolders(), folderId)
                        ?: error("Папка не найдена")
                    val rootPath = subtree.firstOrNull { it.first == folderId }?.second ?: ""
                    var total = 0
                    var saved = 0
                    var lastError: String? = null
                    val usedByDir = mutableMapOf<String, MutableSet<String>>()
                    for ((id, path) in subtree) {
                        for (document in repo.documentsInFolder(id)) {
                            total++
                            runCatching {
                                val bytes = document.localPath
                                    ?.let { File(it) }
                                    ?.takeIf { it.exists() }
                                    ?.readBytes()
                                    ?: sync.downloadDocument(document.id)
                                val used = usedByDir.getOrPut(path) { mutableSetOf() }
                                val fileName = exportFileName(document.name, document.mime, used)
                                saveDocumentToDownloads(app, path, fileName, document.mime, bytes)
                                saved++
                            }.onFailure { error ->
                                lastError = error.message
                                logs.error(
                                    "documents",
                                    "Не удалось сохранить документ ${document.name}",
                                    error,
                                    "export",
                                )
                            }
                        }
                    }
                    ExportOutcome(total, saved, rootPath, lastError)
                }
            }
            result.onFailure { error ->
                logs.error("documents", "Не удалось скачать папку", error, "export")
                onMessage(error.message ?: "Не удалось скачать папку")
            }.onSuccess { outcome ->
                val target = "Downloads/$EXPORT_ROOT/${outcome.rootPath}"
                when {
                    outcome.total == 0 -> onMessage("В папке нет файлов")
                    outcome.saved == outcome.total ->
                        onMessage("Сохранено файлов: ${outcome.saved} → $target")
                    outcome.saved > 0 ->
                        onMessage("Сохранено ${outcome.saved} из ${outcome.total}; остальные не скачались")
                    else -> onMessage(
                        "Не удалось скачать папку" +
                            (outcome.lastError?.let { ": $it" } ?: ""),
                    )
                }
            }
        }
    }

    fun uploadDocument(
        uri: Uri,
        folderId: String?,
        suggestedName: String? = null,
        onDone: () -> Unit = { },
    ) {
        scope.launch {
            val error = withContext(Dispatchers.IO) {
                runCatching {
                    val resolver = app.contentResolver
                    val displayName = resolver.query(
                        uri,
                        arrayOf(OpenableColumns.DISPLAY_NAME),
                        null,
                        null,
                        null,
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) cursor.getString(0) else null
                    } ?: "Документ"
                    var mime = resolver.getType(uri)
                    if (mime == null || mime == "application/octet-stream") {
                        mime = mimeForName(displayName)
                    }
                    if (mime == null) error("Только PDF, JPG, PNG, DOCX, XLSX или TXT")
                    val dir = File(app.filesDir, "documents_upload").apply { mkdirs() }
                    // Сервер сверяет расширение с MIME — расширение должно дожить до отправки.
                    val extension = displayName.substringAfterLast('.', "")
                        .ifBlank { extensionForMime(mime) }
                    val target = File(
                        dir,
                        java.util.UUID.randomUUID().toString() +
                            if (extension.isBlank()) "" else ".${extension.lowercase()}",
                    )
                    resolver.openInputStream(uri)?.use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    } ?: error("Не удалось прочитать файл")
                    // Снимок камеры лежит во временном каталоге: после копирования
                    // в files он не нужен (иначе cache растёт с каждой съёмкой).
                    if (uri.authority == "${app.packageName}.files") {
                        uri.path?.let { runCatching { File(it).delete() } }
                    }
                    if (target.length() > 10L * 1024 * 1024) {
                        target.delete()
                        error("Файл больше 10 МБ")
                    }
                    val name = suggestedName
                        ?: displayName.substringBeforeLast('.', displayName).ifBlank {
                            "Документ"
                        }
                    repo.addLocalDocument(
                        folderId = folderId,
                        name = name,
                        mime = mime,
                        size = target.length(),
                        localPath = target.absolutePath,
                    )
                    null
                }.getOrElse { it.message ?: "Не удалось добавить файл" }
            }
            if (error != null) onMessage(error) else {
                requestSync()
                onDone()
            }
        }
    }

    fun downloadDocument(id: String, onReady: (File) -> Unit) {
        scope.launch {
            val file = withContext(Dispatchers.IO) {
                runCatching {
                    val document = repo.documentItem(id) ?: error("Документ не найден")
                    cacheDocumentLocally(document)
                }.onFailure {
                    onMessage(it.message ?: "Не удалось скачать файл")
                }.getOrNull()
            }
            file?.let(onReady)
        }
    }

    /** Новый пустой TXT в текущей папке: локально, дальше редактор и синк. */
    fun createTextDocument(folderId: String?, name: String, onCreated: (String) -> Unit) {
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val clean = name.trim().take(200).ifBlank { "Новый файл" }
                    val dir = File(app.filesDir, "documents_local").apply { mkdirs() }
                    val local = File(dir, "text-${java.util.UUID.randomUUID()}.txt")
                    local.writeBytes(ByteArray(0))
                    repo.addLocalDocument(
                        folderId = folderId,
                        name = clean,
                        mime = "text/plain",
                        size = 0,
                        localPath = local.absolutePath,
                    )
                }
            }
            result.onSuccess { document ->
                requestSync()
                onCreated(document.id)
            }.onFailure { error ->
                logs.error("documents", "Не удалось создать текстовый файл", error, "createText")
                onMessage(error.message ?: "Не удалось создать файл")
            }
        }
    }

    /** Текст файла для редактора: локальная копия, иначе скачиваем с сервера. */
    fun loadTextDocument(
        id: String,
        onLoaded: (String) -> Unit,
        onError: (String) -> Unit = { },
    ) {
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val document = repo.documentItem(id) ?: error("Файл не найден")
                    if (!isPlainText(document.mime)) error("Файл не текстовый")
                    val local = document.localPath?.let { File(it) }?.takeIf { it.exists() }
                    val file = local ?: run {
                        val bytes = sync.downloadDocument(id)
                        val dir = File(app.filesDir, "documents").apply { mkdirs() }
                        val target = File(dir, "$id.txt")
                        target.writeBytes(bytes)
                        repo.setDocumentPath(id, target.absolutePath)
                        target
                    }
                    file.readBytes().toString(Charsets.UTF_8).removePrefix("\uFEFF")
                }
            }
            result.onSuccess(onLoaded).onFailure { error ->
                val message = error.message ?: "Не удалось открыть файл"
                logs.error("documents", "Не удалось открыть текстовый файл", error, "loadText")
                onMessage(message)
                onError(message)
            }
        }
    }

    /** Сохранить правку TXT: локальный файл, очередь выгрузки, синк. */
    fun saveTextDocument(
        id: String,
        text: String,
        onSaved: () -> Unit,
        onError: (String) -> Unit = { },
    ) {
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val document = repo.documentItem(id) ?: error("Файл не найден")
                    val bytes = text.toByteArray(Charsets.UTF_8)
                    if (bytes.size > 10 * 1024 * 1024) error("Файл больше 10 МБ")
                    val file = document.localPath?.let { File(it) }
                        ?: File(File(app.filesDir, "documents").apply { mkdirs() }, "$id.txt")
                    file.parentFile?.mkdirs()
                    file.writeBytes(bytes)
                    repo.markDocumentEdited(id, file.absolutePath, bytes.size.toLong())
                }
            }
            result.onSuccess {
                requestSync()
                onSaved()
            }.onFailure { error ->
                val message = error.message ?: "Не удалось сохранить файл"
                logs.error("documents", "Не удалось сохранить текстовый файл", error, "saveText")
                onMessage(message)
                onError(message)
            }
        }
    }

    fun restoreDocument(id: String) {
        mutate("Не удалось вернуть файл") { repo.restoreDocument(id) }
    }

    fun restoreFolder(id: String) {
        mutate("Не удалось вернуть папку") { repo.restoreFolder(id) }
    }

    fun emptyTrash() {
        // Очистка — единственная корзина-операция, которую делает сервер (удаляет
        // строки и блобы насовсем). Без связи говорим об этом по-человечески,
        // а не показываем текст исключения.
        if (!sync.isConnected()) {
            onMessage("Очистка корзины требует связи с сервером")
            return
        }
        scope.launch {
            runCatching { sync.emptyTrash() }
                .onFailure { onMessage(it.message ?: "Не удалось очистить корзину") }
        }
    }

}

private data class ExportOutcome(
    val total: Int,
    val saved: Int,
    val rootPath: String,
    val lastError: String?,
)

private data class FolderOfflineOutcome(
    val total: Int,
    val ready: Int,
    val downloaded: Int,
    val lastError: String?,
)
