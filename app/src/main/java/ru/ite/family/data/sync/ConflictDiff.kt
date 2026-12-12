package ru.ite.family.data.sync

import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject

/** Одно разошедшееся поле конфликта: что было у нас и что пришло с сервера. */
data class ConflictField(
    val key: String,
    val label: String,
    val local: String,
    val server: String,
)

/**
 * Diff и сборка гибрида для конфликтов синхронизации.
 * Работает по JSON-полезной нагрузке, поэтому подходит задачам, покупкам, событиям и профилям.
 */
object ConflictDiff {
    private val ignored = setOf(
        "id",
        "revision",
        "created_at",
        "updated_at",
        "deleted_at",
        "family_id",
        "device_id",
        "entity",
        "entity_id",
    )

    private val labels = mapOf(
        "title" to "Название",
        "name" to "Имя",
        "description" to "Описание",
        "due_date" to "Дата",
        "due_time" to "Время",
        "priority" to "Приоритет",
        "status" to "Статус",
        "assignee_ids" to "Исполнители",
        "checked" to "Куплено",
        "checked_at" to "Когда куплено",
        "position" to "Порядок",
        "card_id" to "Список",
        "archived_at" to "В архиве с",
        "starts_at" to "Начало",
        "duration_min" to "Длительность",
        "all_day" to "Весь день",
        "place_name" to "Место",
        "address" to "Адрес",
        "note" to "Заметка",
        "category_id" to "Категория",
        "participant_ids" to "Участники",
        "parent_id" to "Папка",
        "folder_id" to "Папка",
        "tag_ids" to "Теги",
        "deleted_at" to "В корзине",
        "color" to "Цвет",
        "kind" to "Тип",
    )

    private val entityLabels = mapOf(
        "event" to "Событие",
        "task" to "Задача",
        "shopping_card" to "Список покупок",
        "shopping_item" to "Пункт покупок",
        "member" to "Участник",
        "category" to "Категория",
        "document" to "Файл",
        "folder" to "Папка",
        "tag" to "Тег",
    )

    /**
     * Подпись под заголовком конфликта: что это за запись и когда она происходит.
     * Без неё несколько конфликтов одного события выглядели одинаково.
     */
    fun context(entity: String, json: String?): String {
        val label = entityLabels[entity] ?: entity
        val obj = parseObject(json) ?: return label
        val details = when (entity) {
            "event" -> {
                val when_ = obj["starts_at"]?.let { format("starts_at", it) }
                val allDay = (obj["all_day"] as? JsonPrimitive)?.booleanOrNull == true
                when {
                    when_ == null -> null
                    allDay -> "$when_ · весь день"
                    else -> when_
                }
            }
            "task" -> {
                val date = obj["due_date"]?.let { format("due_date", it) }
                val time = obj["due_time"]?.let { format("due_time", it) }
                when {
                    date == null -> null
                    time == null -> "до $date"
                    else -> "до $date, $time"
                }
            }
            else -> null
        }
        return if (details.isNullOrBlank()) label else "$label · $details"
    }

    /**
     * Содержимое совпадает, различается только ревизия/служебные поля.
     * Такой конфликт не нужно показывать: серии событий пересоздают вхождения,
     * и одинаковые данные приходят с новой ревизией (жалоба 13.12: «3 конфликта,
     * непонятно что»).
     */
    fun sameContent(localJson: String?, serverJson: String?): Boolean {
        if (localJson.isNullOrBlank() || serverJson.isNullOrBlank()) return false
        return fields(localJson, serverJson).isEmpty() &&
            deleted(localJson) == deleted(serverJson)
    }

    /** Запись помечена удалённой: deleted_at не null. */
    fun deleted(json: String?): Boolean {
        val obj = parseObject(json) ?: return false
        val value = obj["deleted_at"] ?: return false
        return value != JsonNull
    }

    fun fields(localJson: String?, serverJson: String?): List<ConflictField> {
        val local = parseObject(localJson) ?: return emptyList()
        val server = parseObject(serverJson) ?: return emptyList()
        val keys = (local.keys + server.keys)
            .filterNot { it in ignored }
            .sortedBy { labels[it] ?: it }
        return keys.mapNotNull { key ->
            val left = local[key]
            val right = server[key]
            if (same(key, left, right)) {
                null
            } else {
                ConflictField(
                    key = key,
                    label = labels[key] ?: key,
                    local = format(key, left),
                    server = format(key, right),
                )
            }
        }
    }

