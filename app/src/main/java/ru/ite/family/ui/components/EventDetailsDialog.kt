package ru.ite.family.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ru.ite.family.data.local.CategoryEntity
import ru.ite.family.data.local.EventAttachmentEntity
import ru.ite.family.data.local.EventEntity
import ru.ite.family.data.local.MemberEntity
import ru.ite.family.util.dayMonthYear
import ru.ite.family.util.durationLabel
import ru.ite.family.util.timeFormatter
import ru.ite.family.util.toLocalDate
import ru.ite.family.util.toLocalDateTime
import ru.ite.family.util.weekdayShort

/**
 * Подробности события по долгому нажатию: дата, время, длительность, место, заметка,
 * участники и вложения — без входа в редактирование с клавиатурой.
 */
@Composable
fun EventDetailsDialog(
    event: EventEntity,
    category: CategoryEntity?,
    participants: List<MemberEntity>,
    attachments: List<EventAttachmentEntity>,
    onOpenAttachment: (EventAttachmentEntity) -> Unit,
    onEdit: () -> Unit,
    onDismiss: () -> Unit,
) {
    val start = event.startsAt.toLocalDateTime()
    val end = start.plusMinutes(event.durationMin.toLong())
    val dateText = "${start.toLocalDate().weekdayShort()}, ${start.toLocalDate().dayMonthYear()}"
    val timeText = if (event.allDay) {
        "Весь день"
    } else {
        buildString {
            append(start.toLocalTime().format(timeFormatter))
            append(" – ")
            append(end.toLocalTime().format(timeFormatter))
            if (end.toLocalDate() != start.toLocalDate()) append(" (след. дня)")
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(event.title, style = MaterialTheme.typography.headlineSmall)
                if (event.status == "done") {
                    Text(
                        "Состоялось",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                } else if (event.status == "cancelled") {
                    Text(
                        "Отменено",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .widthIn(min = 280.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(dateText, style = MaterialTheme.typography.titleMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(timeText, style = MaterialTheme.typography.titleMedium)
                    if (!event.allDay) {
                        Text(
                            " · ${event.durationMin.durationLabel()}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (category != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CategoryIcon(
                            emoji = category.emoji,
                            tint = Color(category.color.toInt()),
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(category.name, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (event.placeName.isNotBlank()) {
                    Text("Где: ${event.placeName}", style = MaterialTheme.typography.bodyMedium)
                }
                if (event.address.isNotBlank()) {
                    Text(
                        event.address,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (event.note.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(event.note, style = MaterialTheme.typography.bodyMedium)
                }
                if (participants.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        participants.forEach { member ->
                            MemberAvatar(member, size = 28.dp, modifier = Modifier.padding(end = 4.dp))
                        }
                        Spacer(Modifier.width(4.dp))
                        Text(
                            participants.joinToString(", ") { it.name },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                if (attachments.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Text("Вложения", style = MaterialTheme.typography.labelLarge)
                    attachments.forEach { attachment ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenAttachment(attachment) }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Default.AttachFile,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                attachment.filename,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onEdit) { Text("Изменить") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Закрыть") }
        },
        shape = RoundedCornerShape(20.dp),
    )
}
