package ru.ite.family.ui.sync

import androidx.compose.foundation.clickable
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import ru.ite.family.data.local.SyncConflictEntity
import ru.ite.family.ui.FamilyViewModel
import ru.ite.family.ui.components.FamilyTextField

private const val DEFAULT_SERVER = ""

@Composable
fun SyncSection(vm: FamilyViewModel) {
    val state by vm.syncState.collectAsState()
    val syncing by vm.syncing.collectAsState()
    val conflicts by vm.conflictCount.collectAsState()
    val message by vm.syncMessage.collectAsState()
    var showConnect by remember { mutableStateOf(false) }
    var showConflicts by remember { mutableStateOf(false) }

    if (state?.serverUrl.isNullOrBlank()) {
        Text(
            "Сервер не подключён",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = { showConnect = true }) { Text("Подключить сервер") }
    } else {
        Text(
            state?.serverUrl.orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val errorText = message?.takeIf {
            !it.startsWith("Синхронизировано") && !it.startsWith("Есть конфликты")
        }
        val lastSync = state?.lastSyncAt
        val status = when {
            syncing -> "Синхронизация…"
            errorText != null -> errorText
            conflicts > 0 -> "Есть конфликты: $conflicts"
            lastSync != null -> "Синхронизировано · ${syncTimeLabel(lastSync)}"
            else -> "Ещё не синхронизировалось"
        }
        Text(
            status,
            style = MaterialTheme.typography.bodyMedium,
            color = if (errorText != null || conflicts > 0) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurface
            },
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(enabled = !syncing, onClick = { vm.syncNow() }) {
                if (syncing) {
                    CircularProgressIndicator(
                        modifier = Modifier.width(18.dp).height(18.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text("Синхронизировать")
            }
            if (conflicts > 0) {
                TextButton(onClick = { showConflicts = true }) {
                    Text("Разобрать · $conflicts")
                }
            }
        }
    }

    if (showConnect) {
        ServerConnectDialog(
            initialUrl = state?.serverUrl?.takeIf { it.isNotBlank() } ?: DEFAULT_SERVER,
            onDismiss = { showConnect = false },
            onConnect = { url, code -> vm.connectServer(url, code) },
        )
    }
    if (showConflicts) {
        ConflictsDialog(vm, onDismiss = { showConflicts = false })
    }
}

/** «сегодня, 14:32», «вчера, 09:10» или «2 дек, 18:00». */
private fun syncTimeLabel(millis: Long): String {
    val moment = java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault())
    val date = moment.toLocalDate()
    val today = java.time.LocalDate.now()
    val time = moment.format(ru.ite.family.util.timeFormatter)
    return when (date) {
        today -> "сегодня, $time"
        today.minusDays(1) -> "вчера, $time"
        else -> "${date.dayOfMonth} ${
            date.format(java.time.format.DateTimeFormatter.ofPattern("LLL", java.util.Locale("ru")))
        }, $time"
    }
}

@Composable
fun ServerConnectDialog(
    initialUrl: String,
    onDismiss: () -> Unit,
    onConnect: (String, String) -> Unit,
) {
    var url by remember { mutableStateOf(initialUrl) }
    var code by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Подключить сервер") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FamilyTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Адрес сервера") },
                    placeholder = { Text("http://адрес:8790") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FamilyTextField(
                    value = code,
                    onValueChange = { code = it },
                    label = { Text("Код приглашения") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "Код показывает сервер. Локальные задачи и покупки уедут на сервер.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = url.isNotBlank() && code.isNotBlank(),
                onClick = {
                    onConnect(url, code)
                    onDismiss()
                },
            ) { Text("Подключить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
fun ConflictsDialog(vm: FamilyViewModel, onDismiss: () -> Unit) {
    val conflicts by vm.conflicts.collectAsState()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Конфликты синхронизации") },
        text = {
            if (conflicts.isEmpty()) {
                Text("Конфликтов нет")
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    items(conflicts, key = { it.id }) { conflict ->
                        ConflictRow(conflict) { useMine ->
                            vm.resolveConflict(conflict.id, useMine)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } },
    )
}

@Composable
private fun ConflictRow(conflict: SyncConflictEntity, onResolve: (Boolean) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(
            conflict.title.ifBlank { conflict.entity },
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
        )
        Text(
            "Изменено и здесь, и на другом телефоне",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = { onResolve(true) }) { Text("Моя версия") }
            TextButton(onClick = { onResolve(false) }) { Text("Серверная") }
        }
    }
}
