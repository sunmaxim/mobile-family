package ru.ite.family.data.sync

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class FamilyDto(
    val id: String,
    val name: String = "Семья",
)

@Serializable
data class MemberDto(
    val id: String,
    val name: String,
    val kind: String = "adult",
    val color: String = "#2563EB",
    val avatar: String? = null,
)

@Serializable
data class CategoryDto(
    val id: String,
    val name: String,
    val icon: String = "",
    val color: String = "#2563EB",
    val position: Int = 0,
)

@Serializable
data class EventDto(
    val id: String,
    @SerialName("category_id") val categoryId: String? = null,
    val title: String,
    @SerialName("place_name") val placeName: String = "",
    val address: String = "",
    @SerialName("starts_at") val startsAt: String,
    @SerialName("duration_min") val durationMin: Int = 60,
    @SerialName("all_day") val allDay: Boolean = false,
    val note: String = "",
    val status: String = "planned",
    @SerialName("series_id") val seriesId: String? = null,
    @SerialName("repeat_weekdays") val repeatWeekdays: Int = 0,
    @SerialName("repeat_monthly_day") val repeatMonthlyDay: Int = 0,
    @SerialName("repeat_until_epoch_day") val repeatUntilEpochDay: Long? = null,
    @SerialName("reminder_enabled") val reminderEnabled: Boolean = true,
    @SerialName("reminder_minutes_before") val reminderMinutesBefore: Int? = null,
    @SerialName("participant_ids") val participantIds: List<String> = emptyList(),
)

@Serializable
data class TaskDto(
    val id: String,
    val title: String,
    val description: String = "",
    @SerialName("due_date") val dueDate: String? = null,
    @SerialName("due_time") val dueTime: String? = null,
    val priority: String = "normal",
    val status: String = "open",
    @SerialName("series_id") val seriesId: String? = null,
    @SerialName("repeat_weekdays") val repeatWeekdays: Int = 0,
    @SerialName("repeat_monthly_day") val repeatMonthlyDay: Int = 0,
    @SerialName("repeat_until_epoch_day") val repeatUntilEpochDay: Long? = null,
    @SerialName("assignee_ids") val assigneeIds: List<String> = emptyList(),
)

@Serializable
data class AttachmentDto(
    val id: String,
    @SerialName("event_id") val eventId: String,
    val filename: String,
    @SerialName("content_type") val contentType: String,
    val size: Long = 0,
)

@Serializable
data class CardDto(
    val id: String,
    val title: String,
    val status: String = "active",
    @SerialName("archived_at") val archivedAt: String? = null,
)

@Serializable
data class ItemDto(
    val id: String,
    @SerialName("card_id") val cardId: String,
    val title: String,
    val checked: Boolean = false,
    @SerialName("checked_at") val checkedAt: String? = null,
    val position: Int = 0,
)

@Serializable
data class ChangeDto(
    val entity: String,
    @SerialName("entity_id") val entityId: String,
    val op: String = "update",
    @SerialName("base_revision") val baseRevision: Long? = null,
    val revision: Long = 0,
    val data: JsonElement? = null,
)

@Serializable
data class PushRequest(
    val changes: List<ChangeDto>,
)

@Serializable
data class AppliedChange(
    val entity: String,
    @SerialName("entity_id") val entityId: String,
    val revision: Long,
)

@Serializable
data class ServerConflict(
    val entity: String,
    @SerialName("entity_id") val entityId: String,
    val server: JsonElement? = null,
    val revision: Long = 0,
)

@Serializable
data class RejectedChange(
    val entity: String,
    @SerialName("entity_id") val entityId: String,
    val reason: String = "",
)

@Serializable
data class ClientLogDto(
    val level: String,
    val tag: String,
    val message: String,
    val stacktrace: String? = null,
    val context: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
data class ClientLogsRequest(
    val logs: List<ClientLogDto>,
)

@Serializable
data class ClientLogsResponse(
    val accepted: Int = 0,
    val rejected: Int = 0,
)

@Serializable
data class PushResponse(
    val applied: List<AppliedChange> = emptyList(),
    val conflicts: List<ServerConflict> = emptyList(),
    val rejected: List<RejectedChange> = emptyList(),
    val cursor: Long = 0,
)

@Serializable
data class PullResponse(
    val changes: List<ChangeDto> = emptyList(),
    val cursor: Long = 0,
    @SerialName("has_more") val hasMore: Boolean = false,
)

@Serializable
data class JoinMember(
    val id: String,
    val name: String,
    val kind: String = "adult",
    val color: String = "#2563EB",
)

@Serializable
data class JoinRequest(
    @SerialName("invite_code") val inviteCode: String,
    @SerialName("device_name") val deviceName: String = "Android",
    @SerialName("device_key") val deviceKey: String? = null,
    val member: JoinMember? = null,
    @SerialName("existing_member_id") val existingMemberId: String? = null,
)

@Serializable
data class DeviceMemberRequest(
    @SerialName("member_id") val memberId: String,
)

@Serializable
data class PeekRequest(
    @SerialName("invite_code") val inviteCode: String,
)

@Serializable
data class PeekResponse(
    val family: FamilyDto,
    val members: List<MemberDto> = emptyList(),
)

@Serializable
data class JoinResponse(
    val token: String,
    @SerialName("device_id") val deviceId: String,
    @SerialName("member_id") val memberId: String,
    val family: FamilyDto,
    // Полные данные приходят сразу после через /sync; в join — только участники.
    val members: List<MemberDto> = emptyList(),
)

/** Ссылка family://join, которую приложение показывает в QR для нового телефона. */
@Serializable
data class JoinLinkResponse(
    val server: String = "",
    val link: String,
)

@Serializable
data class FolderDto(
    val id: String,
    @SerialName("parent_id") val parentId: String? = null,
    val name: String,
    val depth: Int = 1,
    @SerialName("deleted_at") val deletedAt: String? = null,
)

@Serializable
data class DocumentDto(
    val id: String,
    @SerialName("folder_id") val folderId: String? = null,
    val name: String,
    val mime: String = "",
    val size: Long = 0,
    val sha256: String = "",
    val revision: Long = 0,
    @SerialName("tag_ids") val tagIds: List<String> = emptyList(),
    @SerialName("deleted_at") val deletedAt: String? = null,
)

@Serializable
data class TagDto(
    val id: String,
    val name: String,
    @SerialName("deleted_at") val deletedAt: String? = null,
)
