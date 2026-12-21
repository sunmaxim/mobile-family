package ru.ite.family.ui.documents

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import java.io.File
import java.time.Instant
import java.time.ZoneId
import ru.ite.family.data.local.DocumentWithTags
import ru.ite.family.data.local.FolderEntity
import ru.ite.family.ui.FamilyViewModel
import ru.ite.family.ui.components.showUndo
import ru.ite.family.ui.components.NameInputDialog
import ru.ite.family.ui.components.EmptyHint
import ru.ite.family.ui.components.FamilySnackbarHost
import ru.ite.family.ui.components.SyncRefreshBox
import ru.ite.family.ui.components.ZoomableImageDialog
import ru.ite.family.ui.components.documentIcon
import ru.ite.family.util.dayMonthYear
import ru.ite.family.util.documentDisplayName
import ru.ite.family.util.isPlainText

@Composable
fun DocumentsScreen(vm: FamilyViewModel) {
    val context = LocalContext.current
    val folders by vm.folders.collectAsState()
    val allDocuments by vm.allDocuments.collectAsState()
    val tags by vm.tags.collectAsState()
    var currentFolderId by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var showTagCloud by rememberSaveable { mutableStateOf(false) }
    var showTrash by rememberSaveable { mutableStateOf(false) }
    // Открытый в редакторе TXT: полноэкранный диалог поверх списка файлов.
    var editingDocumentId by rememberSaveable { mutableStateOf<String?>(null) }
    // Системная «Назад» из корзины и поиска возвращает к списку, а не уводит
    // со вкладки «Документы» (жалоба из ревью 12.12.2026).
    BackHandler(enabled = showTrash || searchOpen) {
        if (showTrash) showTrash = false else searchOpen = false
    }

    val folderById = remember(folders) { folders.associateBy { it.id } }
    val currentFolder = currentFolderId?.let { folderById[it] }
    // Один поток всех файлов + фильтр по папке: при переходе назад не остаётся
    // «фантомной» строки из предыдущей папки (collectAsState держал старое значение).
    val documents = remember(allDocuments, currentFolderId) {
        allDocuments.filter { it.document.folderId == currentFolderId }
    }

    var nameDialog by remember { mutableStateOf<NameDialogState?>(null) }
    var moveDialog by remember { mutableStateOf<MoveDialogState?>(null) }
    var tagsDialog by remember { mutableStateOf<DocumentWithTags?>(null) }
    var previewImage by remember { mutableStateOf<File?>(null) }
    var pdfFile by remember { mutableStateOf<File?>(null) }
    var emptyTrashConfirm by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    // Удаление сразу в корзину, без лишнего «точно?»: вернуть можно из плашки.
    val deleteDocumentWithUndo: (DocumentWithTags) -> Unit = { item ->
        vm.deleteDocument(item.document.id)
        scope.launch {
            if (snackbarHostState.showUndo("Файл в корзине")) vm.restoreDocument(item.document.id)
        }
    }
    val deleteFolderWithUndo: (FolderEntity) -> Unit = { folder ->
        vm.deleteFolder(folder.id)
        scope.launch {
            if (snackbarHostState.showUndo("Папка в корзине")) vm.restoreFolder(folder.id)
        }
    }
    // Лупа сразу ставит курсор в поле и открывает клавиатуру: иначе надо ещё раз
    // тапнуть по строке поиска, а палец уже ушёл искать поле.
    val searchFocus = remember { FocusRequester() }
    val searchKeyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(searchOpen) {
        if (searchOpen) {
            searchFocus.requestFocus()
            searchKeyboard?.show()
        }
    }

    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) vm.uploadDocument(uri, currentFolderId)
    }

    // Фото документа сразу в открытую папку: камера пишет во временный файл,
    // дальше это обычная загрузка документа.
    var photoUri by remember { mutableStateOf<Uri?>(null) }
    // На Android 8–9 запись в общую Downloads требует разрешения; на 10+ MediaStore
    // пишет без него. Запрос показываем только перед первой выгрузкой папки.
    var pendingExportFolderId by remember { mutableStateOf<String?>(null) }
    val storagePermission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val id = pendingExportFolderId
        pendingExportFolderId = null
        if (granted && id != null) {
            vm.exportFolder(id)
        } else if (id != null) {
            vm.showMessage("Без разрешения на память папку не сохранить в Downloads")
        }
    }
    fun exportFolder(id: String) {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q &&
            androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.WRITE_EXTERNAL_STORAGE,
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            pendingExportFolderId = id
            storagePermission.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            vm.exportFolder(id)
        }
    }
    val camera = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.TakePicture(),
    ) { ok ->
        val uri = photoUri
        if (ok && uri != null) {
            val name = "Документ " + java.time.LocalDateTime.now()
                .format(java.time.format.DateTimeFormatter.ofPattern("dd.MM HH:mm"))
            vm.uploadDocument(uri, currentFolderId, suggestedName = name)
        }
        photoUri = null
    }
    fun takePhoto() {
        runCatching {
            val dir = File(context.cacheDir, "camera").apply { mkdirs() }
            val file = File(dir, "doc-${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            photoUri = uri
            camera.launch(uri)
        }.onFailure {
            vm.showMessage("Камера недоступна: ${it.message}")
        }
    }
    // Приложение уже объявляет CAMERA (QR-сканер), поэтому камера Nothing требует
    // выданное разрешение и для съёмки документа через IMAGE_CAPTURE.
    val cameraPermission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            takePhoto()
        } else {
            vm.showMessage("Без разрешения камеры фото документа не сделать")
        }
    }

    fun openDocument(item: DocumentWithTags) {
        if (isPlainText(item.document.mime)) {
            editingDocumentId = item.document.id
            return
        }
        vm.downloadDocument(item.document.id) { file ->
            when {
                item.document.mime.startsWith("image/") -> previewImage = file
                item.document.mime == "application/pdf" -> pdfFile = file
                else -> openExternally(context, file, item.document.mime)
            }
        }
    }

    if (showTrash) {
        TrashContent(
            vm = vm,
            onBack = { showTrash = false },
            onEmpty = { emptyTrashConfirm = true },
        )
        if (emptyTrashConfirm) {
            AlertDialog(
                onDismissRequest = { emptyTrashConfirm = false },
                title = { Text("Очистить корзину?") },
                text = { Text("Удалённые файлы и папки будут удалены безвозвратно.") },
                confirmButton = {
                    TextButton(onClick = {
                        emptyTrashConfirm = false
                        vm.emptyTrash()
                    }) { Text("Очистить", color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = {
                    TextButton(onClick = { emptyTrashConfirm = false }) { Text("Отмена") }
                },
            )
        }
        return
    }

    val searchResults = remember(query, allDocuments) {
        val text = query.trim().lowercase()
        if (text.isEmpty()) {
            emptyList()
        } else {
            allDocuments.filter { item ->
                item.document.name.lowercase().contains(text) ||
                    item.tags.any { it.name.lowercase().contains(text) }
            }
        }
    }
    val childFolders = remember(folders, currentFolderId) {
        folders.filter { it.parentId == currentFolderId }.sortedBy { it.name }
    }
    val folderOffline = remember(folders, allDocuments) {
        computeFolderOffline(folders, allDocuments)
    }

    Scaffold(
        snackbarHost = { FamilySnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (!searchOpen) {
                var menu by remember { mutableStateOf(false) }
                Column(horizontalAlignment = Alignment.End) {
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("Новая папка") },
                            leadingIcon = { Icon(Icons.Default.Folder, contentDescription = null) },
                            onClick = {
                                menu = false
                                nameDialog = NameDialogState(
                                    title = "Новая папка",
                                    initial = "",
                                ) { name ->
                                    vm.createFolder(currentFolderId, name)
                                }
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Текстовый файл") },
                            leadingIcon = { Icon(Icons.Default.NoteAdd, contentDescription = null) },
                            onClick = {
                                menu = false
                                nameDialog = NameDialogState("Новый текстовый файл", "Заметка") { name ->
                                    vm.createTextDocument(currentFolderId, name) { id ->
                                        editingDocumentId = id
                                    }
                                }
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Загрузить файл") },
                            leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                            onClick = { menu = false; picker.launch(DOCUMENT_TYPES.split(",").toTypedArray()) },
                        )
                        DropdownMenuItem(
                            text = { Text("Снять фото") },
                            leadingIcon = { Icon(Icons.Default.PhotoCamera, contentDescription = null) },
                            onClick = {
                                menu = false
                                if (androidx.core.content.ContextCompat.checkSelfPermission(
                                        context,
                                        android.Manifest.permission.CAMERA,
                                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                                ) {
                                    takePhoto()
                                } else {
                                    cameraPermission.launch(android.Manifest.permission.CAMERA)
                                }
                            },
                        )
                    }
                    FloatingActionButton(onClick = { menu = true }) {
                        Icon(Icons.Default.Add, contentDescription = "Добавить")
                    }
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
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            item {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!searchOpen && currentFolderId != null) {
                        IconButton(onClick = { currentFolderId = currentFolder?.parentId }) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Назад",
                            )
                        }
                    }
                    if (searchOpen) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(searchFocus),
                            singleLine = true,
                            placeholder = { Text("Поиск по имени и тегам") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            trailingIcon = {
                                IconButton(onClick = {
                                    query = ""
                                    searchOpen = false
                                }) {
                                    Icon(Icons.Default.Close, contentDescription = "Закрыть поиск")
                                }
                            },
                        )
                    } else {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Файлы",
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (currentFolder != null) {
                                Text(
                                    folderPath(folderById, currentFolderId).joinToString(" / ") {
                                        it.name
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        IconButton(onClick = { searchOpen = true }) {
                            Icon(Icons.Default.Search, contentDescription = "Поиск")
                        }
                        IconButton(onClick = { showTagCloud = true }) {
                            Icon(Icons.Default.LocalOffer, contentDescription = "Теги")
                        }
                        IconButton(onClick = { showTrash = true }) {
                            Icon(Icons.Default.Delete, contentDescription = "Корзина")
                        }
                    }
                }
            }

            if (query.isNotBlank()) {
                if (searchResults.isEmpty()) {
                    item { EmptyHint("Ничего не найдено") }
                } else {
                    items(searchResults, key = { "search-${it.document.id}" }) { item ->
                        DocumentRow(
                            item = item,
                            onOpen = { openDocument(item) },
                            onDownload = { vm.downloadDocument(item.document.id) { } },
                            onRemoveDownload = { vm.removeDocumentDownload(item.document.id) },
                            onRename = {
                                val display = documentDisplayName(
                                    item.document.name,
                                    item.document.mime,
                                )
                                nameDialog = NameDialogState("Имя файла", display) {
                                    vm.renameDocument(item.document.id, it)
                                }
                            },
                            onMove = {
                                moveDialog = MoveDialogState(
                                    folders = folders,
                                    initial = item.document.folderId,
                                    onPick = { vm.moveDocument(item.document.id, it) },
                                )
                            },
                            onTags = { tagsDialog = item },
                            onDelete = { deleteDocumentWithUndo(item) },
                        )
                    }
                }
            } else {
                if (childFolders.isEmpty() && documents.isEmpty()) {
                    item {
                        EmptyHint(
                            if (currentFolderId == null) {
                                "Пока нет документов — загрузите первый файл"
                            } else {
                                "Папка пуста"
                            },
                        )
                    }
                }
                items(childFolders, key = { "folder-${it.id}" }) { folder ->
                    FolderRow(
                        folder = folder,
                        offline = folderOffline[folder.id],
                        onOpen = { currentFolderId = folder.id },
                        onDownloadOffline = { vm.downloadFolderOffline(folder.id) },
                        onRemoveOffline = { vm.removeFolderDownload(folder.id) },
                        onExport = { exportFolder(folder.id) },
                        onRename = {
                            nameDialog = NameDialogState("Имя папки", folder.name) {
                                vm.renameFolder(folder.id, it)
                            }
                        },
                        onMove = {
                            moveDialog = MoveDialogState(
                                // Собственное поддерево целью быть не может:
                                // репозиторий такой перенос всё равно отвергнет.
                                folders = folders.filterNot {
                                    it.id in subtreeIds(folders, folder.id)
                                },
                                initial = folder.parentId,
                                onPick = { vm.moveFolder(folder.id, it) },
                            )
                        },
                        onDelete = { deleteFolderWithUndo(folder) },
                    )
                }
                items(documents, key = { "document-${it.document.id}" }) { item ->
                    DocumentRow(
                        item = item,
                        onOpen = { openDocument(item) },
                        onDownload = { vm.downloadDocument(item.document.id) { } },
                        onRemoveDownload = { vm.removeDocumentDownload(item.document.id) },
                        onRename = {
                            val display = documentDisplayName(
                                item.document.name,
                                item.document.mime,
                            )
                            nameDialog = NameDialogState("Имя файла", display) {
                                vm.renameDocument(item.document.id, it)
                            }
                        },
                        onMove = {
                            moveDialog = MoveDialogState(
                                folders = folders,
                                initial = item.document.folderId,
                                onPick = { vm.moveDocument(item.document.id, it) },
                            )
                        },
                        onTags = { tagsDialog = item },
                        onDelete = { deleteDocumentWithUndo(item) },
                    )
                }
            }
            item { Spacer(Modifier.height(80.dp)) }
        }
        }
    }

    nameDialog?.let { state ->
        NameInputDialog(
            title = state.title,
            initial = state.initial,
            label = "",
            maxLength = MAX_NAME_LENGTH,
            onDismiss = { nameDialog = null },
            onConfirm = { name ->
                state.onConfirm(name)
                nameDialog = null
            },
        )
    }

    moveDialog?.let { state ->
        MoveDialog(
            folders = state.folders,
            initial = state.initial,
            onDismiss = { moveDialog = null },
            onPick = { parentId ->
                state.onPick(parentId)
                moveDialog = null
            },
        )
    }

    tagsDialog?.let { item ->
        TagsDialog(
            initial = item.tags.map { it.name },
            suggestions = tags.map { it.name },
            onDismiss = { tagsDialog = null },
            onConfirm = { selected ->
                vm.setDocumentTags(item.document.id, selected)
                tagsDialog = null
            },
        )
    }

    if (showTagCloud) {
        TagCloudDialog(
            tags = tags.map { it.name },
            onDismiss = { showTagCloud = false },
            onPick = { name ->
                showTagCloud = false
                searchOpen = true
                query = name
            },
        )
    }

    previewImage?.let { file -> ImageDialog(file) { previewImage = null } }
    pdfFile?.let { file -> PdfDialog(file) { pdfFile = null } }
    editingDocumentId?.let { id ->
        TextEditorDialog(vm = vm, documentId = id, onClose = { editingDocumentId = null })
    }
}

private const val DOCUMENT_TYPES =
    "application/pdf,image/jpeg,image/png," +
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document," +
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet," +
        "text/plain"

/** Имя файла/папки: длиннее 200 символов всё равно неудобно и не влезает в карточку. */
private const val MAX_NAME_LENGTH = 200

private data class NameDialogState(
    val title: String,
    val initial: String,
    val onConfirm: (String) -> Unit,
)

private data class MoveDialogState(
    val folders: List<FolderEntity>,
    val initial: String?,
    val onPick: (String?) -> Unit,
)

@Composable
private fun FolderRow(
    folder: FolderEntity,
    offline: FolderOffline?,
    onOpen: () -> Unit,
    onDownloadOffline: () -> Unit,
    onRemoveOffline: () -> Unit,
    onExport: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Default.Folder,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(28.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(folder.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text("Папка", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (offline != null && offline.hasFiles) {
            Icon(
                imageVector = if (offline.allDownloaded) {
                    Icons.Default.CloudDone
                } else {
                    Icons.Outlined.Cloud
                },
                contentDescription = if (offline.allDownloaded) {
                    "Все файлы офлайн"
                } else {
                    "Не все файлы офлайн"
                },
                tint = if (offline.allDownloaded) {
                    MaterialTheme.colorScheme.secondary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(4.dp))
        }
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Default.MoreVert, contentDescription = "Действия")
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                val info = offline
                if (info != null && info.hasFiles && !info.allDownloaded) {
                    DropdownMenuItem(
                        text = { Text("Скачать для офлайна") },
                        onClick = { menu = false; onDownloadOffline() },
                    )
                }
                if (info != null && info.hasFiles && info.anyDownloaded) {
                    DropdownMenuItem(
                        text = { Text("Удалить с устройства") },
                        onClick = { menu = false; onRemoveOffline() },
                    )
                }
                DropdownMenuItem(
                    text = { Text("Скачать в Downloads") },
                    onClick = { menu = false; onExport() },
                )
                DropdownMenuItem(text = { Text("Переименовать") }, onClick = { menu = false; onRename() })
                DropdownMenuItem(text = { Text("Переместить") }, onClick = { menu = false; onMove() })
                DropdownMenuItem(
                    text = { Text("Удалить", color = MaterialTheme.colorScheme.error) },
                    onClick = { menu = false; onDelete() },
                )
            }
        }
    }
}

@Composable
private fun DocumentRow(
    item: DocumentWithTags,
    onOpen: () -> Unit,
    onDownload: () -> Unit,
    onRemoveDownload: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onTags: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val document = item.document
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            documentIcon(document.mime),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(28.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                documentDisplayName(document.name, document.mime),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
            )
            Text(
                buildString {
                    append(formatSize(document.size))
                    if (item.tags.isNotEmpty()) {
                        append(" · ")
                        append(item.tags.joinToString(", ") { "#${it.name}" })
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = if (document.localPath != null) {
                Icons.Default.CloudDone
            } else {
                // Не скачан — контурное облако, скачан — залитое с галочкой.
                Icons.Outlined.Cloud
            },
            contentDescription = if (document.localPath != null) "Скачан" else "В облаке",
            tint = if (document.localPath != null) {
                MaterialTheme.colorScheme.secondary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.size(20.dp),
        )
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Default.MoreVert, contentDescription = "Действия")
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Открыть") }, onClick = { menu = false; onOpen() })
                if (document.localPath == null) {
                    DropdownMenuItem(
                        text = { Text("Скачать для офлайна") },
                        onClick = { menu = false; onDownload() },
                    )
                } else {
                    DropdownMenuItem(
                        text = { Text("Удалить с устройства") },
                        onClick = { menu = false; onRemoveDownload() },
                    )
                }
                DropdownMenuItem(text = { Text("Переименовать") }, onClick = { menu = false; onRename() })
                DropdownMenuItem(text = { Text("Переместить") }, onClick = { menu = false; onMove() })
                DropdownMenuItem(text = { Text("Теги") }, onClick = { menu = false; onTags() })
                DropdownMenuItem(
                    text = { Text("Удалить", color = MaterialTheme.colorScheme.error) },
                    onClick = { menu = false; onDelete() },
                )
            }
        }
    }
}

