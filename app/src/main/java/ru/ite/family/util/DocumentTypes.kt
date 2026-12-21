package ru.ite.family.util

/** Расширение по MIME: используется для локальных копий, экспорта и имени на экране. */
internal fun extensionForMime(mime: String): String = when (mime) {
    "application/pdf" -> "pdf"
    "image/jpeg", "image/jpg" -> "jpg"
    "image/png" -> "png"
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> "xlsx"
    "text/plain" -> "txt"
    else -> ""
}

internal fun mimeForName(name: String): String? =
    when (name.substringAfterLast('.', "").lowercase()) {
        "pdf" -> "application/pdf"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "txt" -> "text/plain"
        else -> null
    }

internal fun isPlainText(mime: String): Boolean = mime == "text/plain"

/**
 * Имя файла для показа: имя в базе не обязано содержать расширение — добавляем
 * его по MIME. Уже совпадающее расширение (включая `.jpeg` у JPEG) не дублируем.
 */
internal fun documentDisplayName(name: String, mime: String): String {
    val ext = extensionForMime(mime)
    if (ext.isEmpty()) return name
    val lower = name.lowercase()
    if (lower.endsWith(".$ext") || (mime == "image/jpeg" && lower.endsWith(".jpeg"))) return name
    return "$name.$ext"
}

/** Имя документа в ZIP/Downloads: то же правило расширения, что и на экране. */
internal fun withExportExtension(name: String, mime: String): String =
    documentDisplayName(name, mime)
