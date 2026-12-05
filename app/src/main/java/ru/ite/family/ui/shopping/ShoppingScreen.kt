package ru.ite.family.ui.shopping

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import ru.ite.family.data.local.ShoppingCardWithItems
import ru.ite.family.data.local.liveItems
import ru.ite.family.ui.FamilyViewModel
import ru.ite.family.ui.components.FamilyTextField
import ru.ite.family.ui.components.ConfirmDialog
import ru.ite.family.ui.components.EmptyHint
import ru.ite.family.util.dayMonthYear
import ru.ite.family.util.toLocalDate

@Composable
fun ShoppingScreen(
    vm: FamilyViewModel,
    onOpenCard: (String) -> Unit,
    startCreate: Boolean = false,
    onCreateHandled: () -> Unit = {},
) {
    val cards by vm.cards.collectAsState()
    val active = cards.filter { it.card.status == "active" }
    val archived = cards.filter { it.card.status == "archived" }

    var showCreate by remember { mutableStateOf(false) }
    var showArchive by remember { mutableStateOf(false) }
    var renameCard by remember { mutableStateOf<ShoppingCardWithItems?>(null) }
    var deleteCard by remember { mutableStateOf<ShoppingCardWithItems?>(null) }
    // Архив открывается кнопкой; если в нём пусто, показываем активные.
    val archiveView = showArchive && archived.isNotEmpty()

    LaunchedEffect(startCreate) {
        if (startCreate) {
            showCreate = true
            onCreateHandled()
        }
    }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = { showCreate = true }) {
                Icon(Icons.Default.Add, contentDescription = "Новый список")
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (archiveView) "Покупки — Архив" else "Покупки",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    if (archived.isNotEmpty()) {
                        TextButton(onClick = { showArchive = !showArchive }) {
                            Text(if (showArchive) "К активным" else "Архив · ${archived.size}")
                        }
                    }
                }
            }

            if (archiveView) {
                items(archived, key = { it.card.id }) { card ->
                    ShoppingCardRow(
                        card = card,
                        onClick = { onOpenCard(card.card.id) },
                        onArchive = { vm.archiveCard(card.card.id, true) },
                        onRestore = { vm.archiveCard(card.card.id, false) },
                        onRename = { renameCard = card },
                        onDelete = { deleteCard = card },
                    )
                }
            } else {
                if (active.isEmpty()) {
                    item { EmptyHint("Создайте список — и в магазин") }
                } else {
                    items(active, key = { it.card.id }) { card ->
                        ShoppingCardRow(
                            card = card,
                            onClick = { onOpenCard(card.card.id) },
                            onArchive = { vm.archiveCard(card.card.id, true) },
                            onRestore = { vm.archiveCard(card.card.id, false) },
                            onRename = { renameCard = card },
                            onDelete = { deleteCard = card },
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(72.dp)) }
        }
    }

    if (showCreate) {
        CreateCardDialog(
            onDismiss = { showCreate = false },
            onCreate = { title ->
                showCreate = false
                vm.createCard(title) { id -> onOpenCard(id) }
            },
        )
    }

    renameCard?.let { card ->
        RenameCardDialog(
            initial = card.card.title,
            onDismiss = { renameCard = null },
            onRename = { title ->
                vm.renameCard(card.card.id, title)
                renameCard = null
            },
        )
    }

    deleteCard?.let { card ->
        ConfirmDialog(
            title = "Удалить список?",
            text = "«${card.card.title}» и все его пункты будут удалены.",
            onConfirm = { vm.deleteCard(card.card.id) },
            onDismiss = { deleteCard = null },
        )
    }
}

@Composable
private fun ShoppingCardRow(
    card: ShoppingCardWithItems,
    onClick: () -> Unit,
    onArchive: () -> Unit,
    onRestore: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val total = card.liveItems.size
    val checked = card.liveItems.count { it.checked }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp)),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        ),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    card.card.title,
                    style = MaterialTheme.typography.titleMedium,
                    textDecoration = if (card.card.status == "archived") TextDecoration.LineThrough else null,
                )
                Text(
                    buildString {
                        append(if (total == 0) "Пусто" else "Куплено $checked из $total")
                        card.card.archivedAt?.let { archivedAt ->
                            append(" · в архиве с ")
                            append(archivedAt.toLocalDate().dayMonthYear())
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Default.MoreVert, contentDescription = "Действия")
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Переименовать") }, onClick = { menu = false; onRename() })
                if (card.card.status == "active") {
                    DropdownMenuItem(text = { Text("В архив") }, onClick = { menu = false; onArchive() })
                } else {
                    DropdownMenuItem(text = { Text("Вернуть") }, onClick = { menu = false; onRestore() })
                }
                DropdownMenuItem(
                    text = { Text("Удалить", color = MaterialTheme.colorScheme.error) },
                    onClick = { menu = false; onDelete() },
                )
            }
        }
    }
}

@Composable
private fun CreateCardDialog(onDismiss: () -> Unit, onCreate: (String) -> Unit) {
    val formatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")
    val defaultTitle = remember { "Список ${LocalDate.now().format(formatter)}" }
    // Курсор сразу в названии и клавиатура открыта: имя по умолчанию можно дописать
    // или стереть, не разыскивая поле (инбокс, 05.12.2026).
    var title by remember {
        mutableStateOf(TextFieldValue(defaultTitle, TextRange(defaultTitle.length)))
    }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        focus.requestFocus()
        keyboard?.show()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                "Новый список",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            FamilyTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Название") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus),
            )
        },
        confirmButton = {
            TextButton(
                enabled = title.text.isNotBlank(),
                onClick = { onCreate(title.text.trim()) },
            ) { Text("Создать") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
fun RenameCardDialog(
    initial: String,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit,
    heading: String = "Переименовать список",
    label: String = "Название",
) {
    // Старое имя выделено целиком: набрал новое — сохранил, как в «Документах».
    var title by remember(initial) {
        mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length)))
    }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(initial) {
        focus.requestFocus()
        keyboard?.show()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                heading,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            FamilyTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus),
            )
        },
        confirmButton = {
            TextButton(
                enabled = title.text.isNotBlank(),
                onClick = { onRename(title.text.trim()) },
            ) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}
