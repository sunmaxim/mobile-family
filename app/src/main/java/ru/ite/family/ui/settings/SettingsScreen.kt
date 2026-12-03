package ru.ite.family.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ru.ite.family.data.local.MemberEntity
import ru.ite.family.ui.FamilyViewModel
import ru.ite.family.ui.components.ConfirmDialog
import ru.ite.family.ui.components.FamilyTextField
import ru.ite.family.ui.components.MemberAvatar
import ru.ite.family.ui.components.familyFilterChipColors
import ru.ite.family.ui.sync.SyncSection
import ru.ite.family.ui.theme.ThemeMode

@Composable
fun SettingsScreen(vm: FamilyViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val version = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "—"
    }
    val themeMode by vm.themeMode.collectAsState()
    val syncState by vm.syncState.collectAsState()
    val serverUrl = syncState?.serverUrl.orEmpty()

    Scaffold { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                    Text(
                        "Настройки",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            item {
                SettingsCard("Семья") {
                    FamilySection(vm)
                }
            }

            item {
                SettingsCard("Синхронизация") {
                    SyncSection(vm)
                    if (serverUrl.isNotBlank()) {
                        TextButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(serverUrl)),
                                    )
                                }
                            },
                        ) {
                            Text("Страница подключения (QR)")
                        }
                        Text(
                            "Устройства и отвязка — на странице сервера.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item {
                SettingsCard("Оформление") {
                    Text(
                        "Тема применяется сразу.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                colors = familyFilterChipColors(),
                                selected = themeMode == mode,
                                onClick = { vm.setThemeMode(mode) },
                                label = { Text(mode.label()) },
                            )
                        }
                    }
                }
            }

            item {
                SettingsCard("Защита") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("PIN и биометрия", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Появится на этапе 5 — вместе с блокировкой по экрану.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            item {
                SettingsCard("О приложении") {
                    Text("Семья", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Версия $version",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "Обновления — через Obtainium из GitHub Releases.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
private fun FamilySection(vm: FamilyViewModel) {
    val members by vm.members.collectAsState()
    val currentId by vm.currentMemberId.collectAsState()
    var newName by remember { mutableStateOf("") }
    var newKind by remember { mutableStateOf("adult") }
    var editMember by remember { mutableStateOf<MemberEntity?>(null) }
    var deleteMember by remember { mutableStateOf<MemberEntity?>(null) }

    Text(
        "Этот телефон: ${members.orEmpty().firstOrNull { it.id == currentId }?.name ?: "—"}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.primary,
    )
    Text(
        "Взрослые работают в приложении, дети — только участники событий.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    members.orEmpty().forEach { member ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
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
                Icon(
                    Icons.Default.Check,
                    contentDescription = "Это я",
                    tint = MaterialTheme.colorScheme.primary,
                )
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

private fun ThemeMode.label(): String = when (this) {
    ThemeMode.SYSTEM -> "Системная"
    ThemeMode.LIGHT -> "Светлая"
    ThemeMode.DARK -> "Тёмная"
}
