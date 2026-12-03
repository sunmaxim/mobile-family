package ru.ite.family.data.local

import androidx.room.Embedded
import androidx.room.Junction
import androidx.room.Relation

data class TaskWithAssignees(
    @Embedded val task: TaskEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(
            value = TaskAssigneeEntity::class,
            parentColumn = "taskId",
            entityColumn = "memberId",
        ),
    )
    val assignees: List<MemberEntity> = emptyList(),
)

data class EventWithParticipants(
    @Embedded val event: EventEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(
            value = EventParticipantEntity::class,
            parentColumn = "eventId",
            entityColumn = "memberId",
        ),
    )
    val participants: List<MemberEntity> = emptyList(),
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(
            value = EventTicketHolderEntity::class,
            parentColumn = "eventId",
            entityColumn = "memberId",
        ),
    )
    val ticketHolders: List<MemberEntity> = emptyList(),
)

data class ShoppingCardWithItems(
    @Embedded val card: ShoppingCardEntity,
    @Relation(parentColumn = "id", entityColumn = "cardId")
    val items: List<ShoppingItemEntity> = emptyList(),
)

/**
 * Пункты без удалённых: `@Relation` не умеет фильтровать, а после корзины пункт
 * остаётся в `items` с `deletedAt` и продолжал бы висеть в списке и в счётчиках.
 */
val ShoppingCardWithItems.liveItems: List<ShoppingItemEntity>
    get() = items.filter { it.deletedAt == null }

data class DocumentWithTags(
    @Embedded val document: DocumentEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(
            value = DocumentTagEntity::class,
            parentColumn = "documentId",
            entityColumn = "tagId",
        ),
    )
    val tags: List<TagEntity> = emptyList(),
)
