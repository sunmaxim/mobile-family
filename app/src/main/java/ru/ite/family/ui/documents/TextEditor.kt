package ru.ite.family.ui.documents

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import ru.ite.family.ui.FamilyViewModel
import ru.ite.family.ui.components.FamilySnackbarHost
import ru.ite.family.util.documentDisplayName

/**
 * Редактор TXT внутри приложения: загрузка (локально или с сервера), правка,
 * «Сохранить» с выгрузкой в синк. Уход с несохранённым текстом — через вопрос.
 */
@Composable
internal fun TextEditorDialog(
    vm: FamilyViewModel,
    documentId: String,
    onClose: () -> Unit,
) {
    val allDocuments by vm.allDocuments.collectAsState()
    val document = allDocuments.firstOrNull { it.document.id == documentId }?.document
    var text by rememberSaveable(documentId) { mutableStateOf<String?>(null) }
    var original by rememberSaveable(documentId) { mutableStateOf("") }
    var loading by rememberSaveable(documentId) { mutableStateOf(true) }
    var error by rememberSaveable(documentId) { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var confirmClose by remember { mutableStateOf(false) }
    var loadAttempt by remember { mutableIntStateOf(0) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(documentId, loadAttempt) {
        if (text != null) return@LaunchedEffect
        loading = true
        error = null
        vm.loadTextDocument(
            id = documentId,
            onLoaded = { loaded ->
                text = loaded
                original = loaded
                loading = false
            },
            onError = { message ->
                loading = false
                error = message
            },
        )
    }

    val dirty = text != null && text != original

    fun doSave(after: () -> Unit = { }) {
        val value = text ?: return
        if (saving) return
        saving = true
        vm.saveTextDocument(
            id = documentId,
            text = value,
            onSaved = {
                saving = false
                original = value
                scope.launch { snackbarHostState.showSnackbar("Сохранено") }
                after()
            },
            onError = { message ->
                saving = false
                scope.launch { snackbarHostState.showSnackbar(message) }
            },
        )
    }

    fun requestClose() {
        if (saving) return
        if (dirty) confirmClose = true else onClose()
    }

    val title = documentDisplayName(
        document?.name ?: "Текст",
        document?.mime ?: "text/plain",
    )

    Dialog(
        onDismissRequest = { requestClose() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(Modifier.fillMaxSize()) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background,
            ) {
                Scaffold(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .imePadding(),
                    containerColor = MaterialTheme.colorScheme.background,
                    snackbarHost = { FamilySnackbarHost(snackbarHostState) },
                    topBar = {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(onClick = { requestClose() }) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Назад",
                                )
                            }
                            Column(Modifier.weight(1f)) {
                                Text(
                                    title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "TXT" + (document?.let { " · ${formatEditorSize(it.size)}" } ?: ""),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (saving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    strokeWidth = 2.dp,
                                )
                                Spacer(Modifier.size(12.dp))
                            } else {
                                TextButton(
                                    onClick = { doSave() },
                                    enabled = dirty && text != null,
                                ) {
                                    Text("Сохранить")
                                }
                            }
                        }
                    },
                ) { padding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding),
                    ) {
                        when {
                            loading -> CircularProgressIndicator(
                                modifier = Modifier.align(Alignment.Center),
                            )

                            error != null -> Column(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    error.orEmpty(),
                                    style = MaterialTheme.typography.bodyLarge,
                                    textAlign = TextAlign.Center,
                                )
                                Spacer(Modifier.height(12.dp))
                                TextButton(onClick = { loadAttempt += 1 }) {
                                    Text("Повторить")
                                }
                            }

                            else -> OutlinedTextField(
                                value = text.orEmpty(),
                                onValueChange = { text = it },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                enabled = text != null,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    fontFamily = FontFamily.Monospace,
                                ),
                                placeholder = { Text("Текст файла") },
                            )
                        }
                    }
                }
            }

            if (confirmClose) {
                AlertDialog(
                    onDismissRequest = { confirmClose = false },
                    title = { Text("Выйти без сохранения?") },
                    text = { Text("Изменения в файле ещё не сохранены.") },
                    confirmButton = {
                        TextButton(onClick = {
                            confirmClose = false
                            doSave { onClose() }
                        }) { Text("Сохранить") }
                    },
                    dismissButton = {
                        Row {
                            TextButton(onClick = {
                                confirmClose = false
                                onClose()
                            }) { Text("Не сохранять", color = MaterialTheme.colorScheme.error) }
                            TextButton(onClick = { confirmClose = false }) { Text("Отмена") }
                        }
                    },
                )
            }
        }
    }
}

private fun formatEditorSize(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> "%.1f МБ".format(bytes / (1024.0 * 1024.0))
    bytes >= 1024 -> "${bytes / 1024} КБ"
    else -> "$bytes Б"
}
