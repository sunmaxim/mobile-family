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
import ru.ite.family.data.local.DocumentWithTags
import ru.ite.family.data.local.FolderEntity
import ru.ite.family.data.local.TagEntity
import ru.ite.family.data.logs.ClientLogs
import ru.ite.family.data.sync.SyncManager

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
                    if (mime == null) error("Только PDF, JPG, PNG, DOCX или XLSX")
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
                    document.localPath?.let { File(it) }?.takeIf { it.exists() }?.let {
                        return@runCatching it
                    }
                    val bytes = sync.downloadDocument(id)
                    val dir = File(app.filesDir, "documents").apply { mkdirs() }
                    // Расширение обязательно: Word/WPS не открывают DOCX/XLSX
                    // без него, а ACTION_VIEW ориентируется на имя файла.
                    val extension = extensionForMime(document.mime)
                    val target = File(
                        dir,
                        if (extension.isBlank()) id else "$id.$extension",
                    )
                    // Старая копия без расширения больше не нужна.
                    File(dir, id).takeIf { it.exists() && it != target }?.delete()
                    target.writeBytes(bytes)
                    repo.setDocumentPath(id, target.absolutePath)
                    target
                }.onFailure {
                    onMessage(it.message ?: "Не удалось скачать файл")
                }.getOrNull()
            }
            file?.let(onReady)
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

    private fun extensionForMime(mime: String): String = when (mime) {
        "application/pdf" -> "pdf"
        "image/jpeg" -> "jpg"
        "image/png" -> "png"
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> "xlsx"
        else -> ""
    }

    private fun mimeForName(name: String): String? =
        when (name.substringAfterLast('.', "").lowercase()) {
            "pdf" -> "application/pdf"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            else -> null
        }
}
