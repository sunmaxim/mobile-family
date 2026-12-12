package ru.ite.family.ui.shopping

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.unit.sp
import ru.ite.family.data.local.ShoppingItemEntity
import ru.ite.family.data.local.liveItems
import ru.ite.family.ui.FamilyViewModel
import ru.ite.family.ui.components.FamilyTextField
import ru.ite.family.ui.components.FamilySnackbarHost
import ru.ite.family.ui.components.SwipeActionRow
import ru.ite.family.ui.components.SyncRefreshBox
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
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) vm.restoreItem(id)
        }
    }
    var editingId by remember { mutableStateOf<String?>(null) }
    var editingValue by remember { mutableStateOf(TextFieldValue("")) }
    // Перед открытием правки другой строки явно сохраняем текущую: иначе
    // порядок «потеря фокуса → клик по новой строке» переносит текст.
    val startEdit: (ShoppingItemEntity) -> Unit = { target ->
        editingId?.takeIf { it != target.id }?.let { active ->
            val text = editingValue.text.trim()
            if (text.isNotEmpty()) vm.renameItem(active, text.take(MAX_ITEM_TITLE))
        }
        val text = target.title.take(MAX_ITEM_TITLE)
        editingId = target.id
        editingValue = TextFieldValue(text, TextRange(text.length))
    }

    val items = card?.liveItems.orEmpty()
        .sortedWith(compareBy({ it.checked }, { if (it.checked) -(it.checkedAt ?: 0L) else it.position.toLong() }))
    val listState = rememberLazyListState()
    // После добавления пункта прокручиваем к нему: в полном списке он иначе
    // оказывается под клавиатурой и выглядит как «не добавился».
    var scrollTarget by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(items, scrollTarget) {
        val target = scrollTarget ?: return@LaunchedEffect
        val index = items.indexOfFirst { it.title == target }
        if (index >= 0) {
            listState.animateScrollToItem(index)
            scrollTarget = null
        }
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        snackbarHost = { FamilySnackbarHost(snackbarHostState) },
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
                        IconButton(onClick = {
                            vm.archiveCard(cardId, true)
                            scope.launch {
                                val result = snackbarHostState.showSnackbar(
                                    message = "Список в архиве",
                                    actionLabel = "Вернуть",
                                    withDismissAction = true,
                                    duration = SnackbarDuration.Short,
                                )
                                if (result == SnackbarResult.ActionPerformed) {
                                    vm.archiveCard(cardId, false)
                                }
                            }
                        }) {
                            Icon(Icons.Default.Archive, contentDescription = "В архив")
                        }
                    } else {
                        IconButton(onClick = {
                            vm.archiveCard(cardId, false)
                            scope.launch {
                                val result = snackbarHostState.showSnackbar(
                                    message = "Список возвращён",
                                    actionLabel = "В архив",
                                    withDismissAction = true,
                                    duration = SnackbarDuration.Short,
                                )
                                if (result == SnackbarResult.ActionPerformed) {
                                    vm.archiveCard(cardId, true)
                                }
                            }
                        }) {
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
                Column(Modifier.weight(1f)) {
                    FamilyTextField(
                        value = input,
                        onValueChange = { input = it.take(MAX_ITEM_TITLE) },
                        placeholder = { Text("Добавить пункт") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                    if (input.length > MAX_ITEM_TITLE - 40) {
                        Text(
                            "${input.length}/$MAX_ITEM_TITLE",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (input.length >= MAX_ITEM_TITLE) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(start = 12.dp, top = 2.dp),
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                IconButton(
                    enabled = input.isNotBlank(),
                    onClick = {
                        val title = input.trim()
                        if (title.isNotEmpty()) {
                            vm.addItem(cardId, title)
                            scrollTarget = title
                            input = ""
                        }
                    },
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Добавить")
                }
            }
        },
    ) { padding ->
        SyncRefreshBox(
            vm = vm,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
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
                itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
                    // Отмеченный пункт уезжает вниз списка (сортировка по checked):
                    // без animateItem он прыгает на новое место мгновенно.
                    Column(
                        Modifier.animateItem(
                            placementSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMediumLow,
                            ),
                        ),
                    ) {
                    val titleColor by animateColorAsState(
                        targetValue = if (item.checked) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        animationSpec = tween(durationMillis = 220),
                        label = "shoppingItemTitleColor",
                    )
                    if (index > 0) {
                        HorizontalDivider(
                            thickness = 1.dp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                    }
                    SwipeActionRow(
                        swipeLeftLabel = if (item.checked) "Вернуть" else "Куплено",
                        swipeLeftIcon = Icons.Default.Check,
                        swipeLeftColor = MaterialTheme.colorScheme.secondary,
                        swipeRightLabel = "Удалить",
                        swipeRightIcon = Icons.Default.Delete,
                        swipeRightColor = MaterialTheme.colorScheme.error,
                        // item читается в момент жеста, а не в момент создания
                        // состояния: поэтому повторный свайп влево снимает отметку.
                        onSwipeLeft = { vm.setItemChecked(item.id, !item.checked) },
                        onSwipeRight = { deleteWithUndo(item.id) },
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
                                    vm.renameItem(
                                        item.id,
                                        editingValue.text.trim().take(MAX_ITEM_TITLE),
                                    )
                                    editingId = null
                                }
                            }
                            val keyboard = LocalSoftwareKeyboardController.current
                            LaunchedEffect(item.id, editingId) { focus.requestFocus() }
                            BasicTextField(
                                value = editingValue,
                                onValueChange = { value ->
                                    // Старое поле может прислать событие уже после
                                    // переключения на соседнюю строку — игнорируем.
                                    if (editingId == item.id) {
                                        val clamped = value.text.take(MAX_ITEM_TITLE)
                                        editingValue = if (clamped == value.text) {
                                            value
                                        } else {
                                            TextFieldValue(clamped, TextRange(clamped.length))
                                        }
                                    }
                                },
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
                                    lineHeight = 20.sp,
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
                                    .clickable { startEdit(item) },
                                style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 20.sp),
                                textDecoration = if (item.checked) TextDecoration.LineThrough else null,
                                color = titleColor,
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

private const val MAX_ITEM_TITLE = 300
