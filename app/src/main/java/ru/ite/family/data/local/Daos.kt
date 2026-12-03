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
        "SELECT * FROM events WHERE deletedAt IS NULL AND startsAt >= :from " +
            "ORDER BY startsAt LIMIT :limit",
    )
    fun observeUpcoming(from: Long, limit: Int): Flow<List<EventWithParticipants>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(event: EventEntity)

    @Query("DELETE FROM event_participants WHERE eventId = :eventId")
    suspend fun clearParticipants(eventId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addParticipants(participants: List<EventParticipantEntity>)

    @Transaction
    suspend fun upsertWithParticipants(event: EventEntity, memberIds: List<String>) {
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

    @Query("UPDATE shopping_items SET title = :title, checked = 0, checkedAt = NULL, updatedAt = :now, position = :position, pendingSync = 1 WHERE id = :id")
    suspend fun reviveItem(id: String, title: String, position: Int, now: Long)

    @Query("UPDATE shopping_items SET deletedAt = :now, updatedAt = :now, pendingSync = 1 WHERE id = :id")
    suspend fun softDeleteItem(id: String, now: Long)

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
