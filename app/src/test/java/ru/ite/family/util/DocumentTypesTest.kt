package ru.ite.family.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** Расширения и имена файлов на экране: TXT и существующие типы (IMP-92). */
class DocumentTypesTest {

    @Test
    fun txtMimeAndExtension() {
        assertEquals("txt", extensionForMime("text/plain"))
        assertEquals("text/plain", mimeForName("Заметка.TXT"))
        assertEquals(true, isPlainText("text/plain"))
        assertFalse(isPlainText("application/pdf"))
    }

    @Test
    fun displayNameAddsExtensionOnce() {
        assertEquals("Заметка.txt", documentDisplayName("Заметка", "text/plain"))
        assertEquals("Заметка.txt", documentDisplayName("Заметка.txt", "text/plain"))
        assertEquals("Справка.pdf", documentDisplayName("Справка", "application/pdf"))
        assertEquals("Фото.jpeg", documentDisplayName("Фото.jpeg", "image/jpeg"))
    }

    @Test
    fun unknownMimeKeepsName() {
        assertEquals("Архив", documentDisplayName("Архив", "application/zip"))
        assertNull(mimeForName("Архив.zip"))
    }
}
