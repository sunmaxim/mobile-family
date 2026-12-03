package ru.ite.family.ui.shopping

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import ru.ite.family.data.local.liveItems
import ru.ite.family.ui.FamilyViewModel
import ru.ite.family.ui.components.FamilyTextField
import ru.ite.family.ui.components.ConfirmDialog
import ru.ite.family.ui.components.EmptyHint

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShoppingCardScreen(vm: FamilyViewModel, cardId: String, onBack: () -> Unit) {
    val flow = remember(cardId) { vm.card(cardId) }
    val card by flow.collectAsState(initial = null)
    var input by remember { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }

    val items = card?.liveItems.orEmpty()
        .sortedWith(compareBy({ it.checked }, { if (it.checked) -(it.checkedAt ?: 0L) else it.position.toLong() }))

    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            TopAppBar(
                title = {
                    Text(card?.card?.title ?: "Список", fontWeight = FontWeight.SemiBold)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
                actions = {
                    if (card?.card?.status == "active") {
                        IconButton(onClick = { vm.archiveCard(cardId, true) }) {
                            Icon(Icons.Default.Archive, contentDescription = "В архив")
                        }
                    } else {
                        IconButton(onClick = { vm.archiveCard(cardId, false) }) {
                            Icon(Icons.Default.Unarchive, contentDescription = "Вернуть")
                        }
                    }
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Действия")
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("Переименовать") },
                            onClick = { menu = false; showRename = true },
                        )
                        DropdownMenuItem(
                            text = { Text("Удалить", color = MaterialTheme.colorScheme.error) },
                            onClick = { menu = false; showDelete = true },
                        )
                    }
                },
            )
        },
        bottomBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FamilyTextField(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = { Text("Добавить пункт") },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                )
                Spacer(Modifier.width(8.dp))
                IconButton(
                    enabled = input.isNotBlank(),
                    onClick = {
                        vm.addItem(cardId, input)
                        input = ""
                    },
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Добавить")
                }
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (card?.card?.status == "archived") {
                item {
                    Text(
                        "Список в архиве",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
            }
            if (items.isEmpty()) {
                item { EmptyHint("Список пуст. Добавьте первый пункт.") }
            } else {
                items(items, key = { it.id }) { item ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = item.checked,
                            onCheckedChange = { vm.setItemChecked(item.id, it) },
                        )
                        Text(
                            text = item.title,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyLarge,
                            textDecoration = if (item.checked) TextDecoration.LineThrough else null,
                            color = if (item.checked) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                        IconButton(onClick = { vm.deleteItem(item.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Удалить пункт")
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(8.dp)) }
        }
    }

    if (showRename) {
        RenameCardDialog(
            initial = card?.card?.title.orEmpty(),
            onDismiss = { showRename = false },
            onRename = {
                vm.renameCard(cardId, it)
                showRename = false
            },
        )
    }

    if (showDelete) {
        ConfirmDialog(
            title = "Удалить список?",
            text = "Список и все пункты будут удалены.",
            onConfirm = {
                vm.deleteCard(cardId)
                onBack()
            },
            onDismiss = { showDelete = false },
        )
    }
}
