package ru.ite.family.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import ru.ite.family.data.local.MemberEntity

/**
 * Телефон потерял своего участника (его удалили с другого телефона): без выбора
 * приложение подставило бы первого взрослого, и чужие записи создавались бы «от него».
 * Диалог не закрывается крестиком — выбор занимает одно нажатие.
 */
@Composable
fun MemberPickDialog(adults: List<MemberEntity>, onPick: (String) -> Unit) {
    AlertDialog(
        onDismissRequest = { },
        title = { Text("Кто вы в этой семье?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "Этот телефон потерял своего участника — его удалили с другого телефона. " +
                        "Выберите себя: данные останутся, а записи снова будут под вашим именем.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                adults.forEach { member ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onPick(member.id) }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MemberAvatar(member, size = 32.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(member.name, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { },
    )
}
