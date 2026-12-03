package ru.ite.family.data.sync

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import ru.ite.family.data.local.CategoryEntity
import ru.ite.family.data.local.EventEntity
import ru.ite.family.data.local.EventParticipantEntity
import ru.ite.family.data.local.FamilyDatabase
import ru.ite.family.data.local.MemberEntity
import ru.ite.family.data.local.ShoppingCardEntity
import ru.ite.family.data.local.ShoppingItemEntity
import ru.ite.family.data.local.SyncConflictEntity
import ru.ite.family.data.local.SyncStateEntity
import ru.ite.family.data.local.TaskAssigneeEntity
import ru.ite.family.data.local.TaskEntity

data class SyncResult(
    val pushed: Int = 0,
    val pulled: Int = 0,
    val conflicts: Int = 0,
    val notConnected: Boolean = false,
)

class SyncManager(
    db: FamilyDatabase,
    private val api: FamilyApi,
    private val tokenStore: TokenStore,
) {
    private val dao = db.syncDao()
    private val zone: ZoneId = ZoneId.systemDefault()
    private val mutex = Mutex()

    val conflicts: Flow<List<SyncConflictEntity>> = dao.observeConflicts()
    val conflictCount: Flow<Int> = dao.observeConflictCount()

    suspend fun state(): SyncStateEntity? = dao.state()

    /** Состояние из базы: обновляется и после фонового синка, не только ручного. */
    fun stateFlow(): Flow<SyncStateEntity?> = dao.observeState()

    fun isConnected(): Boolean = tokenStore.load() != null

    /**
     * Подключение к семье: join → принять серверный журнал → выгрузить локальные данные.
     * Для нового телефона передаётся новый участник, для существующего — его id.
     */
    suspend fun connect(
        serverUrlRaw: String,
        inviteCode: String,
        member: JoinMember? = null,
        existingMemberId: String? = null,
        initialUpload: Boolean,
    ): JoinResponse = mutex.withLock {
        val serverUrl = normalizeServerUrl(serverUrlRaw)
        require(serverUrl.isNotEmpty()) { "Укажите адрес сервера" }
        val response = api.join(
            serverUrl,
            JoinRequest(
                inviteCode = inviteCode.trim(),
                deviceName = android.os.Build.MODEL ?: "Android",
                member = member,
                existingMemberId = existingMemberId,
            ),
        )
        tokenStore.save(response.token)
        dao.saveState(
            SyncStateEntity(
                serverUrl = serverUrl,
                deviceId = response.deviceId,
                memberId = response.memberId,
                cursor = 0,
            ),
        )
        // Свежий телефон получает участников из ответа, даже если журнал пуст.
        response.members.forEach { dto ->
            if (dao.member(dto.id) == null) {
                dao.insertMember(
                    MemberEntity(
                        id = dto.id,
                        name = dto.name,
                        kind = dto.kind,
                        color = parseColor(dto.color),
                        avatar = dto.avatar,
                    ),
                )
            }
        }
        pullAll()
        if (initialUpload) {
            markAllPending()
            syncNowLocked()
        }
        response
    }

    /** Семья и участники по коду — шаг выбора «это я» перед подключением. */
    suspend fun peek(serverUrlRaw: String, inviteCode: String): PeekResponse {
        val serverUrl = normalizeServerUrl(serverUrlRaw)
        require(serverUrl.isNotEmpty()) { "Укажите адрес сервера" }
        return api.peek(serverUrl, inviteCode.trim())
    }

    suspend fun syncNow(): SyncResult = mutex.withLock { syncNowLocked() }

    private suspend fun syncNowLocked(): SyncResult {
        val token = tokenStore.load() ?: return SyncResult(notConnected = true)
        val state = dao.state() ?: return SyncResult(notConnected = true)
        var pushed = 0
        var conflictCount = 0

        while (true) {
            val changes = pendingChanges()
            if (changes.isEmpty()) break
            val response = api.push(state.serverUrl, token, changes)
            response.applied.forEach { applied ->
                ack(applied.entity, applied.entityId, applied.revision)
                pushed++
            }
            response.conflicts.forEach { conflict ->
                val local = changes.firstOrNull {
                    it.entity == conflict.entity && it.entityId == conflict.entityId
                }
                saveConflict(conflict, local)
                ack(conflict.entity, conflict.entityId, local?.baseRevision ?: 0)
                conflictCount++
            }
            if (response.applied.isEmpty() && response.conflicts.isEmpty()) break
        }

        val pulled = pullAll()
        val current = dao.state() ?: state
        dao.saveState(
            current.copy(lastSyncAt = System.currentTimeMillis(), lastError = null),
        )
        return SyncResult(pushed = pushed, pulled = pulled, conflicts = conflictCount)
    }

    suspend fun resolveConflict(id: String, useMine: Boolean) = mutex.withLock {
        val conflict = dao.conflict(id) ?: return@withLock
        if (useMine) {
            setSync(conflict.entity, conflict.entityId, conflict.serverRevision, pending = true)
        } else {
            val data = conflict.serverJson.takeIf { it.isNotBlank() }?.let {
                api.json.parseToJsonElement(it)
            }
            if (data == null) {
                deleteLocal(conflict.entity, conflict.entityId)
            } else {
                applyChange(
                    ChangeDto(
                        entity = conflict.entity,
                        entityId = conflict.entityId,
                        op = "update",
                        revision = conflict.serverRevision,
                        data = data,
                    ),
                )
            }
        }
        dao.deleteConflict(id)
        if (useMine) syncNowLocked()
    }

    private suspend fun markAllPending() {
        dao.markAllMembers()
        dao.markAllCategories()
        dao.markAllCards()
        dao.markAllItems()
        dao.markAllTasks()
    }

    private suspend fun ack(entity: String, entityId: String, revision: Long) {
        when (entity) {
            "member" -> dao.ackMember(entityId, revision)
            "category" -> dao.ackCategory(entityId, revision)
            "task" -> dao.ackTask(entityId, revision)
            "shopping_card" -> dao.ackCard(entityId, revision)
            "shopping_item" -> dao.ackItem(entityId, revision)
            "event" -> dao.ackEvent(entityId, revision)
        }
    }

    private suspend fun setSync(entity: String, entityId: String, revision: Long, pending: Boolean) {
        when (entity) {
            "member" -> dao.setMemberSync(entityId, revision, pending)
            "category" -> dao.setCategorySync(entityId, revision, pending)
            "task" -> dao.setTaskSync(entityId, revision, pending)
            "shopping_card" -> dao.setCardSync(entityId, revision, pending)
            "shopping_item" -> dao.setItemSync(entityId, revision, pending)
            "event" -> dao.setEventSync(entityId, revision, pending)
        }
    }

    private suspend fun pendingChanges(): List<ChangeDto> {
        val changes = mutableListOf<ChangeDto>()
        dao.pendingMembers().forEach { member ->
            changes += ChangeDto(
                entity = "member",
                entityId = member.id,
                op = opFor(member.deletedAt, member.revision),
                baseRevision = member.revision,
                data = if (member.deletedAt == null) {
                    api.json.encodeToJsonElement(
                        MemberDto(member.id, member.name, member.kind, hexColor(member.color), member.avatar),
                    )
                } else {
                    null
                },
            )
        }
        dao.pendingCategories().forEach { category ->
            changes += ChangeDto(
                entity = "category",
                entityId = category.id,
                op = opFor(category.deletedAt, category.revision),
                baseRevision = category.revision,
                data = if (category.deletedAt == null) {
                    api.json.encodeToJsonElement(
                        CategoryDto(
                            category.id,
                            category.name,
                            category.emoji,
                            hexColor(category.color),
                            category.position,
                        ),
                    )
                } else {
                    null
                },
            )
        }
        dao.pendingEvents().forEach { event ->
            val participants = dao.eventParticipants(event.id).map { it.memberId }
            changes += ChangeDto(
                entity = "event",
                entityId = event.id,
                op = opFor(event.deletedAt, event.revision),
                baseRevision = event.revision,
                data = if (event.deletedAt == null) {
                    api.json.encodeToJsonElement(
                        EventDto(
                            id = event.id,
                            categoryId = event.categoryId,
                            title = event.title,
                            placeName = event.placeName,
                            address = event.address,
                            startsAt = isoMillis(event.startsAt) ?: "",
                            durationMin = event.durationMin,
                            allDay = event.allDay,
                            note = event.note,
                            status = event.status,
                            participantIds = participants,
                        ),
                    )
                } else {
                    null
                },
            )
        }
        dao.pendingCards().forEach { card ->
            changes += ChangeDto(
                entity = "shopping_card",
                entityId = card.id,
                op = opFor(card.deletedAt, card.revision),
                baseRevision = card.revision,
                data = if (card.deletedAt == null) {
                    api.json.encodeToJsonElement(
                        CardDto(card.id, card.title, card.status, isoMillis(card.archivedAt)),
                    )
                } else {
                    null
                },
            )
        }
        dao.pendingItems().forEach { item ->
            changes += ChangeDto(
                entity = "shopping_item",
                entityId = item.id,
                op = opFor(item.deletedAt, item.revision),
                baseRevision = item.revision,
                data = if (item.deletedAt == null) {
                    api.json.encodeToJsonElement(
                        ItemDto(
                            item.id,
                            item.cardId,
                            item.title,
                            item.checked,
                            isoMillis(item.checkedAt),
                            item.position,
                        ),
                    )
                } else {
                    null
                },
            )
        }
        dao.pendingTasks().forEach { task ->
            val assignees = dao.assigneesFor(task.id).map { it.memberId }
            changes += ChangeDto(
                entity = "task",
                entityId = task.id,
                op = opFor(task.deletedAt, task.revision),
                baseRevision = task.revision,
                data = if (task.deletedAt == null) {
                    api.json.encodeToJsonElement(
                        TaskDto(
                            id = task.id,
                            title = task.title,
                            description = task.description,
                            dueDate = task.dueDateEpochDay?.let { LocalDate.ofEpochDay(it).toString() },
                            dueTime = task.dueTimeMinutes?.let {
                                LocalTime.of(it / 60, it % 60).toString()
                            },
                            priority = task.priority,
                            status = task.status,
                            assigneeIds = assignees,
                        ),
                    )
                } else {
                    null
                },
            )
        }
        return changes
    }

    private fun opFor(deletedAt: Long?, revision: Long): String = when {
        deletedAt != null -> "delete"
        revision > 0 -> "update"
        else -> "insert"
    }

    private suspend fun pullAll(): Int {
        val token = tokenStore.load() ?: return 0
        val state = dao.state() ?: return 0
        var cursor = state.cursor
        var applied = 0
        while (true) {
            val response = api.pull(state.serverUrl, token, cursor)
            response.changes.forEach { change ->
                applyChange(change)
                applied++
            }
            cursor = response.cursor
            dao.saveState(dao.state()?.copy(cursor = cursor) ?: state.copy(cursor = cursor))
            if (!response.hasMore) break
        }
        return applied
    }

    private suspend fun applyChange(change: ChangeDto, pending: Boolean = false) {
        val data = change.data
        when (change.entity) {
            "member" -> {
                val existing = dao.member(change.entityId)
                if (change.op == "delete" || data == null) {
                    existing?.let {
                        dao.insertMember(
                            it.copy(
                                deletedAt = System.currentTimeMillis(),
                                revision = change.revision,
                                pendingSync = pending,
                            ),
                        )
                    }
                    return
                }
                val dto = api.json.decodeFromJsonElement<MemberDto>(data)
                dao.insertMember(
                    MemberEntity(
                        id = dto.id,
                        name = dto.name,
                        kind = dto.kind,
                        color = parseColor(dto.color),
                        avatar = dto.avatar,
                        revision = change.revision,
                        pendingSync = pending,
                        createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                        updatedAt = System.currentTimeMillis(),
                    ),
                )
            }
            "category" -> {
                val existing = dao.category(change.entityId)
                if (change.op == "delete" || data == null) {
                    existing?.let {
                        dao.insertCategory(
                            it.copy(
                                deletedAt = System.currentTimeMillis(),
                                revision = change.revision,
                                pendingSync = pending,
                            ),
                        )
                    }
                    return
                }
                val dto = api.json.decodeFromJsonElement<CategoryDto>(data)
                dao.insertCategory(
                    CategoryEntity(
                        id = dto.id,
                        name = dto.name,
                        emoji = dto.icon,
                        color = parseColor(dto.color),
                        position = dto.position,
                        revision = change.revision,
                        pendingSync = pending,
                        createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                        updatedAt = System.currentTimeMillis(),
                    ),
                )
            }
            "task" -> {
                val existing = dao.task(change.entityId)
                if (change.op == "delete" || data == null) {
                    existing?.let {
                        dao.insertTask(
                            it.copy(
                                deletedAt = System.currentTimeMillis(),
                                revision = change.revision,
                                pendingSync = pending,
                            ),
                        )
                    }
                    return
                }
                val dto = api.json.decodeFromJsonElement<TaskDto>(data)
                dao.insertTask(
                    TaskEntity(
                        id = dto.id,
                        title = dto.title,
                        description = dto.description,
                        dueDateEpochDay = dto.dueDate?.let { LocalDate.parse(it).toEpochDay() },
                        dueTimeMinutes = dto.dueTime?.let {
                            LocalTime.parse(it).let { time -> time.hour * 60 + time.minute }
                        },
                        priority = dto.priority,
                        status = dto.status,
                        seriesId = existing?.seriesId,
                        repeatWeekdays = existing?.repeatWeekdays ?: 0,
                        repeatMonthlyDay = existing?.repeatMonthlyDay ?: 0,
                        repeatUntilEpochDay = existing?.repeatUntilEpochDay,
                        revision = change.revision,
                        pendingSync = pending,
                        createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                        updatedAt = System.currentTimeMillis(),
                    ),
                )
                dao.clearAssignees(dto.id)
                if (dto.assigneeIds.isNotEmpty()) {
                    dao.addAssignees(dto.assigneeIds.map { TaskAssigneeEntity(dto.id, it) })
                }
            }
            "event" -> {
                val existing = dao.event(change.entityId)
                if (change.op == "delete" || data == null) {
                    existing?.let {
                        dao.insertEvent(
                            it.copy(
                                deletedAt = System.currentTimeMillis(),
                                revision = change.revision,
                                pendingSync = pending,
                            ),
                        )
                    }
                    return
                }
                val dto = api.json.decodeFromJsonElement<EventDto>(data)
                dao.insertEvent(
                    EventEntity(
                        id = dto.id,
                        categoryId = dto.categoryId ?: existing?.categoryId.orEmpty(),
                        title = dto.title,
                        placeName = dto.placeName,
                        address = dto.address,
                        startsAt = parseIsoMillis(dto.startsAt) ?: System.currentTimeMillis(),
                        durationMin = dto.durationMin,
                        allDay = dto.allDay,
                        note = dto.note,
                        status = dto.status,
                        seriesId = existing?.seriesId,
                        repeatWeekdays = existing?.repeatWeekdays ?: 0,
                        repeatMonthlyDay = existing?.repeatMonthlyDay ?: 0,
                        repeatUntilEpochDay = existing?.repeatUntilEpochDay,
                        revision = change.revision,
                        pendingSync = pending,
                        createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                        updatedAt = System.currentTimeMillis(),
                    ),
                )
                dao.clearEventParticipants(dto.id)
                if (dto.participantIds.isNotEmpty()) {
                    dao.addEventParticipants(
                        dto.participantIds.map { EventParticipantEntity(dto.id, it) },
                    )
                }
            }
            "shopping_card" -> {
                val existing = dao.card(change.entityId)
                if (change.op == "delete" || data == null) {
                    existing?.let {
                        dao.insertCard(
                            it.copy(
                                deletedAt = System.currentTimeMillis(),
                                revision = change.revision,
                                pendingSync = pending,
                            ),
                        )
                    }
                    return
                }
                val dto = api.json.decodeFromJsonElement<CardDto>(data)
                dao.insertCard(
                    ShoppingCardEntity(
                        id = dto.id,
                        title = dto.title,
                        status = dto.status,
                        archivedAt = parseIsoMillis(dto.archivedAt),
                        revision = change.revision,
                        pendingSync = pending,
                        createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                        updatedAt = System.currentTimeMillis(),
                    ),
                )
            }
            "shopping_item" -> {
                val existing = dao.item(change.entityId)
                if (change.op == "delete" || data == null) {
                    existing?.let {
                        dao.insertItem(
                            it.copy(
                                deletedAt = System.currentTimeMillis(),
                                revision = change.revision,
                                pendingSync = pending,
                            ),
                        )
                    }
                    return
                }
                val dto = api.json.decodeFromJsonElement<ItemDto>(data)
                dao.insertItem(
                    ShoppingItemEntity(
                        id = dto.id,
                        cardId = dto.cardId,
                        title = dto.title,
                        checked = dto.checked,
                        checkedAt = parseIsoMillis(dto.checkedAt),
                        position = dto.position,
                        revision = change.revision,
                        pendingSync = pending,
                        createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                        updatedAt = System.currentTimeMillis(),
                    ),
                )
            }
        }
    }

    private suspend fun deleteLocal(entity: String, entityId: String) {
        when (entity) {
            "member" -> dao.member(entityId)?.let {
                dao.insertMember(it.copy(deletedAt = System.currentTimeMillis(), pendingSync = false))
            }
            "category" -> dao.category(entityId)?.let {
                dao.insertCategory(it.copy(deletedAt = System.currentTimeMillis(), pendingSync = false))
            }
            "task" -> dao.task(entityId)?.let {
                dao.insertTask(it.copy(deletedAt = System.currentTimeMillis(), pendingSync = false))
            }
            "shopping_card" -> dao.card(entityId)?.let {
                dao.insertCard(it.copy(deletedAt = System.currentTimeMillis(), pendingSync = false))
            }
            "shopping_item" -> dao.item(entityId)?.let {
                dao.insertItem(it.copy(deletedAt = System.currentTimeMillis(), pendingSync = false))
            }
            "event" -> dao.event(entityId)?.let {
                dao.insertEvent(it.copy(deletedAt = System.currentTimeMillis(), pendingSync = false))
            }
        }
    }

    private suspend fun saveConflict(
        conflict: ServerConflict,
        local: ChangeDto?,
    ) {
        val localJson = local?.data?.toString().orEmpty()
        val title = runCatching {
            val element = local?.data?.jsonObject
            element?.get("title")?.toString()?.trim('"')
                ?: element?.get("name")?.toString()?.trim('"')
        }.getOrNull().orEmpty().ifBlank { conflict.entity }
        dao.addConflict(
            SyncConflictEntity(
                id = UUID.randomUUID().toString(),
                entity = conflict.entity,
                entityId = conflict.entityId,
                title = title,
                serverJson = conflict.server?.toString().orEmpty(),
                localJson = localJson,
                serverRevision = conflict.revision,
            ),
        )
    }

    private fun hexColor(value: Long): String = "#%06X".format(value and 0xFFFFFF)

    private fun parseColor(hex: String): Long =
        0xFF000000L or (hex.removePrefix("#").toLong(16) and 0xFFFFFFL)

    private fun isoMillis(ms: Long?): String? =
        ms?.let { Instant.ofEpochMilli(it).atZone(zone).toOffsetDateTime().toString() }

    private fun parseIsoMillis(value: String?): Long? =
        value?.let { OffsetDateTime.parse(it).toInstant().toEpochMilli() }
}
