package ru.ite.family.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ru.ite.family.data.local.EventStatus

/**
 * Одна и та же подпись статуса события для строки списка, карточки и редактора:
 * раньше «Состоялось/Отменено» было реализовано трижды и расходилось по виду.
 */
@Composable
fun EventStatusBadge(
    status: EventStatus,
    textStyle: TextStyle = MaterialTheme.typography.labelSmall,
    iconSize: Dp = 16.dp,
    modifier: Modifier = Modifier,
) {
    when (status) {
        EventStatus.DONE -> Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Default.CheckCircle,
                contentDescription = "Состоялось",
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(iconSize),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                "Состоялось",
                style = textStyle,
                color = MaterialTheme.colorScheme.secondary,
            )
        }
        EventStatus.CANCELLED -> Text(
            "Отменено",
            modifier = modifier,
            style = textStyle,
            color = MaterialTheme.colorScheme.error,
        )
        EventStatus.PLANNED -> Unit
    }
}
