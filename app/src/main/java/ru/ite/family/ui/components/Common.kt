package ru.ite.family.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.ite.family.util.openAddressInMaps
import android.graphics.BitmapFactory
import android.util.Base64
import java.time.LocalDate
import ru.ite.family.data.local.CategoryEntity
import ru.ite.family.data.local.EventAttachmentEntity
import ru.ite.family.data.local.EventEntity
import ru.ite.family.data.local.MemberEntity
import ru.ite.family.data.local.TaskEntity
import ru.ite.family.data.local.TaskWithAssignees
import ru.ite.family.util.asTimeLabel
import ru.ite.family.util.dayMonth
import ru.ite.family.util.epochDayToLocalDate
import ru.ite.family.util.relativeDayLabel
import ru.ite.family.util.toLocalDate
import ru.ite.family.util.weekdayShort
import ru.ite.family.util.toLocalDateTime
import kotlinx.coroutines.delay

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

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EventRow(
    event: EventEntity,
    category: CategoryEntity?,
    participants: List<MemberEntity> = emptyList(),
    attachments: List<EventAttachmentEntity> = emptyList(),
    showDate: Boolean = false,
    onOpenAttachment: (EventAttachmentEntity) -> Unit = {},
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .then(
                if (onLongClick != null) {
                    Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
                } else {
                    Modifier.clickable(onClick = onClick)
                },
            )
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
            // Дата и время — крупно и первой строкой: по ним чаще всего ищут событие.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = buildString {
                        if (showDate) {
                            val date = event.startsAt.toLocalDate()
                            val dateLabel = if (date == LocalDate.now()) {
                                "Сегодня"
                            } else {
                                "${date.weekdayShort()}, ${date.dayMonth()}"
                            }
                            append(dateLabel)
                            append(" · ")
                        }
                        append(eventTimeLabel(event))
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium,
                )
                if (event.status == "done") {
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        Icons.Default.CheckCircle,
                        contentDescription = "Состоялось",
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "Состоялось",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                } else if (event.status == "cancelled") {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Отменено",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            Text(
                text = event.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                textDecoration = if (event.status == "cancelled") TextDecoration.LineThrough else null,
            )
            val details = listOfNotNull(
                category?.name,
                event.placeName.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
            if (details.isNotBlank()) {
                Text(
                    text = details,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (event.address.isNotBlank()) {
                val context = LocalContext.current
                // Адрес — отдельная кнопка-строка: минимум 44 dp высоты и крупнее шрифт,
                // иначе по мелкому тексту в третьей строке не попасть пальцем.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { openAddressInMaps(context, event.address) }
                        .padding(vertical = 6.dp, horizontal = 2.dp),
                ) {
                    Icon(
                        Icons.Default.Place,
                        contentDescription = "Открыть в навигаторе",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = event.address,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (attachments.isNotEmpty()) {
                AttachmentBadge(attachments, onOpenAttachment)
            }
            participants.take(3).forEach { member ->
                MemberAvatar(member, size = 38.dp)
            }
        }
    }
}

/** Скрепка на карточке события: билет открывается сразу, без входа в редактор. */
@Composable
private fun AttachmentBadge(
    attachments: List<EventAttachmentEntity>,
    onOpen: (EventAttachmentEntity) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = {
                if (attachments.size == 1) onOpen(attachments.first()) else menu = true
            },
            modifier = Modifier.size(40.dp),
        ) {
            Icon(
                Icons.Default.AttachFile,
                contentDescription = "Вложения: ${attachments.size}",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            attachments.forEach { attachment ->
                DropdownMenuItem(
                    text = { Text(attachment.filename) },
                    onClick = {
                        menu = false
                        onOpen(attachment)
                    },
                )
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
    compact: Boolean = false,
) {
    val task = item.task
    val overdue = taskIsOverdue(task)
    val titleStyle = if (compact) {
        MaterialTheme.typography.bodyLarge.copy(lineHeight = 18.sp)
    } else {
        MaterialTheme.typography.bodyLarge
    }
    val metaStyle = if (compact) {
        MaterialTheme.typography.bodySmall.copy(lineHeight = 14.sp)
    } else {
        MaterialTheme.typography.bodySmall
    }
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
                style = titleStyle,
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
                    style = metaStyle,
                    color = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (task.priority != "normal") {
                    Text(
                        text = if (task.priority == "high") "высокий" else "низкий",
                        style = metaStyle,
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
fun SectionHeader(
    title: String,
    titleStyle: TextStyle? = null,
    action: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            title,
            style = titleStyle ?: MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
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

// Плашка живёт 2 секунды, а не 4/10 с из `SnackbarDuration`: `SnackbarHost`
// сам гасит её по таймеру, поэтому раньше срока её убираем мы и оставляем
// `duration` в вызовах только как страховку (если хост заменят на штатный).
private const val SNACKBAR_VISIBLE_MILLIS = 2_000L

@Composable
fun FamilySnackbarHost(hostState: SnackbarHostState, modifier: Modifier = Modifier) {
    val data = hostState.currentSnackbarData
    LaunchedEffect(data) {
        if (data != null) {
            delay(SNACKBAR_VISIBLE_MILLIS)
            data.dismiss()
        }
    }
    SnackbarHost(hostState, modifier)
}
