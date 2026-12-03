package ru.ite.family.ui.lock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** Задание PIN: ввод и повтор. Вызывается из блока «Защита» в настройках. */
@Composable
fun PinSetupDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var first by remember { mutableStateOf<String?>(null) }
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    fun append(digit: String) {
        if (pin.length >= 4) return
        error = null
        pin += digit
        if (pin.length == 4) {
            val repeat = first
            if (repeat == null) {
                first = pin
                pin = ""
            } else if (repeat == pin) {
                onConfirm(pin)
            } else {
                error = "PIN не совпадает, начните заново"
                first = null
                pin = ""
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (first == null) "PIN для защиты" else "Повторите PIN") },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 4.dp),
            ) {
                Text(
                    text = "4 цифры, только на этом телефоне",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "• ".repeat(pin.length).trim().ifEmpty { "· · · ·" },
                    style = MaterialTheme.typography.headlineSmall,
                )
                Text(
                    text = error.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.height(18.dp),
                )
                PinPad(
                    enabled = true,
                    onDigit = { append(it) },
                    onBackspace = { pin = pin.dropLast(1) },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        },
    )
}

/** Проверка текущего PIN — для смены PIN и выключения защиты. */
@Composable
fun PinVerifyDialog(
    title: String,
    onDismiss: () -> Unit,
    onVerify: (String) -> Boolean,
    onSuccess: () -> Unit,
) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    fun append(digit: String) {
        if (pin.length >= 4) return
        error = null
        pin += digit
        if (pin.length == 4) {
            if (onVerify(pin)) {
                onSuccess()
            } else {
                error = "Неверный PIN"
                pin = ""
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 4.dp),
            ) {
                Text(
                    text = "Введите текущий PIN",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "• ".repeat(pin.length).trim().ifEmpty { "· · · ·" },
                    style = MaterialTheme.typography.headlineSmall,
                )
                Text(
                    text = error.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.height(18.dp),
                )
                PinPad(
                    enabled = true,
                    onDigit = { append(it) },
                    onBackspace = { pin = pin.dropLast(1) },
                )
                Spacer(Modifier.height(2.dp))
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        },
    )
}