    /**
     * Собирает объект из серверной версии, подменяя выбранные поля локальными.
     * [useLocal] — true, если для поля берём «мою» версию.
     */
    fun merge(
        localJson: String?,
        serverJson: String?,
        useLocal: Map<String, Boolean>,
    ): String? {
        val local = parseObject(localJson) ?: return null
        val server = parseObject(serverJson) ?: return null
        val merged = server.toMutableMap()
        val changed = (local.keys + server.keys)
            .filterNot { it in ignored }
            .filter { !same(it, local[it], server[it]) }
        changed.forEach { key ->
            // Поле, которое пользователь не трогал, остаётся «моим» — так же,
            // как оно выглядит выбранным в диалоге по умолчанию.
            val takeLocal = useLocal[key] ?: true
            val source = if (takeLocal) local else server
            val value = source[key]
            if (value == null) {
                merged.remove(key)
            } else {
                merged[key] = value
            }
        }
        return JsonObject(merged).toString()
    }

    private fun parseObject(json: String?): JsonObject? = runCatching {
        if (json.isNullOrBlank()) null else Json.parseToJsonElement(json).jsonObject
    }.getOrNull()

    private fun same(key: String, left: JsonElement?, right: JsonElement?): Boolean {
        if (left == null || right == null) return left == null && right == null
        if (key.endsWith("_ids")) {
            return asSortedIds(left) == asSortedIds(right)
        }
        // Один и тот же момент может прийти с разным смещением или долями секунды
        // (+03:00 против +00:00). Для пользователя это одно и то же время.
        if (key == "starts_at" || key.endsWith("_at")) {
            val a = parseInstant(left)
            val b = parseInstant(right)
            if (a != null && b != null) return a == b
        }
        if (key == "due_date") {
            val a = parseDate(left)
            val b = parseDate(right)
            if (a != null && b != null) return a == b
        }
        if (key == "due_time") {
            val a = parseTime(left)
            val b = parseTime(right)
            if (a != null && b != null) return a == b
        }
        return left == right
    }

    private fun parseInstant(element: JsonElement): java.time.Instant? {
        val raw = (element as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
        return runCatching { OffsetDateTime.parse(raw).toInstant() }.getOrNull()
    }

    private fun parseDate(element: JsonElement): LocalDate? {
        val raw = (element as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
        return runCatching { LocalDate.parse(raw) }.getOrNull()
    }

    private fun parseTime(element: JsonElement): LocalTime? {
        val raw = (element as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
        return runCatching { LocalTime.parse(raw) }.getOrNull()
    }

    private fun asSortedIds(element: JsonElement): List<String> =
        if (element is JsonArray) element.map { it.toString() }.sorted() else listOf(element.toString())

    private fun format(key: String, element: JsonElement?): String {
        if (element == null || element is JsonNull) return "—"
        if (element is JsonArray) {
            return if (key.endsWith("_ids")) "${element.size} чел." else element.joinToString(", ") { it.toString() }
        }
        if (element !is JsonPrimitive) return element.toString()
        element.booleanOrNull?.let { return if (it) "да" else "нет" }
        if (!element.isString) return element.content

        val raw = element.content
        return when {
            key == "priority" -> when (raw) {
                "high" -> "высокий"
                "low" -> "низкий"
                else -> "обычный"
            }
            key == "status" -> when (raw) {
                "open" -> "открыта"
                "done" -> "выполнено"
                "planned" -> "запланировано"
                "cancelled" -> "отменено"
                "active" -> "активен"
                "archived" -> "в архиве"
                else -> raw
            }
            key == "kind" -> when (raw) {
                "adult" -> "взрослый"
                "child" -> "ребёнок"
                else -> raw
            }
            key == "due_date" -> runCatching { LocalDate.parse(raw).format(dayFormatter) }.getOrDefault(raw)
            key == "due_time" -> runCatching { LocalTime.parse(raw).format(timeFormatter) }.getOrDefault(raw)
            key == "starts_at" || key.endsWith("_at") -> runCatching {
                OffsetDateTime.parse(raw)
                    .atZoneSameInstant(ZoneId.systemDefault())
                    .format(dateTimeFormatter)
            }.getOrDefault(raw)
            key == "duration_min" -> "$raw мин"
            else -> raw
        }
    }

    private val dayFormatter = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale("ru"))
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    private val dateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM, HH:mm", Locale("ru"))
}