@Composable
private fun TrashContent(
    vm: FamilyViewModel,
    onBack: () -> Unit,
    onEmpty: () -> Unit,
) {
    val folders by vm.trashFolders.collectAsState()
    val documents by vm.trashDocuments.collectAsState()
    Scaffold { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                    Text(
                        "Корзина",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    if (folders.isNotEmpty() || documents.isNotEmpty()) {
                        TextButton(onClick = onEmpty) { Text("Очистить") }
                    }
                }
                Text(
                    "Удалённое хранится 30 дней, затем исчезает.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (folders.isEmpty() && documents.isEmpty()) {
                item { EmptyHint("Корзина пуста") }
            }
            items(folders, key = { "trash-folder-${it.id}" }) { folder ->
                TrashRow(
                    title = folder.name,
                    subtitle = "Папка · удалена ${folder.deletedAt?.toDateLabel().orEmpty()}",
                    icon = Icons.Default.Folder,
                    onRestore = { vm.restoreFolder(folder.id) },
                )
            }
            items(documents, key = { "trash-doc-${it.document.id}" }) { item ->
                TrashRow(
                    title = documentDisplayName(item.document.name, item.document.mime),
                    subtitle = "Файл · удалён ${item.document.deletedAt?.toDateLabel().orEmpty()}",
                    icon = documentIcon(item.document.mime),
                    onRestore = { vm.restoreDocument(item.document.id) },
                )
            }
            item { Spacer(Modifier.height(80.dp)) }
        }
    }
}

