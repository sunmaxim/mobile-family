package ru.ite.family.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface MemberDao {
    @Query("SELECT * FROM members WHERE deletedAt IS NULL ORDER BY kind DESC, createdAt")
    fun observeAll(): Flow<List<MemberEntity>>

    @Query("SELECT * FROM members WHERE deletedAt IS NULL AND kind = 'adult' ORDER BY createdAt")
    fun observeAdults(): Flow<List<MemberEntity>>

    @Query("SELECT COUNT(*) FROM members WHERE deletedAt IS NULL")
    suspend fun count(): Int

    @Query("SELECT * FROM members WHERE id = :id")
    suspend fun byId(id: String): MemberEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(member: MemberEntity)

    @Query("UPDATE members SET name = :name, updatedAt = :now, pendingSync = 1 WHERE id = :id")
    suspend fun rename(id: String, name: String, now: Long)

    @Query("UPDATE members SET avatar = :avatar, updatedAt = :now, pendingSync = 1 WHERE id = :id")
    suspend fun setAvatar(id: String, avatar: String?, now: Long)

    @Query("UPDATE members SET deletedAt = :now, updatedAt = :now, pendingSync = 1 WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories WHERE deletedAt IS NULL ORDER BY position, name")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT COUNT(*) FROM categories WHERE deletedAt IS NULL")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(categories: List<CategoryEntity>)

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun byId(id: String): CategoryEntity?
}

@Dao
interface EventDao {
    @Transaction
    @Query(
        "SELECT * FROM events WHERE deletedAt IS NULL AND startsAt >= :from AND startsAt < :to " +
            "ORDER BY startsAt",
    )
    fun observeBetween(from: Long, to: Long): Flow<List<EventWithParticipants>>

    @Transaction
    @Query(
        // Отменённые и выполненные не попадают в «Ближайшие» на «Сегодня»: там нужен
        // список того, что ещё предстоит. В «Активностях» они остаются видны в списках.
        // Событие «весь день» началось в 00:00 — весь день считаем его предстоящим,
        // иначе сегодняшняя ночёвка (и любой all-day сегодня) с экрана пропадает.
        "SELECT * FROM events WHERE deletedAt IS NULL " +
            "AND status NOT IN ('cancelled', 'done') " +
            "AND (startsAt >= :from OR (allDay = 1 AND startsAt >= :dayStart)) " +
            "ORDER BY startsAt LIMIT :limit",
    )
    fun observeUpcoming(
        from: Long,
        dayStart: Long,
        limit: Int,
    ): Flow<List<EventWithParticipants>>

    /** Все живые события — для поиска по всей базе, а не только в открытом месяце. */
    @Transaction
    @Query("SELECT * FROM events WHERE deletedAt IS NULL ORDER BY startsAt")
    fun observeAll(): Flow<List<EventWithParticipants>>

    @Query("SELECT * FROM events WHERE id = :id")
    suspend fun byId(id: String): EventEntity?

    @Query(
        "SELECT * FROM events WHERE deletedAt IS NULL AND status = 'planned' " +
            "AND reminderEnabled = 1 ORDER BY startsAt",
    )
    suspend fun upcomingForReminders(): List<EventEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(event: EventEntity)

