package ru.ite.family.ui.setup

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.toMutableStateList
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import ru.ite.family.data.local.MemberEntity
import ru.ite.family.data.sync.JoinQrParser
import ru.ite.family.data.sync.MemberDto
import ru.ite.family.data.sync.PeekResponse
import ru.ite.family.ui.components.FamilyTextField
import ru.ite.family.ui.components.MemberAvatar
import ru.ite.family.ui.components.familyFilterChipColors

@Composable
fun SetupScreen(
    onSave: (adults: List<String>, children: List<String>) -> Unit,
    onJoin: (name: String, serverUrl: String, inviteCode: String, existingMemberId: String?) -> Unit,
    onPeek: (serverUrl: String, inviteCode: String) -> Unit,
    onResetPeek: () -> Unit,
    joining: Boolean = false,
    peeking: Boolean = false,
    joinError: String? = null,
    joinPeek: PeekResponse? = null,
) {
    // rememberSaveable: поворот на экране подключения не должен стирать
    // введённые имена, адрес сервера и код приглашения.
    val adults = rememberSaveable(saver = stringListSaver()) {
        mutableStateListOf<String>()
    }
    val children = rememberSaveable(saver = stringListSaver()) {
        mutableStateListOf<String>()
    }
    var mode by rememberSaveable { mutableStateOf("create") }
    var joinName by rememberSaveable { mutableStateOf("") }
    var serverUrl by rememberSaveable { mutableStateOf("") }
    var inviteCode by rememberSaveable { mutableStateOf("") }
    var selectedMemberId by rememberSaveable { mutableStateOf<String?>(null) }
    var scannedMemberId by rememberSaveable { mutableStateOf<String?>(null) }
    var showScanner by rememberSaveable { mutableStateOf(false) }
    var scanMessage by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            showScanner = true
        } else {
            scanMessage = "Без доступа к камере введите адрес и код вручную"
        }
    }

    LaunchedEffect(joinPeek, scannedMemberId) {
        val target = scannedMemberId ?: return@LaunchedEffect
        val peek = joinPeek ?: return@LaunchedEffect
        if (peek.members.any { it.id == target && it.kind == "adult" }) {
            selectedMemberId = target
        }
    }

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
                if (joinPeek == null) {
                    item {
                        Text(
                            "Быстрее всего — отсканировать QR со страницы сервера.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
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
                            enabled = !peeking && !joining,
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
                        Spacer(Modifier.height(4.dp))
                    }
                }
                item {
                    FamilyTextField(
                        value = serverUrl,
                        onValueChange = {
                            serverUrl = it
                            scannedMemberId = null
                            if (joinPeek != null) onResetPeek()
                        },
                        label = { Text("Адрес сервера") },
                        placeholder = { Text("http://адрес:8790") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                }
                item {
                    FamilyTextField(
                        value = inviteCode,
                        onValueChange = {
                            inviteCode = it
                            scannedMemberId = null
                            if (joinPeek != null) onResetPeek()
                        },
                        label = { Text("Код приглашения") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                }
                if (joinPeek == null) {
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
                            onClick = { onPeek(serverUrl, inviteCode) },
                            enabled = !peeking && !joining &&
                                serverUrl.isNotBlank() && inviteCode.isNotBlank(),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (peeking) {
                                CircularProgressIndicator(
                                    modifier = Modifier.width(18.dp).height(18.dp),
                                    strokeWidth = 2.dp,
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Text("Найти семью")
                        }
                        Text(
                            "Сначала покажем участников — выберете себя, чтобы не завести дубль.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(24.dp))
                    }
                } else {
                    item {
                        Text(
                            "Семья «${joinPeek.family.name}»",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            "Кто вы на этом телефоне?",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(4.dp))
                    }
                    item {
                        Column {
                            joinPeek.members.forEach { member ->
                                val selectable = member.kind == "adult"
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .selectable(
                                            selected = selectedMemberId == member.id,
                                            enabled = selectable,
                                            onClick = { selectedMemberId = member.id },
                                        )
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    RadioButton(
                                        selected = selectedMemberId == member.id,
                                        enabled = selectable,
                                        onClick = { selectedMemberId = member.id },
                                    )
                                    MemberAvatar(member.toEntity())
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        Text(member.name, style = MaterialTheme.typography.bodyLarge)
                                        Text(
                                            if (selectable) "Взрослый" else "Ребёнок — только участник событий",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .selectable(
                                        selected = selectedMemberId == null,
                                        onClick = { selectedMemberId = null },
                                    )
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(
                                    selected = selectedMemberId == null,
                                    onClick = { selectedMemberId = null },
                                )
                                Text(
                                    "Меня нет в списке — я новый участник",
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                            }
                            if (selectedMemberId == null) {
                                FamilyTextField(
                                    value = joinName,
                                    onValueChange = { joinName = it },
                                    label = { Text("Как вас зовут") },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                )
                            }
                        }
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
                            onClick = {
                                onJoin(
                                    joinName,
                                    serverUrl,
                                    inviteCode,
                                    selectedMemberId,
                                )
                            },
                            enabled = !joining && (
                                selectedMemberId != null || joinName.isNotBlank()
                                ),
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
                        TextButton(
                            onClick = {
                                selectedMemberId = null
                                onResetPeek()
                            },
                        ) {
                            Text("Другой сервер")
                        }
                        Spacer(Modifier.height(24.dp))
                    }
                }
            }
        }
    }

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
                    serverUrl = parsed.serverUrl
                    inviteCode = parsed.inviteCode
                    scannedMemberId = parsed.memberId
                    onPeek(parsed.serverUrl, parsed.inviteCode)
                    true
                }
            },
        )
    }
}

private fun MemberDto.toEntity() = MemberEntity(
    id = id,
    name = name,
    kind = kind,
    color = color.removePrefix("#").toLongOrNull(16)?.let { 0xFF000000L or it } ?: 0xFF2563EB,
)

/** Saver для списка имён: SnapshotStateList переживает поворот и смерть процесса. */
private fun stringListSaver() = listSaver<androidx.compose.runtime.snapshots.SnapshotStateList<String>, String>(
    save = { it.toList() },
    restore = { it.toMutableStateList() },
)