@Composable
private fun TrashRow(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onRestore: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onRestore) {
            Icon(Icons.Default.Restore, contentDescription = "Восстановить")
        }
    }
}

@Composable
private fun MoveDialog(
    folders: List<FolderEntity>,
    initial: String?,
    onDismiss: () -> Unit,
    onPick: (String?) -> Unit,
) {
    var selected by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Переместить в папку") },
        text = {
            Column {
                MoveOption("Корень", selected == null) { selected = null }
                folders.sortedBy { it.depth }.forEach { folder ->
                    MoveOption("  ".repeat(folder.depth - 1) + folder.name, selected == folder.id) {
                        selected = folder.id
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onPick(selected) }) { Text("Переместить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
private fun MoveOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                Color.Transparent
            },
        ),
    ) {
        Text(label, modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp))
    }
}

@Composable
private fun TagsDialog(
    initial: List<String>,
    suggestions: List<String>,
    onDismiss: () -> Unit,
    onConfirm: (List<String>) -> Unit,
) {
    var selected by remember { mutableStateOf(initial.distinct()) }
    var input by remember { mutableStateOf("") }

    fun normalize(raw: String): String = raw.trim().removePrefix("#").lowercase()

    fun add(raw: String) {
        val name = normalize(raw)
        if (name.isNotBlank() && name !in selected) selected = selected + name
        input = ""
    }

    val available = suggestions
        .map { normalize(it) }
        .distinct()
        .filter { it !in selected && (input.isBlank() || it.contains(input.trim().lowercase())) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Теги") },
        text = {
            Column {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    selected.forEach { name ->
                        InputChip(
                            selected = true,
                            onClick = { selected = selected - name },
                            label = { Text(name) },
                            trailingIcon = {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Убрать тег",
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                        )
                    }
                }
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    placeholder = { Text("Новый тег") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { add(input) }),
                    trailingIcon = {
                        if (input.isNotBlank()) {
                            IconButton(onClick = { add(input) }) {
                                Icon(Icons.Default.Add, contentDescription = "Добавить тег")
                            }
                        }
                    },
                )
                if (available.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .padding(top = 10.dp)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        available.take(12).forEach { name ->
                            InputChip(
                                selected = false,
                                onClick = { add(name) },
                                label = { Text("#$name") },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(selected) }) { Text("Сохранить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagCloudDialog(
    tags: List<String>,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    var filter by remember { mutableStateOf("") }
    val visible = remember(tags, filter) {
        val text = filter.trim().lowercase()
        if (text.isEmpty()) tags else tags.filter { it.lowercase().contains(text) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Теги") },
        text = {
            Column {
                OutlinedTextField(
                    value = filter,
                    onValueChange = { filter = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge,
                    placeholder = { Text("Поиск тега") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                )
                if (visible.isNotEmpty()) {
                    FlowRow(
                        modifier = Modifier.padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        visible.forEach { name ->
                            FilterChip(
                                selected = false,
                                onClick = { onPick(name) },
                                label = { Text("#$name") },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } },
    )
}

@Composable
private fun ImageDialog(file: File, onDismiss: () -> Unit) {
    // Декод фотографии 12 Мп в композиции — это ~48 МБ ARGB на главном потоке:
    // OOM и фриз при открытии. Декодируем в IO и с уменьшением под экран.
    var bitmap by remember(file.path) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(file.path) {
        bitmap = withContext(Dispatchers.IO) { decodeBounded(file, 2048)?.asImageBitmap() }
    }
    ZoomableImageDialog(bitmap = bitmap, contentDescription = "Документ", onDismiss = onDismiss)
}

/** Декод с шагом 2^N: в память попадает ~maxSide px, а не полный кадр камеры. */
private fun decodeBounded(file: File, maxSide: Int): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    var sample = 1
    while (bounds.outWidth / sample > maxSide || bounds.outHeight / sample > maxSide) sample *= 2
    BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
}.getOrNull()

@Composable
private fun PdfDialog(file: File, onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val renderer = remember(file.path) {
            runCatching {
                PdfRenderer(
                    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY),
                )
            }.getOrNull()
        }
        DisposableEffect(renderer) { onDispose { renderer?.close() } }
        var page by remember { mutableIntStateOf(0) }
        var scale by remember { mutableFloatStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }
        var viewport by remember { mutableStateOf(IntSize.Zero) }

        Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (renderer == null) {
                Text(
                    "Не удалось открыть PDF",
                    color = Color.White,
                    modifier = Modifier.align(Alignment.Center),
                )
            } else {
                var bitmap by remember(page, renderer) { mutableStateOf<Bitmap?>(null) }
                LaunchedEffect(page, renderer) {
                    bitmap = withContext(Dispatchers.IO) { renderPdfPage(renderer, page) }
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .onSizeChanged { viewport = it }
                        .pointerInput(page) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val next = (scale * zoom).coerceIn(1f, 5f)
                                scale = next
                                offset = if (next <= 1.01f) {
                                    Offset.Zero
                                } else {
                                    clampOffset(offset + pan, next, viewport)
                                }
                            }
                        }
                        .pointerInput(page) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (scale > 1.01f) {
                                        scale = 1f
                                        offset = Offset.Zero
                                    } else {
                                        scale = 2.5f
                                        offset = clampOffset(Offset.Zero, 2.5f, viewport)
                                    }
                                },
                            )
                        },
                ) {
                    val pageBitmap = bitmap
                    if (pageBitmap != null) {
                        Image(
                            bitmap = pageBitmap.asImageBitmap(),
                            contentDescription = "Страница ${page + 1}",
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer(
                                    scaleX = scale,
                                    scaleY = scale,
                                    translationX = offset.x,
                                    translationY = offset.y,
                                ),
                            contentScale = ContentScale.Fit,
                        )
                    }
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.TopEnd),
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Закрыть", tint = Color.White)
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    TextButton(
                        enabled = page > 0,
                        onClick = {
                            page -= 1
                            scale = 1f
                            offset = Offset.Zero
                        },
                    ) { Text("‹", color = Color.White, fontSize = 28.sp) }
                    Text(
                        "${page + 1} / ${renderer.pageCount}",
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    TextButton(
                        enabled = page < renderer.pageCount - 1,
                        onClick = {
                            page += 1
                            scale = 1f
                            offset = Offset.Zero
                        },
                    ) { Text("›", color = Color.White, fontSize = 28.sp) }
                }
            }
        }
    }
}

private fun clampOffset(offset: Offset, scale: Float, viewport: IntSize): Offset {
    val maxX = viewport.width * (scale - 1f) / 2f
    val maxY = viewport.height * (scale - 1f) / 2f
    return Offset(
        offset.x.coerceIn(-maxX, maxX),
        offset.y.coerceIn(-maxY, maxY),
    )
}

private fun renderPdfPage(renderer: PdfRenderer, index: Int): Bitmap? = runCatching {
    renderer.openPage(index).use { page ->
        val width = 1400
        val height = (width * page.height.toFloat() / page.width).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(AndroidColor.WHITE)
        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        bitmap
    }
}.getOrNull()

private data class FolderOffline(
    val hasFiles: Boolean,
    val allDownloaded: Boolean,
    val anyDownloaded: Boolean,
)

/** Сама папка и всё её поддерево — цели перемещения внутри себя запрещены. */
private fun subtreeIds(folders: List<FolderEntity>, rootId: String): Set<String> {
    val result = mutableSetOf(rootId)
    var added = true
    while (added) {
        added = false
        folders.forEach { folder ->
            if (folder.parentId in result && result.add(folder.id)) added = true
        }
    }
    return result
}

/** Офлайн-статус папки: все файлы внутри (с учётом вложенных) скачаны или нет. */
private fun computeFolderOffline(
    folders: List<FolderEntity>,
    documents: List<DocumentWithTags>,
): Map<String, FolderOffline> {
    val children = folders.groupBy { it.parentId }
    val files = documents.groupBy { it.document.folderId }
    val result = mutableMapOf<String, FolderOffline>()

    fun walk(id: String): FolderOffline {
        var hasFiles = false
        var allDownloaded = true
        var anyDownloaded = false
        val own = files[id].orEmpty()
        if (own.isNotEmpty()) {
            hasFiles = true
            allDownloaded = own.all { it.document.localPath != null }
            anyDownloaded = own.any { it.document.localPath != null }
        }
        children[id].orEmpty().forEach { child ->
            val sub = walk(child.id)
            if (sub.hasFiles) {
                hasFiles = true
                allDownloaded = allDownloaded && sub.allDownloaded
                anyDownloaded = anyDownloaded || sub.anyDownloaded
            }
        }
        return FolderOffline(hasFiles, allDownloaded, anyDownloaded).also { result[id] = it }
    }

    folders.forEach { walk(it.id) }
    return result
}

private fun folderPath(
    byId: Map<String, FolderEntity>,
    id: String?,
): List<FolderEntity> {
    val path = mutableListOf<FolderEntity>()
    var cursor = id
    while (cursor != null) {
        val folder = byId[cursor] ?: break
        path.add(0, folder)
        cursor = folder.parentId
    }
    return path
}

private fun formatSize(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> "%.1f МБ".format(bytes / (1024.0 * 1024.0))
    bytes >= 1024 -> "${bytes / 1024} КБ"
    else -> "$bytes Б"
}

private fun Long.toDateLabel(): String =
    Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDate().dayMonthYear()

private fun openExternally(context: Context, file: File, mime: String) {
    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
