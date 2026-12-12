package ru.ite.family.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp

/**
 * Диалог «одно имя + Сохранить»: курсор в поле, клавиатура открыта, старое имя
 * выделено целиком — набрал новое, нажал «Сохранить». Длина ограничена, текст
 * обрезается по [maxLength], при подтверждении обрезается и `trim()`-ится:
 * пустое имя не создать, хвостовые пробелы не уезжают в базу и на сервер.
 */
@Composable
fun NameInputDialog(
    title: String,
    initial: String,
    label: String,
    maxLength: Int,
    confirmText: String = "Сохранить",
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val clamp = { text: String -> text.take(maxLength) }
    var value by remember(initial) {
        val text = clamp(initial)
        mutableStateOf(TextFieldValue(text, TextRange(0, text.length)))
    }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        focus.requestFocus()
        keyboard?.show()
    }
    val labelContent: @Composable (() -> Unit)? = if (label.isBlank()) {
        null
    } else {
        { Text(label) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column {
                FamilyTextField(
                    value = value,
                    onValueChange = { changed ->
                        val text = clamp(changed.text)
                        // Обрезали — курсор ставим в конец, иначе он остаётся за текстом.
                        value = if (text == changed.text) {
                            changed
                        } else {
                            TextFieldValue(text, TextRange(text.length))
                        }
                    },
                    label = labelContent,
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focus),
                )
                CharCounter(value.text, maxLength)
            }
        },
        confirmButton = {
            TextButton(
                enabled = value.text.isNotBlank(),
                onClick = { onConfirm(clamp(value.text.trim())) },
            ) { Text(confirmText) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

/** Сколько символов должно остаться до лимита, чтобы счётчик появился. */
private const val COUNTER_VISIBLE_TAIL = 40

/**
 * Счётчик `len/max` под полем ввода: молчит, пока запас больше
 * [COUNTER_VISIBLE_TAIL], на лимите краснеет.
 */
@Composable
fun CharCounter(text: String, max: Int, modifier: Modifier = Modifier) {
    if (max - text.length > COUNTER_VISIBLE_TAIL) return
    Text(
        text = "${text.length}/$max",
        style = MaterialTheme.typography.labelSmall,
        color = if (text.length >= max) {
            MaterialTheme.colorScheme.error
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        modifier = modifier.padding(start = 12.dp, top = 2.dp),
    )
}
