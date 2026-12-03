package ru.ite.family.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import android.graphics.BitmapFactory
import android.util.Base64
import java.time.LocalDate
import ru.ite.family.data.local.CategoryEntity
import ru.ite.family.data.local.EventEntity
import ru.ite.family.data.local.MemberEntity
import ru.ite.family.data.local.TaskEntity
import ru.ite.family.data.local.TaskWithAssignees
import ru.ite.family.util.asTimeLabel
import ru.ite.family.util.dayMonth
import ru.ite.family.util.epochDayToLocalDate
import ru.ite.family.util.relativeDayLabel
import ru.ite.family.util.toLocalDate
import ru.ite.family.util.toLocalDateTime

@Composable
fun MemberAvatar(member: MemberEntity, size: Dp = 38.dp, modifier: Modifier = Modifier) {
    val photo = remember(member.avatar) { decodeAvatar(member.avatar) }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Color(member.color.toInt())),
        contentAlignment = Alignment.Center,
    ) {
        if (photo != null) {
            Image(
                bitmap = photo,
                contentDescription = member.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = member.name.take(1).uppercase(),
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

private fun decodeAvatar(avatar: String?): ImageBitmap? {
    if (avatar.isNullOrBlank()) return null
    return runCatching {
        val bytes = Base64.decode(avatar, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }.getOrNull()
}

fun eventTimeLabel(event: EventEntity): String =
    if (event.allDay) "Весь день" else event.startsAt.toLocalDateTime().toLocalTime().format(ru.ite.family.util.timeFormatter)

fun eventSubtitle(event: EventEntity, category: CategoryEntity?): String {
    val time = eventTimeLabel(event)
    val place = event.placeName.ifBlank { event.address }
    return listOfNotNull(
        time.takeIf { it.isNotBlank() },
        category?.name,
        place.takeIf { it.isNotBlank() },
    ).joinToString(" · ")
}

@Composable
fun EventRow(
    event: EventEntity,
    category: CategoryEntity?,
    participants: List<MemberEntity> = emptyList(),
    showDate: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(Color((category?.color ?: 0xFF8A8F98L).toInt()).copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            CategoryIcon(
                emoji = category?.emoji.orEmpty(),
                tint = Color((category?.color ?: 0xFF8A8F98L).toInt()),
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = event.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                textDecoration = if (event.status == "cancelled") TextDecoration.LineThrough else null,
            )
            Text(
                text = if (showDate) {
                    "${event.startsAt.toLocalDate().relativeDayLabel()} · ${eventSubtitle(event, category)}"
                } else {
                    eventSubtitle(event, category)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            participants.take(3).forEach { member ->
                MemberAvatar(member, size = 38.dp)
            }
        }
    }
}

fun taskDueLabel(task: TaskEntity): String {
    val dueDate = task.dueDateEpochDay?.epochDayToLocalDate() ?: return "Без срока"
    val label = dueDate.relativeDayLabel()
    val time = task.dueTimeMinutes?.asTimeLabel()
    return if (time != null) "$label, $time" else label
}

fun taskIsOverdue(task: TaskEntity): Boolean {
    if (task.status != "open") return false
    val due = task.dueDateEpochDay?.epochDayToLocalDate() ?: return false
    val today = LocalDate.now()
    return due.isBefore(today) || (due == today && task.dueTimeMinutes != null &&
        task.dueTimeMinutes < java.time.LocalTime.now().hour * 60 + java.time.LocalTime.now().minute)
}

@Composable
fun TaskRow(
    item: TaskWithAssignees,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
) {
    val task = item.task
    val overdue = taskIsOverdue(task)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = task.status == "done",
            onCheckedChange = onToggle,
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = task.title,
                style = MaterialTheme.typography.bodyLarge,
                textDecoration = if (task.status == "done") TextDecoration.LineThrough else null,
                color = if (task.status == "done") {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = taskDueLabel(task),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (task.priority != "normal") {
                    Text(
                        text = if (task.priority == "high") "высокий" else "низкий",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (task.priority == "high") {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            item.assignees.take(3).forEach { member ->
                MemberAvatar(member, size = 38.dp)
            }
        }
    }
}

@Composable
fun SectionHeader(title: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        if (action != null && onAction != null) {
            TextButton(onClick = onAction) { Text(action) }
        }
    }
}

@Composable
fun EmptyHint(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 8.dp),
    )
}

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmText: String = "Удалить",
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = { onConfirm(); onDismiss() }) { Text(confirmText) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}
