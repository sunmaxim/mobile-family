package ru.ite.family.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Notes
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.ui.graphics.vector.ImageVector

private const val DOCX_MIME =
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
private const val XLSX_MIME =
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

/** Иконка типа файла: у каждого вида своя, иначе — общий значок файла. */
internal fun documentIcon(mime: String): ImageVector = when {
    mime == "application/pdf" -> Icons.Filled.PictureAsPdf
    mime.startsWith("image/") -> Icons.Filled.Image
    mime == DOCX_MIME -> Icons.Filled.Description
    mime == XLSX_MIME -> Icons.Filled.TableChart
    mime == "text/plain" -> Icons.Filled.Notes
    else -> Icons.Filled.InsertDriveFile
}

/** Короткая подпись типа для доступности (иконка без текста рядом). */
internal fun documentTypeLabel(mime: String): String = when {
    mime == "application/pdf" -> "PDF"
    mime.startsWith("image/") -> "Изображение"
    mime == DOCX_MIME -> "Документ DOCX"
    mime == XLSX_MIME -> "Таблица XLSX"
    mime == "text/plain" -> "Текст TXT"
    else -> "Файл"
}
