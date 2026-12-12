package ru.ite.family.ui.settings

import ru.ite.family.reminders.ReminderScheduler
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.biometric.BiometricManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ru.ite.family.data.local.MemberEntity
import ru.ite.family.ui.FamilyViewModel
import ru.ite.family.ui.components.ConfirmDialog
import ru.ite.family.ui.components.FamilySwitch
import ru.ite.family.ui.components.FamilyTextField
import ru.ite.family.ui.components.MemberAvatar
import ru.ite.family.ui.components.NameInputDialog
import ru.ite.family.ui.lock.PinSetupDialog
import ru.ite.family.ui.lock.PinVerifyDialog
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
    val lockEnabled by vm.lockEnabled.collectAsState()
    val biometricEnabled by vm.biometricEnabled.collectAsState()
    val biometricAvailable = remember(context) {
        BiometricManager.from(context)
            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
            BiometricManager.BIOMETRIC_SUCCESS
    }
    var lockFlow by remember { mutableStateOf<LockFlow?>(null) }
    var qrOpen by remember { mutableStateOf(false) }
    val joinQr by vm.joinQr.collectAsState()
    val syncState by vm.syncState.collectAsState()
    val members by vm.members.collectAsState()
    val currentId by vm.currentMemberId.collectAsState()
    val serverUrl = syncState?.serverUrl.orEmpty()

    val current = members.orEmpty().firstOrNull { it.id == currentId }
    val others = remember(members, currentId) {
        members.orEmpty()
            .filter { it.id != currentId }
            .sortedWith(compareBy({ if (it.kind == "adult") 0 else 1 }, { it.createdAt }))
    }

    // Поля «Добавить участника» — на уровне экрана: объявленные внутри item{}
    // LazyColumn они теряли ввод, когда карточка уезжала за край.
    var newName by rememberSaveable { mutableStateOf("") }
    var newKind by rememberSaveable { mutableStateOf("adult") }
    var editMember by remember { mutableStateOf<MemberEntity?>(null) }
    var deleteMember by remember { mutableStateOf<MemberEntity?>(null) }
    var photoMember by remember { mutableStateOf<MemberEntity?>(null) }
    var photoPickFor by remember { mutableStateOf<String?>(null) }
    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        val id = photoPickFor
        photoPickFor = null
        if (uri != null && id != null) vm.setMemberAvatarFromUri(id, uri)
    }
    val requestPhoto: (String) -> Unit = { id ->
        photoPickFor = id
        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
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

            if (current != null) {
                item {
                    SettingsCard("Я") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            EditableAvatar(
                                member = current,
                                size = 72.dp,
                                onClick = { photoMember = current },
                            )
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        current.name,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    IconButton(
                                        onClick = { editMember = current },
                                        modifier = Modifier.size(32.dp),
                                    ) {
                                        Icon(
                                            Icons.Default.Edit,
                                            contentDescription = "Переименовать",
                                            modifier = Modifier.size(18.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Text(
                                    "Этот телефон",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }

            item {
                SettingsCard("Моя семья") {
                    if (others.isEmpty()) {
                        Text(
                            "Пока никого нет",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    others.forEach { member ->
                        FamilyMemberRow(
                            member = member,
                            canManage = member.kind == "child",
                            onEdit = { editMember = member },
                            onPhoto = { requestPhoto(member.id) },
                            onDelete = { deleteMember = member },
                        )
                    }

                    HorizontalDivider(Modifier.padding(vertical = 8.dp))

                    Text("Добавить участника", style = MaterialTheme.typography.labelLarge)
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

                    if (serverUrl.isNotBlank()) {
                        TextButton(
                            onClick = {
                                qrOpen = true
                                vm.loadJoinQr()
                            },
                        ) {
                            Icon(Icons.Default.QrCode2, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Показать QR для подключения телефона")
                        }
                    }
                }
            }

            item {
                SettingsCard("Напоминания") {
                    val lifecycleOwner = LocalLifecycleOwner.current
                    var exactAllowed by remember {
                        mutableStateOf(ReminderScheduler.canScheduleExact(context))
                    }
                    // Вернулись из системных настроек — перепроверяем и, если точные
                    // алярмы разрешили, пересобираем расписание (IMP-85).
                    DisposableEffect(lifecycleOwner) {
                        val observer = LifecycleEventObserver { _, event ->
                            if (event == Lifecycle.Event.ON_RESUME) {
                                val now = ReminderScheduler.canScheduleExact(context)
                                if (now && !exactAllowed) vm.rescheduleReminders()
                                exactAllowed = now
                            }
                        }
                        lifecycleOwner.lifecycle.addObserver(observer)
                        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Точное время", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                if (exactAllowed) {
                                    "Напоминания приходят в выбранную минуту"
                                } else {
                                    "Разрешите «Будильники и напоминания», иначе система " +
                                        "может сдвинуть время"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (!exactAllowed) {
                            TextButton(
                                onClick = { ReminderScheduler.requestExactAlarmPermission(context) },
                            ) { Text("Разрешить") }
                        }
                    }
                }
            }

            item {
                SettingsCard("Синхронизация") {
                    SyncSection(vm)
                }
            }

            item {
                SettingsCard("Оформление") {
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
                        Column(Modifier.weight(1f)) {
                            Text("Защита приложения", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                if (lockEnabled) {
                                    "PIN или биометрия при открытии"
                                } else {
                                    "Спросить PIN при открытии"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        FamilySwitch(
                            checked = lockEnabled,
                            onCheckedChange = { on ->
                                lockFlow = if (on) LockFlow.SETUP else LockFlow.DISABLE
                            },
                        )
                    }
                    if (lockEnabled) {
                        HorizontalDivider(Modifier.padding(vertical = 10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Разблокировка по биометрии")
                                Text(
                                    if (biometricAvailable) {
                                        "Отпечаток или лицо телефона"
                                    } else {
                                        "Биометрия не настроена в системе"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            FamilySwitch(
                                checked = biometricEnabled,
                                enabled = biometricAvailable,
                                onCheckedChange = { vm.setLockBiometric(it) },
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { lockFlow = LockFlow.CHANGE_VERIFY }) {
                                Text("Сменить PIN")
                            }
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick = { vm.lockAppNow() }) {
                                Text("Заблокировать")
                            }
                        }
                    } else {
                        Text(
                            "PIN хранится только на этом телефоне и на сервер не передаётся.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            }

            item {
                SettingsCard("О приложении") {
                    Text("Семья · версия $version", style = MaterialTheme.typography.bodyMedium)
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

    photoMember?.let { member ->
        val hasPhoto = !member.avatar.isNullOrBlank()
        AlertDialog(
            onDismissRequest = { photoMember = null },
            title = { Text("Фото профиля") },
            text = {
                Text(
                    if (hasPhoto) {
                        "Сменить или убрать фото."
                    } else {
                        "Добавьте фото — его увидят все в семье."
                    },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        photoMember = null
                        requestPhoto(member.id)
                    },
                ) { Text(if (hasPhoto) "Сменить" else "Выбрать фото") }
            },
            dismissButton = {
                Row {
                    if (hasPhoto) {
                        TextButton(
                            onClick = {
                                vm.setMemberAvatar(member.id, null)
                                photoMember = null
                            },
                        ) { Text("Убрать") }
                    }
                    TextButton(onClick = { photoMember = null }) { Text("Отмена") }
                }
            },
        )
    }

    editMember?.let { member ->
        NameInputDialog(
            title = "Имя",
            initial = member.name,
            label = "Как зовут",
            maxLength = MAX_MEMBER_NAME,
            onConfirm = { name -> vm.renameMember(member.id, name) },
            onDismiss = { editMember = null },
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

    when (lockFlow) {
        LockFlow.SETUP -> PinSetupDialog(
            onDismiss = { lockFlow = null },
            onConfirm = { pin ->
                vm.setLockPin(pin)
                lockFlow = null
            },
        )
        LockFlow.CHANGE_VERIFY -> PinVerifyDialog(
            title = "Сменить PIN",
            onDismiss = { lockFlow = null },
            onVerify = { vm.verifyLockPin(it) },
            onSuccess = { lockFlow = LockFlow.CHANGE_NEW },
        )
        LockFlow.CHANGE_NEW -> PinSetupDialog(
            onDismiss = { lockFlow = null },
            onConfirm = { pin ->
                vm.setLockPin(pin)
                lockFlow = null
            },
        )
        LockFlow.DISABLE -> PinVerifyDialog(
            title = "Выключить защиту",
            onDismiss = { lockFlow = null },
            onVerify = { vm.verifyLockPin(it) },
            onSuccess = {
                vm.disableLock()
                lockFlow = null
            },
        )
        null -> Unit
    }

    if (qrOpen) {
        JoinQrDialog(
            state = joinQr,
            onDismiss = {
                qrOpen = false
                vm.clearJoinQr()
            },
        )
    }
}

@Composable
private fun FamilyMemberRow(
    member: MemberEntity,
    canManage: Boolean,
    onEdit: () -> Unit,
    onPhoto: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (canManage) {
            EditableAvatar(member = member, size = 44.dp, onClick = onPhoto)
        } else {
            MemberAvatar(member, size = 44.dp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(member.name, style = MaterialTheme.typography.bodyLarge)
            Text(
                if (member.kind == "adult") "взрослый" else "ребёнок",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (canManage) {
            IconButton(onClick = onEdit) {
                Icon(Icons.Default.Edit, contentDescription = "Переименовать")
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = "Удалить")
            }
        }
    }
}

/** Аватар с маленькой камерой: нажатие меняет фото, отдельная строка кнопок не нужна. */
@Composable
private fun EditableAvatar(member: MemberEntity, size: Dp, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(size)
            .clickable(onClick = onClick),
    ) {
        MemberAvatar(member = member, size = size)
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .size(size / 2.6f)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Default.PhotoCamera,
                contentDescription = "Сменить фото",
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(size / 4.5f),
            )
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

private fun ThemeMode.label(): String = when (this) {
    ThemeMode.SYSTEM -> "Системная"
    ThemeMode.LIGHT -> "Светлая"
    ThemeMode.DARK -> "Тёмная"
}

private enum class LockFlow { SETUP, CHANGE_VERIFY, CHANGE_NEW, DISABLE }

/** Имя участника: 60 символов хватает с запасом, дальше это уже не имя. */
private const val MAX_MEMBER_NAME = 60
