package ru.ite.family.data

import ru.ite.family.data.local.CategoryEntity
import ru.ite.family.data.local.EventEntity
import ru.ite.family.data.local.EventWithParticipants
import ru.ite.family.data.local.FamilyDatabase
import ru.ite.family.data.local.MemberEntity
import ru.ite.family.data.local.ShoppingCardEntity
import ru.ite.family.data.local.ShoppingCardWithItems
import ru.ite.family.data.local.ShoppingItemEntity
import ru.ite.family.data.local.TaskEntity
import ru.ite.family.data.local.TaskWithAssignees
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.flow.Flow

class FamilyRepository(private val db: FamilyDatabase) {

    private val memberDao = db.memberDao()
    private val categoryDao = db.categoryDao()
    private val eventDao = db.eventDao()
    private val taskDao = db.taskDao()
    private val shoppingDao = db.shoppingDao()

    val members: Flow<List<MemberEntity>> = memberDao.observeAll()
    val adults: Flow<List<MemberEntity>> = memberDao.observeAdults()
    val categories: Flow<List<CategoryEntity>> = categoryDao.observeAll()
    val tasks: Flow<List<TaskWithAssignees>> = taskDao.observeAll()
    val cards: Flow<List<ShoppingCardWithItems>> = shoppingDao.observeCards()

    fun eventsBetween(from: Long, to: Long): Flow<List<EventWithParticipants>> =
        eventDao.observeBetween(from, to)

    fun upcomingEvents(from: Long, limit: Int = 5): Flow<List<EventWithParticipants>> =
        eventDao.observeUpcoming(from, limit)

    fun card(id: String): Flow<ShoppingCardWithItems?> = shoppingDao.observeCard(id)

    suspend fun memberCount(): Int = memberDao.count()

    suspend fun ensureCategories() {
        // На чистом телефоне до входа в семью категории не создаём: иначе при подключении
        // к серверу локальный набор уедет туда вторым комплектом.
        if (categoryDao.count() > 0 || memberDao.count() == 0) return
        val now = System.currentTimeMillis()
        val defaults = listOf(
            Triple("Бассейн", "🏊", 0xFF3F8FE0L),
            Triple("Театр", "🎭", 0xFFB05CD6L),
            Triple("Кружок", "🎨", 0xFFE0A03FL),
            Triple("Билеты", "🎟️", 0xFF3FAF7CL),
            Triple("Другое", "📌", 0xFF8A8F98L),
        )
        categoryDao.upsertAll(
            defaults.mapIndexed { index, (name, emoji, color) ->
                CategoryEntity(
                    id = UUID.randomUUID().toString(),
                    name = name,
                    emoji = emoji,
                    color = color,
                    position = index,
                    pendingSync = true,
                    createdAt = now,
                    updatedAt = now,
                )
            },
        )
    }