    @Query("DELETE FROM event_participants WHERE eventId = :eventId")
    suspend fun clearParticipants(eventId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addParticipants(participants: List<EventParticipantEntity>)

    @Transaction
    suspend fun upsertWithParticipants(
        event: EventEntity,
        memberIds: List<String>,
    ) {
        upsert(event)
        clearParticipants(event.id)
        addParticipants(memberIds.map { EventParticipantEntity(event.id, it) })
    }

    @Query("UPDATE events SET status = :status, updatedAt = :now, pendingSync = 1 WHERE id = :id")
    suspend fun setStatus(id: String, status: String, now: Long)

    @Query("UPDATE events SET deletedAt = :now, updatedAt = :now, pendingSync = 1 WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)

    @Query(
        "SELECT * FROM events WHERE title = :title AND startsAt = :startsAt " +
            "ORDER BY CASE WHEN deletedAt IS NULL THEN 0 ELSE 1 END LIMIT 1",
    )
    suspend fun findByStart(title: String, startsAt: Long): EventEntity?

    @Query(
        "UPDATE events SET deletedAt = :now, updatedAt = :now, pendingSync = 1 " +
            "WHERE seriesId = :seriesId AND startsAt >= :from AND deletedAt IS NULL",
    )
    suspend fun softDeleteSeriesFrom(seriesId: String, from: Long, now: Long)
}

@Dao
interface EventAttachmentDao {
    @Query("SELECT * FROM event_attachments WHERE eventId = :eventId AND deletedAt IS NULL ORDER BY createdAt")
    fun observeForEvent(eventId: String): Flow<List<EventAttachmentEntity>>

    /** Вложения всех событий — чтобы показать скрепку в списках одним запросом. */
    @Query("SELECT * FROM event_attachments WHERE deletedAt IS NULL ORDER BY createdAt")
    fun observeAll(): Flow<List<EventAttachmentEntity>>

    @Query("SELECT * FROM event_attachments WHERE id = :id")
    suspend fun byId(id: String): EventAttachmentEntity?

    @Query("SELECT * FROM event_attachments WHERE eventId = :eventId AND deletedAt IS NULL")
    suspend fun forEvent(eventId: String): List<EventAttachmentEntity>

    @Query("DELETE FROM event_attachments WHERE id = :id")
    suspend fun hardDelete(id: String)

    @Query("SELECT * FROM event_attachments WHERE pendingUpload = 1 AND deletedAt IS NULL")
    suspend fun pendingUpload(): List<EventAttachmentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(attachment: EventAttachmentEntity)

    @Query("UPDATE event_attachments SET pendingUpload = 0, revision = :revision WHERE id = :id")
    suspend fun markUploaded(id: String, revision: Long)

    @Query("UPDATE event_attachments SET localPath = :path WHERE id = :id")
    suspend fun setLocalPath(id: String, path: String?)

    @Query("UPDATE event_attachments SET deletedAt = :now WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)
}

@Dao
interface TaskDao {
    @Transaction
    @Query(
        "SELECT * FROM tasks WHERE deletedAt IS NULL ORDER BY " +
            "CASE priority WHEN 'high' THEN 0 WHEN 'normal' THEN 1 ELSE 2 END, " +
            "dueDateEpochDay IS NULL, dueDateEpochDay, createdAt",
    )
    fun observeAll(): Flow<List<TaskWithAssignees>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(task: TaskEntity)

    @Query("DELETE FROM task_assignees WHERE taskId = :taskId")
    suspend fun clearAssignees(taskId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addAssignees(assignees: List<TaskAssigneeEntity>)

    @Transaction
    suspend fun upsertWithAssignees(task: TaskEntity, memberIds: List<String>) {
        upsert(task)
        clearAssignees(task.id)
        addAssignees(memberIds.map { TaskAssigneeEntity(task.id, it) })
    }

    @Query("UPDATE tasks SET status = :status, updatedAt = :now, pendingSync = 1 WHERE id = :id")
    suspend fun setStatus(id: String, status: String, now: Long)

    @Query("UPDATE tasks SET deletedAt = :now, updatedAt = :now, pendingSync = 1 WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)

    @Query(
        "SELECT * FROM tasks WHERE title = :title AND dueDateEpochDay = :dueDate " +
            "ORDER BY CASE WHEN deletedAt IS NULL THEN 0 ELSE 1 END LIMIT 1",
    )
    suspend fun findByDueDate(title: String, dueDate: Long): TaskEntity?

    @Query(
        "UPDATE tasks SET deletedAt = :now, updatedAt = :now, pendingSync = 1 " +
            "WHERE seriesId = :seriesId AND dueDateEpochDay >= :from AND deletedAt IS NULL",
    )
    suspend fun softDeleteSeriesFrom(seriesId: String, from: Long, now: Long)
}

@Dao
interface ShoppingDao {
    @Transaction
    @Query(
        "SELECT * FROM shopping_cards WHERE deletedAt IS NULL " +
            "ORDER BY CASE status WHEN 'active' THEN 0 ELSE 1 END, createdAt DESC",
    )
    fun observeCards(): Flow<List<ShoppingCardWithItems>>

    @Transaction
    @Query("SELECT * FROM shopping_cards WHERE id = :id AND deletedAt IS NULL")
    fun observeCard(id: String): Flow<ShoppingCardWithItems?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCard(card: ShoppingCardEntity)

    @Query("SELECT * FROM shopping_cards WHERE id = :id AND deletedAt IS NULL")
    suspend fun cardById(id: String): ShoppingCardEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertItem(item: ShoppingItemEntity)

    @Query(
        "SELECT * FROM shopping_items WHERE cardId = :cardId AND deletedAt IS NULL " +
            "AND lower(trim(title)) = lower(trim(:title)) LIMIT 1",
    )
    suspend fun findItem(cardId: String, title: String): ShoppingItemEntity?

    @Query(
        "SELECT COALESCE(MAX(position), 0) FROM shopping_items " +
            "WHERE cardId = :cardId AND deletedAt IS NULL",
    )
    suspend fun maxPosition(cardId: String): Int

    @Query(
        "SELECT COALESCE(MIN(position), 0) FROM shopping_items " +
            "WHERE cardId = :cardId AND deletedAt IS NULL",
    )
    suspend fun minPosition(cardId: String): Int

    @Query("UPDATE shopping_cards SET status = :status, archivedAt = :archivedAt, updatedAt = :now, pendingSync = 1 WHERE id = :id")
    suspend fun setCardStatus(id: String, status: String, archivedAt: Long?, now: Long)

    @Query("UPDATE shopping_items SET checked = :checked, checkedAt = :checkedAt, updatedAt = :now, pendingSync = 1 WHERE id = :id")
    suspend fun setItemChecked(id: String, checked: Boolean, checkedAt: Long?, now: Long)

    @Query("UPDATE shopping_items SET title = :title, updatedAt = :now, pendingSync = 1 WHERE id = :id")
    suspend fun renameItem(id: String, title: String, now: Long)

    @Query("UPDATE shopping_items SET title = :title, checked = 0, checkedAt = NULL, updatedAt = :now, position = :position, pendingSync = 1 WHERE id = :id")
    suspend fun reviveItem(id: String, title: String, position: Int, now: Long)

    @Query("UPDATE shopping_items SET deletedAt = :now, updatedAt = :now, pendingSync = 1 WHERE id = :id")
    suspend fun softDeleteItem(id: String, now: Long)

    @Query("UPDATE shopping_items SET deletedAt = NULL, updatedAt = :now, pendingSync = 1 WHERE id = :id")
    suspend fun restoreItem(id: String, now: Long)

    @Query("UPDATE shopping_cards SET deletedAt = :now, updatedAt = :now, pendingSync = 1 WHERE id = :id")
    suspend fun softDeleteCard(id: String, now: Long)
}

@Dao
interface SyncDao {
    @Query("SELECT * FROM tasks WHERE pendingSync = 1")
    suspend fun pendingTasks(): List<TaskEntity>

    @Query("SELECT * FROM shopping_cards WHERE pendingSync = 1")
    suspend fun pendingCards(): List<ShoppingCardEntity>

    @Query("SELECT * FROM shopping_items WHERE pendingSync = 1")
    suspend fun pendingItems(): List<ShoppingItemEntity>

    @Query("SELECT * FROM members WHERE pendingSync = 1")
    suspend fun pendingMembers(): List<MemberEntity>

    @Query("SELECT * FROM categories WHERE pendingSync = 1")
    suspend fun pendingCategories(): List<CategoryEntity>

    @Query("SELECT * FROM events WHERE pendingSync = 1")
    suspend fun pendingEvents(): List<EventEntity>

    @Query("SELECT * FROM event_attachments WHERE id = :id")
    suspend fun eventAttachment(id: String): EventAttachmentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEventAttachment(attachment: EventAttachmentEntity)

    @Query("SELECT * FROM event_participants WHERE eventId = :eventId")
    suspend fun eventParticipants(eventId: String): List<EventParticipantEntity>

    @Query("UPDATE tasks SET revision = :revision, pendingSync = 0 WHERE id = :id")
    suspend fun ackTask(id: String, revision: Long)

    @Query("UPDATE shopping_cards SET revision = :revision, pendingSync = 0 WHERE id = :id")
    suspend fun ackCard(id: String, revision: Long)

    @Query("UPDATE shopping_items SET revision = :revision, pendingSync = 0 WHERE id = :id")
    suspend fun ackItem(id: String, revision: Long)

    @Query("UPDATE members SET revision = :revision, pendingSync = 0 WHERE id = :id")
    suspend fun ackMember(id: String, revision: Long)

    @Query("UPDATE categories SET revision = :revision, pendingSync = 0 WHERE id = :id")
    suspend fun ackCategory(id: String, revision: Long)

    @Query("UPDATE events SET revision = :revision, pendingSync = 0 WHERE id = :id")
    suspend fun ackEvent(id: String, revision: Long)

    @Query("SELECT * FROM task_assignees WHERE taskId = :taskId")
    suspend fun assigneesFor(taskId: String): List<TaskAssigneeEntity>

    @Query("DELETE FROM task_assignees WHERE taskId = :taskId")
    suspend fun clearAssignees(taskId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addAssignees(assignees: List<TaskAssigneeEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTask(task: TaskEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCard(card: ShoppingCardEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItem(item: ShoppingItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMember(member: MemberEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategory(category: CategoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvent(event: EventEntity)

    @Query("DELETE FROM event_participants WHERE eventId = :eventId")
    suspend fun clearEventParticipants(eventId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addEventParticipants(participants: List<EventParticipantEntity>)

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun task(id: String): TaskEntity?

    @Query("SELECT * FROM shopping_cards WHERE id = :id")
    suspend fun card(id: String): ShoppingCardEntity?

    @Query("SELECT * FROM shopping_items WHERE id = :id")
    suspend fun item(id: String): ShoppingItemEntity?

    @Query("SELECT * FROM members WHERE id = :id")
    suspend fun member(id: String): MemberEntity?

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun category(id: String): CategoryEntity?

    @Query("SELECT * FROM events WHERE id = :id")
    suspend fun event(id: String): EventEntity?

    @Query("SELECT * FROM sync_state WHERE id = 1")
    suspend fun state(): SyncStateEntity?

    @Query("SELECT * FROM sync_state WHERE id = 1")
    fun observeState(): Flow<SyncStateEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveState(state: SyncStateEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addConflict(conflict: SyncConflictEntity)

    @Query("SELECT * FROM sync_conflicts ORDER BY createdAt")
    fun observeConflicts(): Flow<List<SyncConflictEntity>>

    @Query("SELECT * FROM sync_conflicts WHERE id = :id")
    suspend fun conflict(id: String): SyncConflictEntity?

    @Query("SELECT COUNT(*) FROM sync_conflicts")
    fun observeConflictCount(): Flow<Int>

    @Query("DELETE FROM sync_conflicts WHERE id = :id")
    suspend fun deleteConflict(id: String)

    @Query("UPDATE tasks SET pendingSync = 1")
    suspend fun markAllTasks()

    @Query("UPDATE shopping_cards SET pendingSync = 1")
    suspend fun markAllCards()

    @Query("UPDATE shopping_items SET pendingSync = 1")
    suspend fun markAllItems()

    @Query("UPDATE members SET pendingSync = 1")
    suspend fun markAllMembers()

    @Query("UPDATE categories SET pendingSync = 1")
    suspend fun markAllCategories()

    @Query("UPDATE events SET pendingSync = 1")
    suspend fun markAllEvents()

    @Query("UPDATE tasks SET revision = :revision, pendingSync = :pending WHERE id = :id")
    suspend fun setTaskSync(id: String, revision: Long, pending: Boolean)

    @Query("UPDATE shopping_cards SET revision = :revision, pendingSync = :pending WHERE id = :id")
    suspend fun setCardSync(id: String, revision: Long, pending: Boolean)

    @Query("UPDATE shopping_items SET revision = :revision, pendingSync = :pending WHERE id = :id")
    suspend fun setItemSync(id: String, revision: Long, pending: Boolean)

    @Query("UPDATE members SET revision = :revision, pendingSync = :pending WHERE id = :id")
    suspend fun setMemberSync(id: String, revision: Long, pending: Boolean)

    @Query("UPDATE categories SET revision = :revision, pendingSync = :pending WHERE id = :id")
    suspend fun setCategorySync(id: String, revision: Long, pending: Boolean)

    @Query("UPDATE events SET revision = :revision, pendingSync = :pending WHERE id = :id")
    suspend fun setEventSync(id: String, revision: Long, pending: Boolean)
}

@Dao
interface DocumentDao {
    @Query("SELECT * FROM folders WHERE deletedAt IS NULL ORDER BY name")
    fun observeFolders(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folders WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun observeTrashFolders(): Flow<List<FolderEntity>>

    /** Все папки, включая удалённые: каскадное восстановление из корзины. */
    @Query("SELECT * FROM folders")
    suspend fun foldersIncludingDeleted(): List<FolderEntity>

    /** Все файлы, включая удалённые: каскадное восстановление из корзины. */
    @Query("SELECT * FROM documents")
    suspend fun documentsIncludingDeleted(): List<DocumentEntity>

    @Query(
        "SELECT * FROM documents WHERE deletedAt IS NULL AND folderId IS :folderId " +
            "ORDER BY name",
    )
    fun observeDocuments(folderId: String?): Flow<List<DocumentWithTags>>

    @Query("SELECT * FROM documents WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun observeTrashDocuments(): Flow<List<DocumentWithTags>>

    @Query("SELECT * FROM documents WHERE deletedAt IS NULL ORDER BY name")
    fun observeAllDocuments(): Flow<List<DocumentWithTags>>

    @Query("SELECT * FROM tags WHERE deletedAt IS NULL ORDER BY name")
    fun observeTags(): Flow<List<TagEntity>>

    @Query("SELECT * FROM documents WHERE id = :id")
    suspend fun document(id: String): DocumentEntity?

    @Query("SELECT * FROM folders WHERE id = :id")
    suspend fun folder(id: String): FolderEntity?

    @Query("SELECT * FROM folders WHERE deletedAt IS NULL")
    suspend fun folders(): List<FolderEntity>

    @Query("SELECT * FROM folders WHERE parentId IS :parentId AND deletedAt IS NULL")
    suspend fun children(parentId: String?): List<FolderEntity>

    @Query("SELECT * FROM documents WHERE folderId IS :folderId AND deletedAt IS NULL")
    suspend fun documentsIn(folderId: String?): List<DocumentEntity>

    @Query("SELECT * FROM tags WHERE name = :name AND deletedAt IS NULL LIMIT 1")
    suspend fun tagByName(name: String): TagEntity?

    @Query("SELECT * FROM tags WHERE id = :id")
    suspend fun tag(id: String): TagEntity?

    @Query("SELECT * FROM documents WHERE pendingUpload = 1 AND deletedAt IS NULL")
    suspend fun pendingUploads(): List<DocumentEntity>

    @Query("SELECT * FROM folders WHERE pendingSync = 1")
    suspend fun pendingFolders(): List<FolderEntity>

    @Query("SELECT * FROM documents WHERE pendingSync = 1")
    suspend fun pendingDocuments(): List<DocumentEntity>

    @Query("SELECT * FROM tags WHERE pendingSync = 1")
    suspend fun pendingTags(): List<TagEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFolder(folder: FolderEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDocument(document: DocumentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTag(tag: TagEntity)

    @Query("SELECT * FROM document_tags WHERE documentId = :documentId")
    suspend fun documentTags(documentId: String): List<DocumentTagEntity>

    @Query("DELETE FROM document_tags WHERE documentId = :documentId")
    suspend fun clearDocumentTags(documentId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addDocumentTags(tags: List<DocumentTagEntity>)

    @Query("DELETE FROM documents WHERE id = :id")
    suspend fun hardDeleteDocument(id: String)

    @Query("DELETE FROM folders WHERE id = :id")
    suspend fun hardDeleteFolder(id: String)

    @Query("DELETE FROM tags WHERE id = :id")
    suspend fun hardDeleteTag(id: String)

    @Query("UPDATE folders SET revision = :revision, pendingSync = 0 WHERE id = :id")
    suspend fun ackFolder(id: String, revision: Long)

    @Query("UPDATE documents SET revision = :revision, pendingSync = 0 WHERE id = :id")
    suspend fun ackDocument(id: String, revision: Long)

    @Query("UPDATE tags SET revision = :revision, pendingSync = 0 WHERE id = :id")
    suspend fun ackTag(id: String, revision: Long)

    @Query("UPDATE documents SET localPath = :path WHERE id = :id")
    suspend fun setLocalPath(id: String, path: String?)

    @Query("UPDATE documents SET pendingUpload = 0, revision = :revision WHERE id = :id")
    suspend fun ackUpload(id: String, revision: Long)

    @Query("UPDATE folders SET revision = :revision, pendingSync = :pending WHERE id = :id")
    suspend fun setFolderSync(id: String, revision: Long, pending: Boolean)

    @Query("UPDATE documents SET revision = :revision, pendingSync = :pending WHERE id = :id")
    suspend fun setDocumentSync(id: String, revision: Long, pending: Boolean)

    @Query("UPDATE tags SET revision = :revision, pendingSync = :pending WHERE id = :id")
    suspend fun setTagSync(id: String, revision: Long, pending: Boolean)

    @Query("UPDATE folders SET pendingSync = 1")
    suspend fun markAllFolders()

    @Query("UPDATE tags SET pendingSync = 1")
    suspend fun markAllTags()
}
