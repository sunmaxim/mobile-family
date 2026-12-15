package ru.ite.family.util

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import java.io.File
import ru.ite.family.data.local.FolderEntity

/** Корневая папка экспорта в Downloads: `Downloads/Семья/<путь папки>`. */
internal const val EXPORT_ROOT = "Семья"

internal fun extensionForMime(mime: String): String = when (mime) {
    "application/pdf" -> "pdf"
    "image/jpeg" -> "jpg"
    "image/png" -> "png"
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> "xlsx"
    else -> ""
}

internal fun mimeForName(name: String): String? =
    when (name.substringAfterLast('.', "").lowercase()) {
        "pdf" -> "application/pdf"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        else -> null
    }

/** Имя документа в базе может быть без расширения (его хранит mime) — добавляем для Downloads. */
internal fun withExportExtension(name: String, mime: String): String {
    val ext = extensionForMime(mime)
    if (ext.isEmpty()) return name
    val lower = name.lowercase()
    if (lower.endsWith(".$ext") || (mime == "image/jpeg" && lower.endsWith(".jpeg"))) return name
    return "$name.$ext"
}

/** Уникальное имя в пределах одной выгружаемой папки: «фото (2).jpg». */
internal fun uniqueExportName(base: String, used: MutableSet<String>): String {
    var candidate = base
    var counter = 2
    while (!used.add(candidate.lowercase())) {
        val dot = base.lastIndexOf('.')
        val stem = if (dot > 0) base.substring(0, dot) else base
        val ext = if (dot > 0) base.substring(dot) else ""
        candidate = "$stem ($counter)$ext"
        counter++
    }
    return candidate
}

/** Имя файла для экспорта: безопасное, с расширением по mime и без совпадений. */
internal fun exportFileName(name: String, mime: String, used: MutableSet<String>): String =
    uniqueExportName(withExportExtension(sanitizeExportPart(name), mime), used)

/** Компонент пути: без разделителей и управляющих символов, чтобы не выйти за пределы папки. */
internal fun sanitizeExportPart(name: String): String {
    val cleaned = buildString {
        for (ch in name) {
            append(if (ch in "/\\:*?\"<>|" || ch.code < 0x20) '_' else ch)
        }
    }.trim().trimEnd('.')
    return if (cleaned.isEmpty() || cleaned == "." || cleaned == "..") "_" else cleaned
}

/** Полные пути папок от корня (id -> «родитель/папка») с безопасными именами. */
internal fun folderPaths(folders: List<FolderEntity>): Map<String, String> {
    val byId = folders.associateBy { it.id }
    val result = mutableMapOf<String, String>()
    for (folder in folders) {
        val parts = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        var current: FolderEntity? = folder
        while (current != null && seen.add(current.id)) {
            parts += sanitizeExportPart(current.name)
            current = current.parentId?.let { byId[it] }
        }
        result[folder.id] = parts.asReversed().joinToString("/")
    }
    return result
}

/**
 * Папка и все её вложенные папки: (id, путь от корня). null — папки уже нет.
 * Порядок по пути — предсказуемый порядок файлов в экспорте.
 */
internal fun exportSubtree(folders: List<FolderEntity>, folderId: String): List<Pair<String, String>>? {
    if (folders.none { it.id == folderId }) return null
    val paths = folderPaths(folders)
    val children = folders.groupBy { it.parentId }
    val visited = mutableSetOf<String>()
    val stack = mutableListOf(folderId)
    val result = mutableListOf<Pair<String, String>>()
    while (stack.isNotEmpty()) {
        val id = stack.removeAt(stack.lastIndex)
        if (!visited.add(id)) continue
        val path = paths[id] ?: continue
        result += id to path
        children[id]?.forEach { stack += it.id }
    }
    return result.sortedBy { it.second }
}

/**
 * Сохранить файл в `Downloads/Семья/<relativeDir>/<fileName>`.
 * Android 10+ пишет через MediaStore (без разрешений), 8–9 — напрямую с WRITE_EXTERNAL_STORAGE.
 */
fun saveDocumentToDownloads(
    context: Context,
    relativeDir: String,
    fileName: String,
    mime: String,
    bytes: ByteArray,
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        saveToMediaStore(context, relativeDir, fileName, mime, bytes)
    } else {
        saveToLegacyDownloads(context, relativeDir, fileName, mime, bytes)
    }
}

@RequiresApi(Build.VERSION_CODES.Q)
private fun saveToMediaStore(
    context: Context,
    relativeDir: String,
    fileName: String,
    mime: String,
    bytes: ByteArray,
) {
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
        put(MediaStore.MediaColumns.MIME_TYPE, mime)
        put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/$EXPORT_ROOT/$relativeDir")
        put(MediaStore.MediaColumns.IS_PENDING, 1)
    }
    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        ?: error("Не удалось создать файл в Downloads")
    try {
        resolver.openOutputStream(uri)?.use { it.write(bytes) }
            ?: error("Не удалось записать файл в Downloads")
        values.clear()
        values.put(MediaStore.MediaColumns.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
    } catch (error: Exception) {
        runCatching { resolver.delete(uri, null, null) }
        throw error
    }
}

@Suppress("DEPRECATION")
private fun saveToLegacyDownloads(
    context: Context,
    relativeDir: String,
    fileName: String,
    mime: String,
    bytes: ByteArray,
) {
    val root = File(
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
        EXPORT_ROOT,
    )
    val dir = File(root, relativeDir).apply { mkdirs() }
    if (!dir.isDirectory) error("Нет доступа к папке Downloads")
    val target = File(dir, fileName)
    target.writeBytes(bytes)
    MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), arrayOf(mime), null)
}
