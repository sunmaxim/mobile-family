package ru.ite.family.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ru.ite.family.data.local.CategoryEntity
import ru.ite.family.data.local.EventAttachmentEntity
import ru.ite.family.data.local.EventWithParticipants

/**
 * Строка события со свайпами статуса: влево — «Состоялось», вправо — «Отменено».
 * Общая для «Сегодня» и «Активностей», чтобы поведение не разъезжалось.
 * Строка не исчезает: статус меняется, карточка плавно возвращается на место.
 */
@OptIn(ExperimentalMaterial3Api::class)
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
    val state = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            when (value) {
                SwipeToDismissBoxValue.EndToStart -> onStatus("done")
                SwipeToDismissBoxValue.StartToEnd -> onStatus("cancelled")
                else -> {}
            }
            false
        },
    )
    SwipeToDismissBox(
        state = state,
        backgroundContent = {
            val done = state.dismissDirection == SwipeToDismissBoxValue.EndToStart
            val color = if (done) {
                MaterialTheme.colorScheme.secondary
            } else {
                MaterialTheme.colorScheme.error
            }
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(14.dp))
                    .background(color.copy(alpha = 0.16f))
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (done) Arrangement.End else Arrangement.Start,
            ) {
                if (done) {
                    Text("Состоялось", color = color, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.Default.Check, contentDescription = null, tint = color)
                } else {
                    Icon(Icons.Default.Close, contentDescription = null, tint = color)
                    Spacer(Modifier.width(8.dp))
                    Text("Отменить", color = color, fontWeight = FontWeight.Medium)
                }
            }
        },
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
                ticketHolders = item.ticketHolders,
                attachments = attachments,
                showDate = showDate,
                onOpenAttachment = onOpenAttachment,
                onClick = onOpen,
            )
        }
    }
}
