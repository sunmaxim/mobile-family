package ru.ite.family.ui.sync

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ru.ite.family.data.local.SyncConflictEntity
import ru.ite.family.data.sync.ConflictDiff
import androidx.compose.material3.RadioButton
import ru.ite.family.data.sync.JoinQrParser
import ru.ite.family.data.sync.PeekResponse
import ru.ite.family.ui.FamilyViewModel
import ru.ite.family.ui.components.FamilyTextField
import ru.ite.family.ui.setup.QrScannerDialog

private const val DEFAULT_SERVER = ""

@Composable
fun SyncSection(vm: FamilyViewModel) {
    val state by vm.syncState.collectAsState()
    val syncing by vm.syncing.collectAsState()
    val conflicts by vm.conflictCount.collectAsState()
    val syncError by vm.syncError.collectAsState()
    val connectError by vm.connectError.collectAsState()
    val online by vm.serverOnline.collectAsState()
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
        // Адрес, значок связи и синхронизация — в одной строке: текст «сервер доступен»
        // избыточен, значка и кнопки-иконки хватает.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                state?.serverUrl.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = when (online) {
                    true -> Icons.Default.CloudDone
                    false -> Icons.Default.CloudOff
                    null -> Icons.Default.Cloud
                },
                contentDescription = when (online) {
                    true -> "Сервер доступен"
                    false -> "Сервер недоступен — правки уйдут, когда связь появится"
                    null -> "Связь с сервером ещё не проверена"
                },
                tint = when (online) {
                    true -> MaterialTheme.colorScheme.secondary
                    false -> MaterialTheme.colorScheme.error
                    null -> MaterialTheme.colorScheme.outline
                },
                modifier = Modifier.size(20.dp),
            )
            IconButton(onClick = { vm.syncNow() }, enabled = !syncing) {
                if (syncing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(
                        Icons.Default.Sync,
                        contentDescription = "Синхронизировать",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        val errorText = syncError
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
        if (conflicts > 0) {
            TextButton(onClick = { showConflicts = true }) {
                Text("Разобрать · $conflicts")
            }
        }
        TextButton(onClick = { showConnect = true }) {
            Text("Сменить сервер")
        }
    }

    if (showConnect) {
        val switching = !state?.serverUrl.isNullOrBlank()
        ServerConnectDialog(
            // При смене сервера адрес не подставляем: смысл действия — новый адрес.
            initialUrl = if (switching) "" else DEFAULT_SERVER,
            switching = switching,
            peek = vm.joinPeek.collectAsState().value,
            peeking = vm.peeking.collectAsState().value,
            peekError = connectError,
            onPeek = { url, code -> vm.peekServer(url, code) },
            onResetPeek = { vm.resetServerPeek() },
            onConnect = { url, code -> vm.connectServer(url, code) },
            onConnectAs = { url, code, memberId -> vm.connectServerAs(url, code, memberId) },
            onDismiss = {
                showConnect = false
                vm.resetServerPeek()
            },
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
    switching: Boolean = false,
    peek: PeekResponse?,
    peeking: Boolean,
    peekError: String?,
    onPeek: (String, String) -> Unit,
    onResetPeek: () -> Unit,
    onConnect: (String, String) -> Unit,
    onConnectAs: (String, String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var url by remember { mutableStateOf(initialUrl) }
    var code by remember { mutableStateOf("") }
    // Выбор делается явно: подставлять первого взрослого нельзя — так телефон
    // жены привязывался к «Максиму» и появлялись дубли участников.
    var selectedMemberId by remember { mutableStateOf<String?>(null) }
    var asNewMember by remember { mutableStateOf(false) }
    val adults = peek?.members.orEmpty().filter { it.kind == "adult" }
    val context = LocalContext.current
    var showScanner by remember { mutableStateOf(false) }
    var scanMessage by remember { mutableStateOf<String?>(null) }
    var scannedMemberId by remember { mutableStateOf<String?>(null) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            showScanner = true
        } else {
            scanMessage = "Без доступа к камере введите адрес и код вручную"
        }
    }
    // Персональный QR несёт member: после peek выбираем этого взрослого.
    LaunchedEffect(peek, scannedMemberId) {
        val target = scannedMemberId ?: return@LaunchedEffect
        val found = peek ?: return@LaunchedEffect
        if (found.members.any { it.id == target && it.kind == "adult" }) {
            selectedMemberId = target
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when {
                    peek != null -> "Кто вы в этой семье?"
                    switching -> "Сменить сервер"
                    else -> "Подключить сервер"
                }
            )
        },
        text = {
            if (peek == null) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            scanMessage = null
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.CAMERA,
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) showScanner = true
                            else permissionLauncher.launch(Manifest.permission.CAMERA)
                        },
                        enabled = !peeking,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Default.QrCodeScanner, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Сканировать QR")
                    }
                    if (scanMessage != null) {
                        Text(
                            scanMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Text(
                        "Или введите адрес и код вручную",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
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
                        if (switching) {
                            "Локальные записи уедут на новый сервер. Файлы документов " +
                                "так не переносятся — их копируют на сервере."
                        } else {
                            "Код показывает сервер. Локальные задачи и покупки уедут на сервер."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (peekError != null) {
                        Text(
                            peekError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "Выберите себя — телефон привяжется к вашему участнику, а данные " +
                            "с телефона загрузятся в семью. Если вы здесь впервые — «я новый».",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    adults.forEach { member ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    selectedMemberId = member.id
                                    asNewMember = false
                                }
                                .padding(vertical = 4.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = selectedMemberId == member.id && !asNewMember,
                                onClick = {
                                    selectedMemberId = member.id
                                    asNewMember = false
                                },
                            )
                            Text(member.name, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                selectedMemberId = null
                                asNewMember = true
                            }
                            .padding(vertical = 4.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = asNewMember,
                            onClick = {
                                selectedMemberId = null
                                asNewMember = true
                            },
                        )
                        Text(
                            "Я новый участник",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (peek == null) {
                TextButton(
                    enabled = url.isNotBlank() && code.isNotBlank() && !peeking,
                    onClick = { onPeek(url, code) },
                ) { Text(if (peeking) "Ищу семью…" else "Далее") }
            } else {
                TextButton(
                    enabled = asNewMember || selectedMemberId != null,
                    onClick = {
                        val memberId = selectedMemberId
                        if (asNewMember || memberId == null) {
                            onConnect(url, code)
                        } else {
                            onConnectAs(url, code, memberId)
                        }
                        onDismiss()
                    },
                ) { Text("Подключить") }
            }
        },
        dismissButton = {
            if (peek == null) {
                TextButton(onClick = onDismiss) { Text("Отмена") }
            } else {
                TextButton(onClick = onResetPeek) { Text("Назад") }
            }
        },
    )

    if (showScanner) {
        QrScannerDialog(
            onDismiss = { showScanner = false },
            onQr = { raw ->
                val parsed = JoinQrParser.parse(raw)
                if (parsed == null) {
                    false
                } else {
                    showScanner = false
                    scanMessage = null
                    url = parsed.serverUrl
                    code = parsed.inviteCode
                    scannedMemberId = parsed.memberId
                    onPeek(parsed.serverUrl, parsed.inviteCode)
                    true
                }
            },
        )
    }
}

@Composable
fun ConflictsDialog(vm: FamilyViewModel, onDismiss: () -> Unit) {
    val conflicts by vm.conflicts.collectAsState()
    // Первый сбор StateFlow может прийти пустым до чтения Room — нельзя
    // закрывать диалог сразу, иначе он «не открывается с первого раза».
    var hadConflicts by remember { mutableStateOf(false) }

    LaunchedEffect(conflicts) {
        if (conflicts.isNotEmpty()) {
            hadConflicts = true
        } else if (hadConflicts) {
            onDismiss()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .wrapContentHeight(),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (conflicts.isEmpty()) {
                            "Конфликты"
                        } else {
                            "Конфликты · ${conflicts.size}"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onDismiss) { Text("Закрыть") }
                }
                if (conflicts.isNotEmpty()) {
                    Text(
                        "Нажмите на значение, чтобы выбрать сторону для объединения.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 520.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(conflicts, key = { it.id }) { conflict ->
                            ConflictCard(
                                conflict = conflict,
                                onResolve = { useMine -> vm.resolveConflict(conflict.id, useMine) },
                                onMerge = { merged -> vm.resolveConflictMerged(conflict.id, merged) },
                            )
                        }
                    }
                } else {
                    Text("Конфликтов нет")
                }
            }
        }
    }
}

@Composable
private fun ConflictCard(
    conflict: SyncConflictEntity,
    onResolve: (Boolean) -> Unit,
    onMerge: (String) -> Unit,
) {
    val fields = remember(conflict.id) {
        ConflictDiff.fields(conflict.localJson, conflict.serverJson)
    }
    // Пустой localJson — на телефоне запись удалена; пустой serverJson — удалена на сервере.
    val localDeleted = conflict.localJson.isBlank() || ConflictDiff.deleted(conflict.localJson)
    val serverDeleted = conflict.serverJson.isBlank() || ConflictDiff.deleted(conflict.serverJson)
    // По умолчанию каждое поле берём из «моей» версии; касание второй
    // колонки переключает только это поле — так собирается объединение.
    val choices = remember(conflict.id) { mutableStateMapOf<String, Boolean>() }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                conflict.title.ifBlank { conflict.entity },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                ConflictDiff.context(
                    conflict.entity,
                    conflict.serverJson.ifBlank { conflict.localJson },
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (localDeleted || serverDeleted || fields.isEmpty()) {
                Text(
                    when {
                        localDeleted && !serverDeleted ->
                            "Вы удалили это на телефоне, а на сервере запись ещё есть."
                        serverDeleted && !localDeleted ->
                            "На сервере запись удалена, а на телефоне остались изменения."
                        localDeleted && serverDeleted ->
                            "Удалено и на телефоне, и на сервере."
                        else ->
                            "Содержимое совпадает, различается только версия — " +
                                "можно выбрать любую."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                fields.forEach { field ->
                    val useLocal = choices[field.key] ?: true
                    Text(
                        field.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        FieldSide(
                            title = "Моя",
                            value = field.local,
                            selected = useLocal,
                            modifier = Modifier.weight(1f),
                            onClick = { choices[field.key] = true },
                        )
                        FieldSide(
                            title = "Серверная",
                            value = field.server,
                            selected = !useLocal,
                            modifier = Modifier.weight(1f),
                            onClick = { choices[field.key] = false },
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (localDeleted) {
                    TextButton(
                        onClick = { onResolve(true) },
                        modifier = Modifier.weight(1f).height(38.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp),
                    ) { Text("Удалить везде", maxLines = 1) }
                    TextButton(
                        onClick = { onResolve(false) },
                        modifier = Modifier.weight(1f).height(38.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp),
                    ) { Text("Оставить на сервере", maxLines = 1) }
                } else if (serverDeleted) {
                    TextButton(
                        onClick = { onResolve(false) },
                        modifier = Modifier.weight(1f).height(38.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp),
                    ) { Text("Удалить на телефоне", maxLines = 1) }
                    TextButton(
                        onClick = { onResolve(true) },
                        modifier = Modifier.weight(1f).height(38.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp),
                    ) { Text("Оставить у меня", maxLines = 1) }
                } else {
                    TextButton(
                        onClick = { onResolve(true) },
                        modifier = Modifier.weight(1f).height(38.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp),
                    ) { Text("Моя", maxLines = 1) }
                    TextButton(
                        onClick = { onResolve(false) },
                        modifier = Modifier.weight(1f).height(38.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp),
                    ) { Text("Серверная", maxLines = 1) }
                    Button(
                        enabled = fields.isNotEmpty(),
                        onClick = {
                            ConflictDiff.merge(
                                localJson = conflict.localJson,
                                serverJson = conflict.serverJson,
                                useLocal = choices.toMap(),
                            )?.let(onMerge)
                        },
                        modifier = Modifier.weight(1.25f).height(38.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp),
                    ) { Text("Объединить", maxLines = 1) }
                }
            }
        }
    }
}

@Composable
private fun FieldSide(
    title: String,
    value: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surface
                },
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
    }
}
