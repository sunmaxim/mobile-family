package ru.ite.family.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import ru.ite.family.data.local.EventStatus
import ru.ite.family.data.local.CategoryEntity
import ru.ite.family.data.local.EventAttachmentEntity
import ru.ite.family.data.local.EventWithParticipants

/**
 * Строка события со свайпами статуса: влево — «Состоялось», вправо — «Отменено».
 * Общая для «Сегодня» и «Активностей», чтобы поведение не разъезжалось.
 * Строка не исчезает: статус меняется, карточка плавно возвращается на место.
 */
@Composable
internal fun SwipeEventRow(
    item: EventWithParticipants,
    category: CategoryEntity?,
    onOpen: () -> Unit,
    onStatus: (String) -> Unit,
    attachments: List<EventAttachmentEntity> = emptyList(),
    showDate: Boolean = false,
    onOpenAttachment: (EventAttachmentEntity) -> Unit = {},
) {
    var detailsOpen by remember(item.event.id) { mutableStateOf(false) }
    SwipeActionRow(
        swipeLeftLabel = "Состоялось",
        swipeLeftIcon = Icons.Default.Check,
        swipeLeftColor = MaterialTheme.colorScheme.secondary,
        swipeRightLabel = "Отменить",
        swipeRightIcon = Icons.Default.Close,
        swipeRightColor = MaterialTheme.colorScheme.error,
        onSwipeLeft = { onStatus(EventStatus.DONE.value) },
        onSwipeRight = { onStatus(EventStatus.CANCELLED.value) },
    ) {
        // Строка должна быть непрозрачной: иначе цвет свайп-фона просвечивает
        // сквозь неё даже в покое («розовая» полоса на «Ближайших событиях»).
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.background),
        ) {
            EventRow(
                event = item.event,
                category = category,
                participants = item.participants,
                attachments = attachments,
                showDate = showDate,
                onOpenAttachment = onOpenAttachment,
                onClick = onOpen,
                onLongClick = { detailsOpen = true },
            )
        }
    }
    if (detailsOpen) {
        EventDetailsDialog(
            event = item.event,
            category = category,
            participants = item.participants,
            attachments = attachments,
            onOpenAttachment = onOpenAttachment,
            onEdit = {
                detailsOpen = false
                onOpen()
            },
            onDismiss = { detailsOpen = false },
        )
    }
}
