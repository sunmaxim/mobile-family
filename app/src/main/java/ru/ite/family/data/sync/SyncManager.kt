package ru.ite.family.data.sync

import java.io.File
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
import ru.ite.family.data.local.EventAttachmentEntity
import ru.ite.family.data.local.EventEntity
import ru.ite.family.data.local.EventParticipantEntity
import ru.ite.family.data.local.DocumentEntity
import ru.ite.family.data.local.DocumentTagEntity
import ru.ite.family.data.local.FolderEntity
import ru.ite.family.data.local.TagEntity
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
    val rejected: Int = 0,
    val rejectedReason: String? = null,
    val notConnected: Boolean = false,
)

class SyncManager(
    db: FamilyDatabase,
    private val api: FamilyApi,
    private val tokenStore: TokenStore,
    private val clientLogs: ru.ite.family.data.logs.ClientLogs,
) {
    private val dao = db.syncDao()
    private val attachmentDao = db.eventAttachmentDao()
    private val documentDao = db.documentDao()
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
        requireSecureServerUrl(serverUrl)
        val response = api.join(
            serverUrl,
            JoinRequest(
                inviteCode = inviteCode.trim(),
                deviceName = android.os.Build.MODEL ?: "Android",
                deviceKey = tokenStore.deviceKey(),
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

    /**
     * Перепривязать устройство к другому участнику семьи.
     * Данные и журнал не трогаем: меняется только «кто я» на этом телефоне.
     */
    suspend fun rebindMember(memberId: String) = mutex.withLock {
        val state = dao.state() ?: return@withLock
        val token = tokenStore.load() ?: return@withLock
        api.rebindDevice(state.serverUrl, token, memberId)
        dao.saveState(state.copy(memberId = memberId))
    }

    /** Семья и участники по коду — шаг выбора «это я» перед подключением. */
    /**
     * Ссылка `family://join` для QR. Код приглашения берём с сервера, чтобы после
     * перевыпуска кода в админке в приложении не показывался устаревший.
     */
    suspend fun joinLink(): JoinLinkResponse {
        val state = dao.state() ?: throw IllegalStateException("Сервер не подключён")
        val token = tokenStore.load() ?: throw IllegalStateException("Сервер не подключён")
        return api.joinLink(state.serverUrl, token)
    }

    suspend fun peek(serverUrlRaw: String, inviteCode: String): PeekResponse {
        val serverUrl = normalizeServerUrl(serverUrlRaw)
        require(serverUrl.isNotEmpty()) { "Укажите адрес сервера" }
        requireSecureServerUrl(serverUrl)
        return api.peek(serverUrl, inviteCode.trim())
    }

    suspend fun syncNow(): SyncResult = mutex.withLock { syncNowLocked() }

    private suspend fun syncNowLocked(): SyncResult {
        val token = tokenStore.load() ?: return SyncResult(notConnected = true)
        val state = dao.state() ?: return SyncResult(notConnected = true)
        // Сначала отдаём накопленные ошибки (в т.ч. краш с прошлого запуска):
        // даже если следующий push упадёт, логи уже ушли.
        runCatching { uploadClientLogsLocked() }
        var pushed = 0
        var conflictCount = 0
        var rejectedCount = 0
        var rejectedReason: String? = null
        // Удаление с устаревшей ревизией не должно требовать ручного разбора:
        // один раз повторяем его с актуальной ревизией сервера.
        val retriedDeletes = mutableSetOf<String>()

        while (true) {
            val changes = pendingChanges()
            if (changes.isEmpty()) break
            val response = api.push(state.serverUrl, token, changes)
            response.applied.forEach { applied ->
                ack(applied.entity, applied.entityId, applied.revision)
                pushed++
            }
            if (response.rejected.isNotEmpty()) {
                rejectedCount += response.rejected.size
                rejectedReason = response.rejected.firstOrNull()?.reason
            }
            response.conflicts.forEach { conflict ->
                val local = changes.firstOrNull {
                    it.entity == conflict.entity && it.entityId == conflict.entityId
                }
                val key = "${conflict.entity}:${conflict.entityId}"
                if (local?.op == "delete" && retriedDeletes.add(key)) {
                    // Локальное удаление важнее ревизии: повторяем с ревизией сервера.
                    setSync(conflict.entity, conflict.entityId, conflict.revision, pending = true)
                } else if (
                    local != null &&
                    ConflictDiff.sameContent(local.data?.toString(), conflict.server?.toString())
                ) {
                    // Данные те же, отличается только ревизия (пересоздание серии):
                    // молча принимаем серверную ревизию, конфликт не показываем.
                    ack(conflict.entity, conflict.entityId, conflict.revision)
                } else {
                    saveConflict(conflict, local)
                    ack(conflict.entity, conflict.entityId, local?.baseRevision ?: 0)
                    conflictCount++
                }
            }
            if (response.applied.isEmpty() && response.conflicts.isEmpty()) break
        }

        val pulled = pullAll()
        uploadPendingAttachmentsLocked()
        uploadPendingDocumentsLocked()
        // Логи не должны влиять на основной синк: не отправились — попробуем позже.
        runCatching { uploadClientLogsLocked() }
        val current = dao.state() ?: state
        dao.saveState(
            current.copy(lastSyncAt = System.currentTimeMillis(), lastError = null),
        )
        return SyncResult(
            pushed = pushed,
            pulled = pulled,
            conflicts = conflictCount,
            rejected = rejectedCount,
            rejectedReason = rejectedReason,
        )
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

    /**
     * Применить собранный вручную гибрид: локальная запись получает данные пользователя,
     * но ревизию сервера — следующий push пройдёт без нового конфликта.
     */
    suspend fun resolveConflictMerged(id: String, mergedJson: String) = mutex.withLock {
        val conflict = dao.conflict(id) ?: return@withLock
        val data = api.json.parseToJsonElement(mergedJson)
        applyChange(
            ChangeDto(
                entity = conflict.entity,
                entityId = conflict.entityId,
                op = "update",
                revision = conflict.serverRevision,
                data = data,
            ),
        )
        setSync(conflict.entity, conflict.entityId, conflict.serverRevision, pending = true)
        dao.deleteConflict(id)
        syncNowLocked()
    }

    private suspend fun uploadPendingAttachmentsLocked() {
        val token = tokenStore.load() ?: return
        val state = dao.state() ?: return
        for (attachment in attachmentDao.pendingUpload()) {
            val path = attachment.localPath ?: continue
            runCatching {
                val file = java.io.File(path)
                if (!file.exists()) return@runCatching
                api.uploadAttachment(
                    serverUrl = state.serverUrl,
                    token = token,
                    eventId = attachment.eventId,
                    attachmentId = attachment.id,
                    filename = attachment.filename,
                    contentType = attachment.contentType,
                    bytes = file.readBytes(),
                )
                attachmentDao.markUploaded(attachment.id, 0)
            }
        }
    }

    private suspend fun uploadClientLogsLocked() {
        val token = tokenStore.load() ?: return
        val state = dao.state() ?: return
        val entries = clientLogs.pending(50)
        if (entries.isEmpty()) return
        val response = api.pushClientLogs(
            serverUrl = state.serverUrl,
            token = token,
            logs = entries.map { entry ->
                ru.ite.family.data.sync.ClientLogDto(
                    level = entry.level,
                    tag = entry.tag,
                    message = entry.message,
                    stacktrace = entry.stacktrace,
                    context = entry.context,
                    createdAt = java.time.Instant.ofEpochMilli(entry.createdAt).toString(),
                )
            },
        )
        if (response.accepted > 0) clientLogs.ack(entries.size)
    }

    private suspend fun uploadPendingDocumentsLocked() {
        val token = tokenStore.load() ?: return
        val state = dao.state() ?: return
        for (document in documentDao.pendingUploads()) {
            val path = document.localPath ?: continue
            runCatching {
                val file = File(path)
                if (!file.exists()) return@runCatching
                val bytes = file.readBytes()
                val tags = documentDao.documentTags(document.id)
                    .mapNotNull { documentDao.tag(it.tagId)?.name }
                val uploaded = if (document.revision > 0) {
                    // Правка существующего TXT: сервер знает документ, меняем байты.
                    api.updateDocumentContent(
                        serverUrl = state.serverUrl,
                        token = token,
                        documentId = document.id,
                        baseRevision = document.revision,
                        filename = file.name,
                        bytes = bytes,
                    )
                } else {
                    api.uploadDocument(
                        serverUrl = state.serverUrl,
                        token = token,
                        documentId = document.id,
                        folderId = document.folderId,
                        name = document.name,
                        mime = document.mime,
                        filename = file.name,
                        tags = tags,
                        bytes = bytes,
                    )
                }
                documentDao.ackUpload(document.id, uploaded.revision)
                // Перечитали строку: пока шла загрузка, файл могли успеть
                // поправить в редакторе — тогда правка остаётся в очереди.
                val current = documentDao.document(document.id) ?: document
                val changedMeanwhile = current.updatedAt != document.updatedAt ||
                    current.localPath != document.localPath
                documentDao.upsertDocument(
                    if (changedMeanwhile) {
                        current.copy(
                            pendingUpload = true,
                            mime = uploaded.mime.ifBlank { current.mime },
                            revision = uploaded.revision,
                        )
                    } else {
                        current.copy(
                            pendingUpload = false,
                            pendingSync = false,
                            mime = uploaded.mime.ifBlank { document.mime },
                            size = if (uploaded.size > 0) uploaded.size else document.size,
                            sha256 = uploaded.sha256,
                            // Ревизия нужна сразу: иначе первая же правка
                            // метаданных уйдёт с base_revision=0 и сервер ответит конфликтом.
                            revision = uploaded.revision,
                        )
                    },
                )
            }.onFailure { error ->
                clientLogs.error(
                    "documents",
                    "Не удалось выгрузить файл ${document.name}",
                    error,
                    "upload",
                )
            }
        }
    }

    suspend fun uploadPendingDocuments() = mutex.withLock {
        uploadPendingDocumentsLocked()
    }

    suspend fun downloadDocument(id: String): ByteArray {
        val token = tokenStore.load() ?: error("Сервер не подключён")
        val state = dao.state() ?: error("Сервер не подключён")
        return api.downloadDocument(state.serverUrl, token, id)
    }

    suspend fun emptyTrash() = mutex.withLock {
        val token = tokenStore.load() ?: error("Сервер не подключён")
        val state = dao.state() ?: error("Сервер не подключён")
        api.emptyTrash(state.serverUrl, token)
        // Сервер прислал op=delete на очищенные записи — pull уберёт их локально.
        pullAll()
    }

    suspend fun uploadPendingAttachments() = mutex.withLock {
        uploadPendingAttachmentsLocked()
    }

    suspend fun downloadAttachment(id: String): ByteArray {
        val token = tokenStore.load() ?: error("Сервер не подключён")
        val state = dao.state() ?: error("Сервер не подключён")
        return api.downloadAttachment(state.serverUrl, token, id)
    }

    suspend fun deleteAttachment(id: String) {
        val token = tokenStore.load() ?: error("Сервер не подключён")
        val state = dao.state() ?: error("Сервер не подключён")
        runCatching { api.deleteAttachment(state.serverUrl, token, id) }
        attachmentDao.softDelete(id, System.currentTimeMillis())
    }

    private suspend fun markAllPending() {
        dao.markAllMembers()
        dao.markAllCategories()
        dao.markAllCards()
        dao.markAllItems()
        dao.markAllTasks()
        documentDao.markAllFolders()
        documentDao.markAllTags()
    }

    private suspend fun ack(entity: String, entityId: String, revision: Long) {
        when (entity) {
            "member" -> dao.ackMember(entityId, revision)
            "category" -> dao.ackCategory(entityId, revision)
            "task" -> dao.ackTask(entityId, revision)
            "shopping_card" -> dao.ackCard(entityId, revision)
            "shopping_item" -> dao.ackItem(entityId, revision)
            "event" -> dao.ackEvent(entityId, revision)
            "folder" -> documentDao.ackFolder(entityId, revision)
            "document" -> documentDao.ackDocument(entityId, revision)
            "tag" -> documentDao.ackTag(entityId, revision)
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
            "folder" -> documentDao.setFolderSync(entityId, revision, pending)
            "document" -> documentDao.setDocumentSync(entityId, revision, pending)
            "tag" -> documentDao.setTagSync(entityId, revision, pending)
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
                            seriesId = event.seriesId,
                            repeatWeekdays = event.repeatWeekdays,
                            repeatMonthlyDay = event.repeatMonthlyDay,
                            repeatUntilEpochDay = event.repeatUntilEpochDay,
                            reminderEnabled = event.reminderEnabled,
                            reminderMinutesBefore = event.reminderMinutesBefore,
                            participantIds = participants,
                        ),
                    )
                } else {
                    null
                },
            )
        }
        documentDao.pendingTags().forEach { tag ->
            changes += ChangeDto(
                entity = "tag",
                entityId = tag.id,
                op = opForEntity(tag.revision),
                baseRevision = tag.revision,
                data = api.json.encodeToJsonElement(
                    TagDto(tag.id, tag.name, isoMillis(tag.deletedAt)),
                ),
            )
        }
        documentDao.pendingFolders().forEach { folder ->
            changes += ChangeDto(
                entity = "folder",
                entityId = folder.id,
                op = opForEntity(folder.revision),
                baseRevision = folder.revision,
                data = api.json.encodeToJsonElement(
                    FolderDto(
                        folder.id,
                        folder.parentId,
                        folder.name,
                        folder.depth,
                        isoMillis(folder.deletedAt),
                    ),
                ),
            )
        }
        documentDao.pendingDocuments().filter { !it.pendingUpload }.forEach { document ->
            val tagIds = documentDao.documentTags(document.id).map { it.tagId }
            changes += ChangeDto(
                entity = "document",
                entityId = document.id,
                op = opForEntity(document.revision),
                baseRevision = document.revision,
                data = api.json.encodeToJsonElement(
                    DocumentDto(
                        id = document.id,
                        folderId = document.folderId,
                        name = document.name,
                        mime = document.mime,
                        size = document.size,
                        sha256 = document.sha256,
                        revision = document.revision,
                        tagIds = tagIds,
                        deletedAt = isoMillis(document.deletedAt),
                    ),
                ),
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
                            seriesId = task.seriesId,
                            repeatWeekdays = task.repeatWeekdays,
                            repeatMonthlyDay = task.repeatMonthlyDay,
                            repeatUntilEpochDay = task.repeatUntilEpochDay,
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

    /** Для документов удаление и восстановление идут обычным update с deleted_at. */
    private fun opForEntity(revision: Long): String = if (revision == 0L) "insert" else "update"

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
        // Локальная правка, ещё не ушедшая на сервер, важнее присланной версии:
        // иначе pull молча затрёт ввод, а конфликт так и не появится. Строку
        // пропускаем — следующий push увидит устаревшую ревизию и создаст конфликт.
        if (!pending && locallyPending(change.entity, change.entityId)) return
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
                        seriesId = dto.seriesId,
                        repeatWeekdays = dto.repeatWeekdays,
                        repeatMonthlyDay = dto.repeatMonthlyDay,
                        repeatUntilEpochDay = dto.repeatUntilEpochDay,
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
                        seriesId = dto.seriesId,
                        repeatWeekdays = dto.repeatWeekdays,
                        repeatMonthlyDay = dto.repeatMonthlyDay,
                        repeatUntilEpochDay = dto.repeatUntilEpochDay,
                        reminderEnabled = dto.reminderEnabled,
                        reminderMinutesBefore = dto.reminderMinutesBefore,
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
            "event_attachment" -> {
                val existing = dao.eventAttachment(change.entityId)
                if (change.op == "delete" || data == null) {
                    existing?.let {
                        dao.insertEventAttachment(
                            it.copy(deletedAt = System.currentTimeMillis()),
                        )
                    }
                    return
                }
                val dto = api.json.decodeFromJsonElement<AttachmentDto>(data)
                dao.insertEventAttachment(
                    EventAttachmentEntity(
                        id = dto.id,
                        eventId = dto.eventId,
                        filename = dto.filename,
                        contentType = dto.contentType,
                        size = dto.size,
                        localPath = existing?.localPath,
                        pendingUpload = existing?.pendingUpload ?: false,
                        revision = change.revision,
                        createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                    ),
                )
            }
            "folder" -> {
                val existing = documentDao.folder(change.entityId)
                if (change.op == "delete" || data == null) {
                    existing?.let { documentDao.hardDeleteFolder(it.id) }
                    return
                }
                val dto = api.json.decodeFromJsonElement<FolderDto>(data)
                documentDao.upsertFolder(
                    FolderEntity(
                        id = dto.id,
                        parentId = dto.parentId,
                        name = dto.name,
                        depth = dto.depth,
                        revision = change.revision,
                        pendingSync = pending,
                        createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                        updatedAt = System.currentTimeMillis(),
                        deletedAt = parseIsoMillis(dto.deletedAt),
                    ),
                )
            }
            "document" -> {
                val existing = documentDao.document(change.entityId)
                if (change.op == "delete" || data == null) {
                    existing?.let {
                        documentDao.clearDocumentTags(it.id)
                        documentDao.hardDeleteDocument(it.id)
                    }
                    return
                }
                val dto = api.json.decodeFromJsonElement<DocumentDto>(data)
                // Содержимое файла поменялось (TXT правили на другом телефоне):
                // старая локальная копия несёт прежний текст — убираем её.
                // Несохранённую правку (pendingUpload) не трогаем.
                val staleCopy = existing?.let { prev ->
                    prev.localPath?.takeIf { !prev.pendingUpload && prev.sha256 != dto.sha256 }
                }
                if (staleCopy != null) runCatching { File(staleCopy).delete() }
                documentDao.upsertDocument(
                    DocumentEntity(
                        id = dto.id,
                        folderId = dto.folderId,
                        name = dto.name,
                        mime = dto.mime,
                        size = dto.size,
                        sha256 = dto.sha256,
                        localPath = if (staleCopy != null) null else existing?.localPath,
                        pendingUpload = existing?.pendingUpload ?: false,
                        revision = change.revision,
                        pendingSync = pending,
                        createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                        updatedAt = System.currentTimeMillis(),
                        deletedAt = parseIsoMillis(dto.deletedAt),
                    ),
                )
                documentDao.clearDocumentTags(dto.id)
                if (dto.tagIds.isNotEmpty()) {
                    documentDao.addDocumentTags(dto.tagIds.map { DocumentTagEntity(dto.id, it) })
                }
            }
            "tag" -> {
                val existing = documentDao.tag(change.entityId)
                if (change.op == "delete" || data == null) {
                    existing?.let { documentDao.hardDeleteTag(it.id) }
                    return
                }
                val dto = api.json.decodeFromJsonElement<TagDto>(data)
                documentDao.upsertTag(
                    TagEntity(
                        id = dto.id,
                        name = dto.name,
                        revision = change.revision,
                        pendingSync = pending,
                        createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                        updatedAt = System.currentTimeMillis(),
                        deletedAt = parseIsoMillis(dto.deletedAt),
                    ),
                )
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

    /** Есть ли у строки локальные правки, ещё не отправленные на сервер. */
    private suspend fun locallyPending(entity: String, entityId: String): Boolean = when (entity) {
        "member" -> dao.member(entityId)?.pendingSync
        "category" -> dao.category(entityId)?.pendingSync
        "task" -> dao.task(entityId)?.pendingSync
        "event" -> dao.event(entityId)?.pendingSync
        "shopping_card" -> dao.card(entityId)?.pendingSync
        "shopping_item" -> dao.item(entityId)?.pendingSync
        "folder" -> documentDao.folder(entityId)?.pendingSync
        "document" -> documentDao.document(entityId)?.pendingSync
        "tag" -> documentDao.tag(entityId)?.pendingSync
        else -> null
    } == true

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
            "folder" -> documentDao.folder(entityId)?.let {
                documentDao.hardDeleteFolder(it.id)
            }
            "document" -> documentDao.document(entityId)?.let {
                documentDao.hardDeleteDocument(it.id)
            }
            "tag" -> documentDao.tag(entityId)?.let {
                documentDao.hardDeleteTag(it.id)
            }
        }
    }

    private suspend fun saveConflict(
        conflict: ServerConflict,
        local: ChangeDto?,
    ) {
        val localJson = local?.data?.toString().orEmpty()
        val title = runCatching {
            val element = local?.data?.jsonObject ?: conflict.server?.jsonObject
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
