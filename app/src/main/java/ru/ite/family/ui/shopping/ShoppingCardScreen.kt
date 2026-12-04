package ru.ite.family.ui.shopping

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import kotlinx.coroutines.launch
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val deleteWithUndo: (String) -> Unit = { id ->
        vm.deleteItem(id)
        scope.launch {
            val result = snackbarHostState.showSnackbar(
                message = "Пункт удалён",
                actionLabel = "Вернуть",
                withDismissAction = true,
            )
            if (result == SnackbarResult.ActionPerformed) vm.restoreItem(id)
        }
    }
    var editingId by remember { mutableStateOf<String?>(null) }
    var editingValue by remember { mutableStateOf(TextFieldValue("")) }

    val items = card?.liveItems.orEmpty()
        .sortedWith(compareBy({ it.checked }, { if (it.checked) -(it.checkedAt ?: 0L) else it.position.toLong() }))

    Scaffold(
        modifier = Modifier.imePadding(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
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
                    val dismissState = rememberSwipeToDismissBoxState(
                        confirmValueChange = { value ->
                            when (value) {
                                // Влево — отметить/вернуть (удобно правше).
                                SwipeToDismissBoxValue.EndToStart ->
                                    vm.setItemChecked(item.id, !item.checked)
                                // Вправо — удалить, со страховкой «Вернуть».
                                SwipeToDismissBoxValue.StartToEnd -> deleteWithUndo(item.id)
                                else -> {}
                            }
                            false
                        },
                    )
                    SwipeToDismissBox(
                        state = dismissState,
                        backgroundContent = {
                            val checking =
                                dismissState.dismissDirection == SwipeToDismissBoxValue.EndToStart
                            val color = if (checking) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.error
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(color.copy(alpha = 0.16f))
                                    .padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = if (checking) {
                                    Arrangement.End
                                } else {
                                    Arrangement.Start
                                },
                            ) {
                                if (checking) {
                                    Text(
                                        if (item.checked) "Вернуть" else "Куплено",
                                        color = color,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Icon(Icons.Default.Check, contentDescription = null, tint = color)
                                } else {
                                    Icon(Icons.Default.Delete, contentDescription = null, tint = color)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Удалить", color = color, fontWeight = FontWeight.Medium)
                                }
                            }
                        },
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.background),
                        ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = item.checked,
                            onCheckedChange = { vm.setItemChecked(item.id, it) },
                        )
                        if (editingId == item.id) {
                            val focus = remember(item.id) { FocusRequester() }
                            var wasFocused by remember(item.id) { mutableStateOf(false) }
                            val commit = {
                                if (editingId == item.id) {
                                    vm.renameItem(item.id, editingValue.text)
                                    editingId = null
                                }
                            }
                            val keyboard = LocalSoftwareKeyboardController.current
                            LaunchedEffect(item.id, editingId) { focus.requestFocus() }
                            BasicTextField(
                                value = editingValue,
                                onValueChange = { editingValue = it },
                                modifier = Modifier
                                    .weight(1f)
                                    .focusRequester(focus)
                                    .onFocusChanged { state ->
                                        if (state.isFocused) {
                                            wasFocused = true
                                        } else if (wasFocused && editingId == item.id) {
                                            commit()
                                        }
                                    },
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = {
                                    commit()
                                    keyboard?.hide()
                                }),
                            )
                        } else {
                            Text(
                                text = item.title,
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        editingId = item.id
                                        editingValue = TextFieldValue(
                                            text = item.title,
                                            selection = TextRange(item.title.length),
                                        )
                                    },
                                style = MaterialTheme.typography.bodyLarge,
                                textDecoration = if (item.checked) TextDecoration.LineThrough else null,
                                color = if (item.checked) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            )
                        }
                        // Не удаляем кнопку совсем: бледная красная корзина — подсказка,
                        // что вправо можно свайпнуть для удаления.
                        IconButton(onClick = { deleteWithUndo(item.id) }) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = "Удалить пункт",
                                tint = MaterialTheme.colorScheme.error.copy(alpha = 0.35f),
                            )
                        }
                    }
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
