package ru.ite.family.data.sync

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConflictDiffTest {
    private val local = """
        {"id":"t1","title":"Купить хлеб","status":"open","priority":"normal",
         "due_date":"2026-12-03","assignee_ids":["a","b"]}
    """.trimIndent()

    private val server = """
        {"id":"t1","title":"Купить молоко","status":"done","priority":"normal",
         "due_date":"2026-12-04","assignee_ids":["b","a"]}
    """.trimIndent()

    @Test
    fun showsOnlyChangedUserFields() {
        val fields = ConflictDiff.fields(local, server)
        assertEquals(setOf("title", "status", "due_date"), fields.map { it.key }.toSet())
        assertEquals("Название", fields.first { it.key == "title" }.label)
        assertEquals("Купить хлеб", fields.first { it.key == "title" }.local)
        assertEquals("Купить молоко", fields.first { it.key == "title" }.server)
        assertEquals("открыта", fields.first { it.key == "status" }.local)
        assertEquals("выполнено", fields.first { it.key == "status" }.server)
    }

    @Test
    fun sameIdsInDifferentOrderAreNotAConflict() {
        val fields = ConflictDiff.fields(local, server)
        assertFalse(fields.any { it.key == "assignee_ids" })
    }

    @Test
    fun mergeTakesChosenSidePerField() {
        val merged = ConflictDiff.merge(
            localJson = local,
            serverJson = server,
            useLocal = mapOf(
                "title" to true,
                "status" to false,
                "due_date" to true,
            ),
        )!!
        val obj = Json.parseToJsonElement(merged).jsonObject
        assertEquals("Купить хлеб", obj["title"]!!.jsonPrimitive.content)
        assertEquals("done", obj["status"]!!.jsonPrimitive.content)
        assertEquals("2026-12-03", obj["due_date"]!!.jsonPrimitive.content)
        assertEquals("t1", obj["id"]!!.jsonPrimitive.content)
    }

    @Test
    fun untouchedFieldDefaultsToLocal() {
        val merged = ConflictDiff.merge(
            localJson = local,
            serverJson = server,
            useLocal = mapOf("status" to false),
        )!!
        val obj = Json.parseToJsonElement(merged).jsonObject
        assertEquals("Купить хлеб", obj["title"]!!.jsonPrimitive.content)
        assertEquals("done", obj["status"]!!.jsonPrimitive.content)
    }

    @Test
    fun mergeKeepsLocalOnlyFieldOrRemovesIt() {
        val localWithNote = """{"id":"t1","title":"A","note":"заметка"}"""
        val serverWithoutNote = """{"id":"t1","title":"B"}"""

        val keep = ConflictDiff.merge(
            localJson = localWithNote,
            serverJson = serverWithoutNote,
            useLocal = mapOf("title" to true, "note" to true),
        )!!
        assertEquals(
            "заметка",
            Json.parseToJsonElement(keep).jsonObject["note"]!!.jsonPrimitive.content,
        )

        val drop = ConflictDiff.merge(
            localJson = localWithNote,
            serverJson = serverWithoutNote,
            useLocal = mapOf("title" to true, "note" to false),
        )!!
        assertNull(Json.parseToJsonElement(drop).jsonObject["note"])
    }

    @Test
    fun sameInstantInDifferentOffsetsIsNotAConflict() {
        val left = """{"id":"e1","title":"Школа","starts_at":"2026-12-03T18:00:00+03:00"}"""
        val right = """{"id":"e1","title":"Школа","starts_at":"2026-12-03T15:00:00+00:00"}"""
        assertTrue(ConflictDiff.fields(left, right).isEmpty())
    }

    @Test
    fun differentInstantIsAConflict() {
        val left = """{"id":"e1","title":"Школа","starts_at":"2026-12-03T18:00:00+03:00"}"""
        val right = """{"id":"e1","title":"Школа","starts_at":"2026-12-03T19:00:00+03:00"}"""
        val fields = ConflictDiff.fields(left, right)
        assertEquals(1, fields.size)
        assertEquals("starts_at", fields.single().key)
    }

    @Test
    fun invalidJsonHasNoFieldsAndNoMerge() {
        assertTrue(ConflictDiff.fields("", "").isEmpty())
        assertNull(ConflictDiff.merge("не json", server, emptyMap()))
    }

    @Test
    fun deletedFlagIsDetected() {
        assertTrue(ConflictDiff.deleted("""{"deleted_at":"2026-12-04T12:00:00+03:00"}"""))
        assertFalse(ConflictDiff.deleted("""{"deleted_at":null}"""))
        assertFalse(ConflictDiff.deleted("""{"title":"Живое"}"""))
        assertFalse(ConflictDiff.deleted(""))
    }


    @Test
    fun contextShowsEntityAndEventDate() {
        val json = """{"starts_at":"2026-12-12T10:00:00+03:00","all_day":false}"""
        val text = ConflictDiff.context("event", json)
        assertTrue("должно быть «Событие»: $text", text.startsWith("Событие · "))
        assertTrue("должна быть дата и время: $text", text.contains("декабря") && text.contains("10:00"))
    }

    @Test
    fun contextMarksAllDayEvent() {
        val json = """{"starts_at":"2026-12-12T00:00:00+03:00","all_day":true}"""
        assertTrue(ConflictDiff.context("event", json).endsWith("весь день"))
    }

    @Test
    fun contextFallsBackToEntityLabel() {
        assertEquals("Пункт покупок", ConflictDiff.context("shopping_item", null))
        assertEquals("Тег", ConflictDiff.context("tag", "{}"))
    }

    @Test
    fun sameContentIgnoresRevisionOnly() {
        val local = """{"title":"Событие","starts_at":"2026-06-10T10:00:00+03:00","deleted_at":null}"""
        val server = """{"title":"Событие","starts_at":"2026-06-10T10:00:00+03:00","deleted_at":null}"""
        assertTrue(ConflictDiff.sameContent(local, server))
    }

    @Test
    fun sameContentFalseWhenValuesDiffer() {
        val local = """{"title":"Событие","starts_at":"2026-06-10T10:00:00+03:00"}"""
        val server = """{"title":"Событие","starts_at":"2026-06-11T10:00:00+03:00"}"""
        assertFalse(ConflictDiff.sameContent(local, server))
    }

    @Test
    fun sameContentFalseForDeletionMismatch() {
        val local = """{"title":"Событие","deleted_at":null}"""
        val server = """{"title":"Событие","deleted_at":"2026-12-13T10:00:00+03:00"}"""
        assertFalse(ConflictDiff.sameContent(local, server))
    }
}
