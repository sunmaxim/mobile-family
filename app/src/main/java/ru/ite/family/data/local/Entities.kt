package ru.ite.family.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "members", indices = [Index("kind")])
data class MemberEntity(
    @PrimaryKey val id: String,
    val name: String,
    val kind: String,
    val color: Long,
    val avatar: String? = null,
    val revision: Long = 0,
    val pendingSync: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null,
)

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val emoji: String,
    val color: Long,
    val position: Int,
    val revision: Long = 0,
    val pendingSync: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null,
)

@Entity(tableName = "events", indices = [Index("startsAt"), Index("categoryId")])
data class EventEntity(
    @PrimaryKey val id: String,
    val categoryId: String,
    val title: String,
    val placeName: String = "",
    val address: String = "",
    val startsAt: Long,
    val durationMin: Int = 60,
    val allDay: Boolean = false,
    val note: String = "",
    val status: String = "planned",
    val seriesId: String? = null,
    val repeatWeekdays: Int = 0,
    val repeatMonthlyDay: Int = 0,
    val repeatUntilEpochDay: Long? = null,
    val revision: Long = 0,
    val pendingSync: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null,
)

@Entity(tableName = "event_participants", primaryKeys = ["eventId", "memberId"])
data class EventParticipantEntity(
    val eventId: String,
    val memberId: String,
)

@Entity(tableName = "tasks", indices = [Index("status"), Index("dueDateEpochDay")])
data class TaskEntity(
    @PrimaryKey val id: String,
    val title: String,
    val description: String = "",
    val dueDateEpochDay: Long? = null,
    val dueTimeMinutes: Int? = null,
    val priority: String = "normal",
    val status: String = "open",
    val seriesId: String? = null,
    val repeatWeekdays: Int = 0,
    val repeatMonthlyDay: Int = 0,
    val repeatUntilEpochDay: Long? = null,
    val revision: Long = 0,
    val pendingSync: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null,
)

@Entity(tableName = "task_assignees", primaryKeys = ["taskId", "memberId"])
data class TaskAssigneeEntity(
    val taskId: String,
    val memberId: String,
)

@Entity(tableName = "shopping_cards", indices = [Index("status")])
data class ShoppingCardEntity(
    @PrimaryKey val id: String,
    val title: String,
    val status: String = "active",
    val archivedAt: Long? = null,
    val revision: Long = 0,
    val pendingSync: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null,
)

@Entity(tableName = "shopping_items", indices = [Index("cardId")])
data class ShoppingItemEntity(
    @PrimaryKey val id: String,
    val cardId: String,
    val title: String,
    val checked: Boolean = false,
    val checkedAt: Long? = null,
    val position: Int = 0,
    val revision: Long = 0,
    val pendingSync: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null,
)

@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey val id: Int = 1,
    val serverUrl: String = "",
    val deviceId: String? = null,
    val memberId: String? = null,
    val cursor: Long = 0,
    val lastSyncAt: Long? = null,
    val lastError: String? = null,
)

@Entity(tableName = "sync_conflicts")
data class SyncConflictEntity(
    @PrimaryKey val id: String,
    val entity: String,
    val entityId: String,
    val title: String,
    val serverJson: String,
    val localJson: String,
    val serverRevision: Long,
    val createdAt: Long = System.currentTimeMillis(),
)
