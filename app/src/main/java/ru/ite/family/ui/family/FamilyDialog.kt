package ru.ite.family.ui.family

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ru.ite.family.data.local.MemberEntity
import ru.ite.family.ui.FamilyViewModel
import ru.ite.family.ui.components.FamilyTextField
import ru.ite.family.ui.components.familyFilterChipColors
import ru.ite.family.ui.components.ConfirmDialog
import ru.ite.family.ui.components.MemberAvatar
import ru.ite.family.ui.sync.SyncSection

@Composable
fun FamilyDialog(vm: FamilyViewModel, onDismiss: () -> Unit) {
    val members by vm.members.collectAsState()
    val currentId by vm.currentMemberId.collectAsState()
    val adults = members.orEmpty().filter { it.kind == "adult" }
    val children = members.orEmpty().filter { it.kind == "child" }

    var newName by remember { mutableStateOf("") }
    var newKind by remember { mutableStateOf("adult") }
    var editMember by remember { mutableStateOf<MemberEntity?>(null) }
    var deleteMember by remember { mutableStateOf<MemberEntity?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            shape = RoundedCornerShape(24.dp),
        ) {
            Column(Modifier.padding(20.dp)) {
                Text("Семья", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(
                    "Взрослые работают в приложении, дети — только участники событий.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "Этот телефон: ${members.orEmpty().firstOrNull { it.id == currentId }?.name ?: "—"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(8.dp))

                SyncSection(vm)

                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    items(members.orEmpty(), key = { it.id }) { member ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            MemberAvatar(member, size = 34.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(member.name, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    if (member.kind == "adult") "взрослый" else "ребёнок",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (member.id == currentId) {
                                Icon(Icons.Default.Check, contentDescription = "Это я", tint = MaterialTheme.colorScheme.primary)
                            }
                            IconButton(onClick = { editMember = member }) {
                                Icon(Icons.Default.Edit, contentDescription = "Переименовать")
                            }
                            if (member.id != currentId) {
                                IconButton(onClick = { deleteMember = member }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Удалить")
                                }
                            }
                        }
                    }
                }

                Text("Добавить", style = MaterialTheme.typography.labelLarge)
                FamilyTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("Имя") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(
                            colors = familyFilterChipColors(),
                        selected = newKind == "adult",
                        onClick = { newKind = "adult" },
                        label = { Text("Взрослый") },
                    )
                    Spacer(Modifier.width(8.dp))
                    FilterChip(
                            colors = familyFilterChipColors(),
                        selected = newKind == "child",
                        onClick = { newKind = "child" },
                        label = { Text("Ребёнок") },
                    )
                    Spacer(Modifier.weight(1f))
                    Button(
                        enabled = newName.isNotBlank(),
                        onClick = {
                            vm.addMember(newName, newKind)
                            newName = ""
                        },
                    ) { Text("Добавить") }
                }
                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Готово") }
                }
            }
        }
    }

    editMember?.let { member ->
        var name by remember(member.id) { mutableStateOf(member.name) }
        AlertDialog(
            onDismissRequest = { editMember = null },
            title = { Text("Имя") },
            text = {
                FamilyTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Как зовут") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank(),
                    onClick = {
                        vm.renameMember(member.id, name)
                        editMember = null
                    },
                ) { Text("Сохранить") }
            },
            dismissButton = { TextButton(onClick = { editMember = null }) { Text("Отмена") } },
        )
    }

    deleteMember?.let { member ->
        ConfirmDialog(
            title = "Удалить из семьи?",
            text = "«${member.name}» исчезнет из списка участников. Прошедшие события сохранятся.",
            onConfirm = { vm.deleteMember(member.id) },
            onDismiss = { deleteMember = null },
        )
    }
}
