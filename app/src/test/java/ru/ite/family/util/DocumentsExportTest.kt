package ru.ite.family.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ru.ite.family.data.local.FolderEntity

/** Экспорт папки документов в Downloads (IMP-90): имена, пути и поддерево. */
class DocumentsExportTest {

    private fun folder(id: String, name: String, parentId: String? = null) =
        FolderEntity(id = id, name = name, parentId = parentId)

    @Test
    fun addsExtensionByMime() {
        assertEquals("IMG_123.jpg", withExportExtension("IMG_123", "image/jpeg"))
        assertEquals("Скан.png", withExportExtension("Скан", "image/png"))
        assertEquals("Справка.pdf", withExportExtension("Справка", "application/pdf"))
    }

    @Test
    fun keepsExistingExtension() {
        assertEquals("Справка.pdf", withExportExtension("Справка.pdf", "application/pdf"))
        assertEquals("Фото.jpeg", withExportExtension("Фото.jpeg", "image/jpeg"))
        assertEquals("IMG_123.jpg", withExportExtension("IMG_123.jpg", "image/jpeg"))
    }

    @Test
    fun unknownMimeLeavesNameUntouched() {
        assertEquals("Файл", withExportExtension("Файл", "application/zip"))
    }

    @Test
    fun duplicatesGetSuffix() {
        val used = mutableSetOf<String>()
        assertEquals("IMG.jpg", exportFileName("IMG", "image/jpeg", used))
        assertEquals("IMG (2).jpg", exportFileName("IMG", "image/jpeg", used))
        assertEquals("IMG (3).jpg", exportFileName("IMG", "image/jpeg", used))
    }

    @Test
    fun folderTreeUsesFullPathFromRoot() {
        val folders = listOf(
            folder("med", "медицина"),
            folder("ayka", "Айка", "med"),
            folder("y2026", "2026", "ayka"),
            folder("other", "Нася для трудоустройства"),
        )
        val paths = folderPaths(folders)
        assertEquals("медицина/Айка/2026", paths["y2026"])
        assertEquals("Нася для трудоустройства", paths["other"])
    }

    @Test
    fun subtreeIncludesNestedFoldersOnly() {
        val folders = listOf(
            folder("med", "медицина"),
            folder("ayka", "Айка", "med"),
            folder("y2026", "2026", "ayka"),
            folder("other", "Нася для трудоустройства"),
        )
        val subtree = exportSubtree(folders, "med")
        assertEquals(listOf("ayka", "med", "y2026"), subtree?.map { it.first }?.sorted())
        assertEquals("медицина/Айка/2026", subtree?.first { it.first == "y2026" }?.second)
        assertNull(exportSubtree(folders, "missing"))
    }

    @Test
    fun pathSeparatorsInNamesAreSanitized() {
        assertEquals("a_b", sanitizeExportPart("a/b"))
        assertEquals("file_c", sanitizeExportPart("file\\c"))
        assertEquals("_", sanitizeExportPart(".."))
        assertEquals("..jpg", sanitizeExportPart("..jpg"))
    }
}