    suspend fun addMembers(adults: List<String>, children: List<String>): List<String> {
        val now = System.currentTimeMillis()
        val palette = listOf(0xFF4A90D9L, 0xFFD96A8FL, 0xFF4FB07AL, 0xFFD9A24AL, 0xFF8A6FD9L)
        var colorIndex = 0
        val ids = mutableListOf<String>()
        (adults.map { it to "adult" } + children.map { it to "child" }).forEach { (rawName, kind) ->
            val name = rawName.trim()
            if (name.isEmpty()) return@forEach
            val id = UUID.randomUUID().toString()
            ids += id
            memberDao.upsert(
                MemberEntity(
                    id = id,
                    name = name,
                    kind = kind,
                    color = palette[colorIndex++ % palette.size],
                    pendingSync = true,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
        }
        return ids
    }

    suspend fun renameMember(id: String, name: String) {
        memberDao.rename(id, name.trim(), System.currentTimeMillis())
    }

    suspend fun setMemberAvatar(id: String, avatar: String?) {
        memberDao.setAvatar(id, avatar, System.currentTimeMillis())
    }

    suspend fun deleteMember(id: String) {
        memberDao.softDelete(id, System.currentTimeMillis())
    }

    suspend fun saveEvent(event: EventEntity, participantIds: List<String> = emptyList()) {
        eventDao.upsertWithParticipants(
            event.copy(updatedAt = System.currentTimeMillis(), pendingSync = true),
            participantIds,
        )
    }

    /**
     * Создаёт/обновляет серию: будущие вхождения пересоздаются по правилу.
     * Повторяемость хранится в самих событиях (seriesId + правило), отдельной таблицы нет.
     */
    suspend fun saveEventSeries(event: EventEntity, participantIds: List<String>) {
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val seriesId = event.seriesId ?: UUID.randomUUID().toString()
        val startDateTime = Instant.ofEpochMilli(event.startsAt).atZone(zone)
        val startDate = startDateTime.toLocalDate()
        val time = startDateTime.toLocalTime()
        val until = event.repeatUntilEpochDay?.let(LocalDate::ofEpochDay)
            ?: startDate.plusMonths(6)

        eventDao.softDeleteSeriesFrom(seriesId, event.startsAt, now)

        var date = startDate
        while (!date.isAfter(until)) {
            val matches = when {
                event.repeatMonthlyDay > 0 -> date.dayOfMonth == event.repeatMonthlyDay
                event.repeatWeekdays != 0 ->
                    event.repeatWeekdays and (1 shl (date.dayOfWeek.value - 1)) != 0
                else -> false
            }
            if (matches) {
                val startsAt = date.atTime(time).atZone(zone).toInstant().toEpochMilli()
                val existing = eventDao.findByStart(event.title, startsAt)
                val base = existing ?: event.copy(id = UUID.randomUUID().toString(), createdAt = now)
                eventDao.upsertWithParticipants(
                    base.copy(
                        startsAt = startsAt,
                        seriesId = seriesId,
                        repeatWeekdays = event.repeatWeekdays,
                        repeatMonthlyDay = event.repeatMonthlyDay,
                        repeatUntilEpochDay = event.repeatUntilEpochDay,
                        deletedAt = null,
                        pendingSync = true,
                        updatedAt = now,
                    ),
                    participantIds,
                )
            }
            date = date.plusDays(1)
        }
    }

    suspend fun setEventStatus(id: String, status: String) {
        eventDao.setStatus(id, status, System.currentTimeMillis())
    }

    suspend fun deleteEvent(id: String) {
        eventDao.softDelete(id, System.currentTimeMillis())
    }

    suspend fun saveTask(task: TaskEntity, assigneeIds: List<String>) {
        taskDao.upsertWithAssignees(task.copy(updatedAt = System.currentTimeMillis(), pendingSync = true), assigneeIds)
    }

    /** Серия задач: вхождения на 6 месяцев вперёд, дальше отмечаются как обычные задачи. */
    suspend fun saveTaskSeries(task: TaskEntity, assigneeIds: List<String>) {
        val now = System.currentTimeMillis()
        val seriesId = task.seriesId ?: UUID.randomUUID().toString()
        val startDate = task.dueDateEpochDay?.let { LocalDate.ofEpochDay(it) } ?: LocalDate.now()
        val until = task.repeatUntilEpochDay?.let { LocalDate.ofEpochDay(it) }
            ?: startDate.plusMonths(6)

        taskDao.softDeleteSeriesFrom(seriesId, startDate.toEpochDay(), now)

        var date = startDate
        while (!date.isAfter(until)) {
            val matches = when {
                task.repeatMonthlyDay > 0 -> date.dayOfMonth == task.repeatMonthlyDay
                task.repeatWeekdays != 0 ->
                    task.repeatWeekdays and (1 shl (date.dayOfWeek.value - 1)) != 0
                else -> false
            }
            if (matches) {
                val existing = taskDao.findByDueDate(task.title, date.toEpochDay())
                val base = existing ?: task.copy(id = UUID.randomUUID().toString(), createdAt = now)
                taskDao.upsertWithAssignees(
                    base.copy(
                        dueDateEpochDay = date.toEpochDay(),
                        seriesId = seriesId,
                        repeatWeekdays = task.repeatWeekdays,
                        repeatMonthlyDay = task.repeatMonthlyDay,
                        repeatUntilEpochDay = task.repeatUntilEpochDay,
                        deletedAt = null,
                        pendingSync = true,
                        updatedAt = now,
                    ),
                    assigneeIds,
                )
            }
            date = date.plusDays(1)
        }
    }

    suspend fun setTaskDone(id: String, done: Boolean) {
        taskDao.setStatus(id, if (done) "done" else "open", System.currentTimeMillis())
    }

    suspend fun deleteTask(id: String) {
        taskDao.softDelete(id, System.currentTimeMillis())
    }

    suspend fun createCard(title: String): String {
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        shoppingDao.upsertCard(
            ShoppingCardEntity(id = id, title = title.trim(), pendingSync = true, createdAt = now, updatedAt = now),
        )
        return id
    }

    suspend fun renameCard(id: String, title: String) {
        val current = shoppingDao.cardById(id) ?: return
        shoppingDao.upsertCard(
            current.copy(title = title.trim(), updatedAt = System.currentTimeMillis(), pendingSync = true),
        )
    }

    suspend fun archiveCard(id: String, archived: Boolean) {
        val now = System.currentTimeMillis()
        shoppingDao.setCardStatus(
            id = id,
            status = if (archived) "archived" else "active",
            archivedAt = if (archived) now else null,
            now = now,
        )
    }

    suspend fun deleteCard(id: String) {
        shoppingDao.softDeleteCard(id, System.currentTimeMillis())
    }

    suspend fun addItem(cardId: String, title: String) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        val now = System.currentTimeMillis()
        val existing = shoppingDao.findItem(cardId, clean)
        if (existing != null) {
            shoppingDao.reviveItem(
                id = existing.id,
                title = clean,
                position = shoppingDao.minPosition(cardId) - 1,
                now = now,
            )
            return
        }
        shoppingDao.upsertItem(
            ShoppingItemEntity(
                id = UUID.randomUUID().toString(),
                cardId = cardId,
                title = clean,
                position = shoppingDao.maxPosition(cardId) + 1,
                pendingSync = true,
                createdAt = now,
                updatedAt = now,
            ),
        )
    }

    suspend fun setItemChecked(id: String, checked: Boolean) {
        val now = System.currentTimeMillis()
        shoppingDao.setItemChecked(id, checked, if (checked) now else null, now)
    }

    suspend fun deleteItem(id: String) {
        shoppingDao.softDeleteItem(id, System.currentTimeMillis())
    }
}
