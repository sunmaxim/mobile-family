package ru.ite.family.ui.setup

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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ru.ite.family.ui.components.FamilyTextField
import ru.ite.family.ui.components.familyFilterChipColors

@Composable
fun SetupScreen(
    onSave: (adults: List<String>, children: List<String>) -> Unit,
    onJoin: (name: String, serverUrl: String, inviteCode: String) -> Unit,
    joining: Boolean = false,
    joinError: String? = null,
) {
    val adults = remember { mutableStateListOf<String>() }
    val children = remember { mutableStateListOf<String>() }
    var mode by remember { mutableStateOf("create") }
    var joinName by remember { mutableStateOf("") }
    var serverUrl by remember { mutableStateOf("") }
    var inviteCode by remember { mutableStateOf("") }

    Scaffold { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Spacer(Modifier.height(24.dp))
                Text(
                    "Семья",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "Новая семья на этом телефоне или подключение к уже созданной на сервере.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "Список пуст: добавьте взрослых сами или подключите сервер — имена придут из семьи.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        colors = familyFilterChipColors(),
                        selected = mode == "create",
                        onClick = { mode = "create" },
                        label = { Text("Новая семья") },
                    )
                    FilterChip(
                        colors = familyFilterChipColors(),
                        selected = mode == "join",
                        onClick = { mode = "join" },
                        label = { Text("Подключиться") },
                    )
                }
            }

            if (mode == "create") {
                item { Text("Взрослые", style = MaterialTheme.typography.titleMedium) }

                itemsIndexed(adults) { index, name ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FamilyTextField(
                            value = name,
                            onValueChange = { adults[index] = it },
                            modifier = Modifier.weight(1f),
                            label = { Text("Имя") },
                            singleLine = true,
                        )
                        if (adults.size > 1) {
                            IconButton(onClick = { adults.removeAt(index) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Удалить")
                            }
                        }
                    }
                }

                item {
                    TextButton(onClick = { adults.add("") }) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Text("Добавить взрослого")
                    }
                }

                item { Text("Дети", style = MaterialTheme.typography.titleMedium) }

                itemsIndexed(children) { index, name ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FamilyTextField(
                            value = name,
                            onValueChange = { children[index] = it },
                            modifier = Modifier.weight(1f),
                            label = { Text("Имя ребёнка") },
                            singleLine = true,
                        )
                        IconButton(onClick = { children.removeAt(index) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Удалить")
                        }
                    }
                }

                item {
                    TextButton(onClick = { children.add("") }) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Text("Добавить ребёнка")
                    }
                }

                item {
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            onSave(
                                adults.map { it.trim() }.filter { it.isNotEmpty() },
                                children.map { it.trim() }.filter { it.isNotEmpty() },
                            )
                        },
                        enabled = adults.any { it.isNotBlank() },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Начать")
                    }
                    Spacer(Modifier.height(24.dp))
                }
            } else {
                item {
                    Text(
                        "Имя в семье",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    FamilyTextField(
                        value = joinName,
                        onValueChange = { joinName = it },
                        label = { Text("Как вас зовут") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                }
                item {
                    FamilyTextField(
                        value = serverUrl,
                        onValueChange = { serverUrl = it },
                        label = { Text("Адрес сервера") },
                        placeholder = { Text("http://адрес:8790") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                }
                item {
                    FamilyTextField(
                        value = inviteCode,
                        onValueChange = { inviteCode = it },
                        label = { Text("Код приглашения") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                }
                if (joinError != null) {
                    item {
                        Text(
                            joinError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                item {
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { onJoin(joinName, serverUrl, inviteCode) },
                        enabled = !joining && joinName.isNotBlank() &&
                            serverUrl.isNotBlank() && inviteCode.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (joining) {
                            CircularProgressIndicator(
                                modifier = Modifier.width(18.dp).height(18.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text("Подключиться")
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}
