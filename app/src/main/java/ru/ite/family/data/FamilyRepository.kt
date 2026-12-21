package ru.ite.family.data

import ru.ite.family.data.local.CategoryEntity
import ru.ite.family.data.local.DocumentEntity
import ru.ite.family.data.local.DocumentTagEntity
import ru.ite.family.data.local.DocumentWithTags
import ru.ite.family.data.local.FolderEntity
import ru.ite.family.data.local.TagEntity
import ru.ite.family.data.local.EventAttachmentEntity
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
    private val attachmentDao = db.eventAttachmentDao()
    private val documentDao = db.documentDao()
    private val taskDao = db.taskDao()
    private val shoppingDao = db.shoppingDao()

    val members: Flow<List<MemberEntity>> = memberDao.observeAll()
    val adults: Flow<List<MemberEntity>> = memberDao.observeAdults()
    val categories: Flow<List<CategoryEntity>> = categoryDao.observeAll()
    val tasks: Flow<List<TaskWithAssignees>> = taskDao.observeAll()
    val cards: Flow<List<ShoppingCardWithItems>> = shoppingDao.observeCards()

    val allEvents: Flow<List<EventWithParticipants>> = eventDao.observeAll()

    fun eventsBetween(from: Long, to: Long): Flow<List<EventWithParticipants>> =
        eventDao.observeBetween(from, to)

    val allAttachments: Flow<List<EventAttachmentEntity>> = attachmentDao.observeAll()

    fun attachmentsFor(eventId: String): Flow<List<EventAttachmentEntity>> =
        attachmentDao.observeForEvent(eventId)

    suspend fun attachment(id: String): EventAttachmentEntity? = attachmentDao.byId(id)

    suspend fun attachmentsForEvent(eventId: String): List<EventAttachmentEntity> =
        attachmentDao.forEvent(eventId)

    suspend fun hardDeleteAttachment(id: String) = attachmentDao.hardDelete(id)

    suspend fun saveAttachment(attachment: EventAttachmentEntity) = attachmentDao.upsert(attachment)

    suspend fun setAttachmentPath(id: String, path: String?) = attachmentDao.setLocalPath(id, path)

    fun upcomingEvents(
        from: Long,
        dayStart: Long,
        limit: Int = 5,
    ): Flow<List<EventWithParticipants>> = eventDao.observeUpcoming(from, dayStart, limit)

    val folders: Flow<List<FolderEntity>> = documentDao.observeFolders()
    val trashFolders: Flow<List<FolderEntity>> = documentDao.observeTrashFolders()
    val trashDocuments: Flow<List<DocumentWithTags>> = documentDao.observeTrashDocuments()
    val allDocuments: Flow<List<DocumentWithTags>> = documentDao.observeAllDocuments()
    val tags: Flow<List<TagEntity>> = documentDao.observeTags()

    fun documents(folderId: String?): Flow<List<DocumentWithTags>> =
        documentDao.observeDocuments(folderId)

    suspend fun folder(id: String): FolderEntity? = documentDao.folder(id)

    suspend fun activeFolders(): List<FolderEntity> = documentDao.folders()

    suspend fun documentsInFolder(folderId: String?): List<DocumentEntity> =
        documentDao.documentsIn(folderId)

    suspend fun documentItem(id: String): DocumentEntity? = documentDao.document(id)

    suspend fun documentTags(id: String): List<String> =
        documentDao.documentTags(id).mapNotNull { documentDao.tag(it.tagId)?.name }

    /** Создаёт папку, проверяя лимит в 5 уровней (BR-004 R1–R2). */
    suspend fun createFolder(parentId: String?, name: String): FolderEntity {
        val parent = parentId?.let { documentDao.folder(it) }
        val depth = (parent?.depth ?: 0) + 1
        require(depth <= 5) { "Папки можно вкладывать не глубже 5 уровней" }
        val folder = FolderEntity(
            id = UUID.randomUUID().toString(),
            parentId = parent?.id,
            name = name.trim().take(200),
            depth = depth,
            pendingSync = true,
        )
        documentDao.upsertFolder(folder)
        return folder
    }

    suspend fun renameFolder(id: String, name: String) {
        val folder = documentDao.folder(id) ?: return
        documentDao.upsertFolder(
            folder.copy(
                name = name.trim().take(200),
                updatedAt = System.currentTimeMillis(),
                pendingSync = true,
            ),
        )
    }

    /** Перемещение с пересчётом глубины и проверкой поддерева. */
    suspend fun moveFolder(id: String, parentId: String?) {
        val folder = documentDao.folder(id) ?: return
        val all = documentDao.folders().associateBy { it.id }
        var cursor = parentId
        while (cursor != null) {
            require(cursor != id) { "Нельзя переместить папку внутрь себя" }
            cursor = all[cursor]?.parentId
        }
        val newDepth = (parentId?.let { all[it]?.depth } ?: 0) + 1
        val subtree = mutableListOf<FolderEntity>()
        val stack = mutableListOf(folder)
        while (stack.isNotEmpty()) {
            val current = stack.removeAt(stack.lastIndex)
            subtree += current
            val children = all.values.filter { it.parentId == current.id }
            stack += children
        }
        val span = subtree.maxOf { it.depth } - folder.depth
        require(newDepth + span <= 5) { "Папки можно вкладывать не глубже 5 уровней" }
        val delta = newDepth - folder.depth
        subtree.forEach { item ->
            documentDao.upsertFolder(
                item.copy(
                    parentId = if (item.id == folder.id) parentId else item.parentId,
                    depth = item.depth + delta,
                    updatedAt = System.currentTimeMillis(),
                    pendingSync = true,
                ),
            )
        }
    }

    /** Удаление папки целиком: каскад на вложенные папки и файлы. */
    suspend fun deleteFolder(id: String) {
        val all = documentDao.folders().associateBy { it.id }
        val now = System.currentTimeMillis()
        val stack = mutableListOf(id)
        while (stack.isNotEmpty()) {
            val current = stack.removeAt(stack.lastIndex)
            documentDao.folder(current)?.let {
                documentDao.upsertFolder(
                    it.copy(deletedAt = now, updatedAt = now, pendingSync = true),
                )
            }
            documentDao.documentsIn(current).forEach { document ->
                documentDao.upsertDocument(
                    document.copy(deletedAt = now, updatedAt = now, pendingSync = true),
                )
            }
            stack += all.values.filter { it.parentId == current }.map { it.id }
        }
    }

    suspend fun deleteDocument(id: String) {
        val document = documentDao.document(id) ?: return
        val now = System.currentTimeMillis()
        documentDao.upsertDocument(
            document.copy(deletedAt = now, updatedAt = now, pendingSync = true),
        )
    }

    /**
     * Возврат файла из корзины — локально: синк отправит обычный update
     * с `deleted_at = null`, серверу не нужно отдельное «восстановить».
     * Так «Вернуть» работает и без связи.
     */
    suspend fun restoreDocument(id: String) {
        val document = documentDao.document(id) ?: return
        documentDao.upsertDocument(
            document.copy(
                deletedAt = null,
                updatedAt = System.currentTimeMillis(),
                pendingSync = true,
            ),
        )
    }

    /** Возврат папки вместе с вложенными папками и файлами (как удалялась). */
    suspend fun restoreFolder(id: String) {
        val now = System.currentTimeMillis()
        val folders = documentDao.foldersIncludingDeleted()
        val documents = documentDao.documentsIncludingDeleted()
        val stack = mutableListOf(id)
        while (stack.isNotEmpty()) {
            val current = stack.removeAt(stack.lastIndex)
            folders.firstOrNull { it.id == current }?.let { folder ->
                documentDao.upsertFolder(
                    folder.copy(deletedAt = null, updatedAt = now, pendingSync = true),
                )
            }
            documents.filter { it.folderId == current }.forEach { document ->
                documentDao.upsertDocument(
                    document.copy(deletedAt = null, updatedAt = now, pendingSync = true),
                )
            }
            stack += folders.filter { it.parentId == current }.map { it.id }
        }
    }

    suspend fun renameDocument(id: String, name: String) {
        val document = documentDao.document(id) ?: return
        documentDao.upsertDocument(
            document.copy(
                name = name.trim().take(200),
                updatedAt = System.currentTimeMillis(),
                pendingSync = true,
            ),
        )
    }

    suspend fun moveDocument(id: String, folderId: String?) {
        val document = documentDao.document(id) ?: return
        documentDao.upsertDocument(
            document.copy(
                folderId = folderId,
                updatedAt = System.currentTimeMillis(),
                pendingSync = true,
            ),
        )
    }

    /** Теги по именам: недостающие создаются локально и уедут в синк. */
    suspend fun setDocumentTags(id: String, names: List<String>) {
        val document = documentDao.document(id) ?: return
        val links = mutableListOf<DocumentTagEntity>()
        names.map { it.trim().removePrefix("#").lowercase().take(60) }
            .filter { it.isNotEmpty() }
            .distinct()
            .forEach { name ->
                val tag = documentDao.tagByName(name) ?: TagEntity(
                    id = UUID.randomUUID().toString(),
                    name = name,
                    pendingSync = true,
                ).also { documentDao.upsertTag(it) }
                links += DocumentTagEntity(id, tag.id)
            }
        documentDao.clearDocumentTags(id)
        documentDao.addDocumentTags(links)
        documentDao.upsertDocument(
            document.copy(updatedAt = System.currentTimeMillis(), pendingSync = true),
        )
    }

    /** Локальная запись файла: байты уедут отдельной загрузкой при синке. */
    suspend fun addLocalDocument(
        folderId: String?,
        name: String,
        mime: String,
        size: Long,
        localPath: String,
    ): DocumentEntity {
        val now = System.currentTimeMillis()
        val document = DocumentEntity(
            id = UUID.randomUUID().toString(),
            folderId = folderId,
            name = name.trim().take(200),
            mime = mime,
            size = size,
            localPath = localPath,
            pendingUpload = true,
            createdAt = now,
            updatedAt = now,
        )
        documentDao.upsertDocument(document)
        return document
    }

    suspend fun setDocumentPath(id: String, path: String?) =
        documentDao.setLocalPath(id, path)

    /** Текст сохранён в редакторе: файл и размер новые, содержимое ждёт выгрузки. */
    suspend fun markDocumentEdited(id: String, localPath: String, size: Long) {
        val document = documentDao.document(id) ?: return
        documentDao.upsertDocument(
            document.copy(
                localPath = localPath,
                size = size,
                pendingUpload = true,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    /** Сколько объектов уйдёт в корзину вместе с папкой — для предупреждения. */
    suspend fun folderContentsCount(id: String): Pair<Int, Int> {
        val all = documentDao.folders()
        val stack = mutableListOf(id)
        var folderCount = 0
        var fileCount = 0
        while (stack.isNotEmpty()) {
            val current = stack.removeAt(stack.lastIndex)
            fileCount += documentDao.documentsIn(current).size
            val children = all.filter { it.parentId == current }
            folderCount += children.size
            stack += children.map { it.id }
        }
        return folderCount to fileCount
    }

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
            Triple("Собачки", "🐶", 0xFFB57A4BL),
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

    suspend fun saveEvent(
        event: EventEntity,
        participantIds: List<String> = emptyList(),
    ) {
        eventDao.upsertWithParticipants(
            event.copy(updatedAt = System.currentTimeMillis(), pendingSync = true),
            participantIds,
        )
    }

    /**
     * Создаёт/обновляет серию: будущие вхождения пересоздаются по правилу.
     * Повторяемость хранится в самих событиях (seriesId + правило), отдельной таблицы нет.
     */
    suspend fun saveEventSeries(
        event: EventEntity,
        participantIds: List<String>,
    ) {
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
                val base = existing ?: event.copy(
                    id = UUID.randomUUID().toString(),
                    createdAt = now,
                    revision = 0,
                )
                eventDao.upsertWithParticipants(
                    base.copy(
                        // Правка серии должна разойтись по всем вхождениям,
                        // а не только поменять расписание.
                        categoryId = event.categoryId,
                        title = event.title,
                        placeName = event.placeName,
                        address = event.address,
                        durationMin = event.durationMin,
                        allDay = event.allDay,
                        note = event.note,
                        status = existing?.status ?: event.status,
                        reminderEnabled = event.reminderEnabled,
                        reminderMinutesBefore = event.reminderMinutesBefore,
                        startsAt = startsAt,
                        seriesId = seriesId,
                        repeatWeekdays = event.repeatWeekdays,
                        repeatMonthlyDay = event.repeatMonthlyDay,
                        repeatUntilEpochDay = event.repeatUntilEpochDay,
                        revision = existing?.revision ?: 0,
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

    suspend fun upcomingForReminders(): List<EventEntity> = eventDao.upcomingForReminders()

    suspend fun eventForReminder(id: String): EventEntity? = eventDao.byId(id)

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
                val base = existing ?: task.copy(
                    id = UUID.randomUUID().toString(),
                    createdAt = now,
                    revision = 0,
                )
                taskDao.upsertWithAssignees(
                    base.copy(
                        title = task.title,
                        description = task.description,
                        priority = task.priority,
                        status = existing?.status ?: task.status,
                        dueDateEpochDay = date.toEpochDay(),
                        dueTimeMinutes = task.dueTimeMinutes,
                        seriesId = seriesId,
                        repeatWeekdays = task.repeatWeekdays,
                        repeatMonthlyDay = task.repeatMonthlyDay,
                        repeatUntilEpochDay = task.repeatUntilEpochDay,
                        revision = existing?.revision ?: 0,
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

    suspend fun renameItem(id: String, title: String) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        shoppingDao.renameItem(id, clean, System.currentTimeMillis())
    }

    suspend fun deleteItem(id: String) {
        shoppingDao.softDeleteItem(id, System.currentTimeMillis())
    }

    suspend fun restoreItem(id: String) {
        shoppingDao.restoreItem(id, System.currentTimeMillis())
    }
}
