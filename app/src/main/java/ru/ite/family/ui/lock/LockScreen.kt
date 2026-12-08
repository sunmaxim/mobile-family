package ru.ite.family.ui.lock

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backspace
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.delay
import ru.ite.family.data.local.MemberEntity
import ru.ite.family.ui.components.MemberAvatar

/**
 * Полноэкранная блокировка: PIN 4 цифры, биометрия и подсказка при 5 неудачных попытках.
 * Показывается вместо основного интерфейса, поэтому данные семьи за ней не видны.
 */
@Composable
fun LockScreen(
    member: MemberEntity?,
    biometricAvailable: Boolean,
    attemptsLeft: () -> Int,
    blockedUntil: () -> Long,
    onTryPin: (String) -> Boolean,
    onUnlock: () -> Unit,
    onBiometric: () -> Unit,
) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var showForgot by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var left by remember { mutableStateOf(attemptsLeft()) }

    val blocked = blockedUntil() > now
    val blockedSeconds = ((blockedUntil() - now) / 1000).coerceAtLeast(0)

    val view = LocalView.current
    val context = LocalContext.current
    // Автозапрос отпечатка перевзводится на каждый выход приложения на передний план.
    // Система закрывает диалог, когда приложение уходит в фон (гашение экрана), а
    // одноразовый LaunchedEffect после возврата уже не запускался — оставался PIN.
    var promptEpoch by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { promptEpoch++ }

    LaunchedEffect(promptEpoch, biometricAvailable) {
        if (!biometricAvailable) return@LaunchedEffect
        // Пока окно без фокуса или телефон ещё под keyguard, диалог отменяется системой
        // (на телефоне это выглядело как «вдруг просит PIN»). Ждём оба условия.
        val keyguard = context.getSystemService(
            android.app.KeyguardManager::class.java,
        )
        val deadline = System.currentTimeMillis() + 6_000
        while (
            (!view.hasWindowFocus() || keyguard?.isKeyguardLocked == true) &&
            System.currentTimeMillis() < deadline
        ) {
            delay(100)
        }
        // keyguard снимается с анимацией: если запросить отпечаток сразу, система
        // может отменить диалог (ERROR_CANCELED), и человек видит PIN.
        delay(350)
        if (view.hasWindowFocus() && keyguard?.isKeyguardLocked != true) onBiometric()
    }
    // Тикер нужен и для обратного отсчёта после 5 неудач, и чтобы снять блокировку
    // ровно по времени, без перезапуска экрана.
    LaunchedEffect(Unit) {
        while (true) {
            delay(500)
            now = System.currentTimeMillis()
        }
    }

    fun submit(value: String) {
        if (onTryPin(value)) {
            onUnlock()
        } else {
            left = attemptsLeft()
            error = if (blockedUntil() > System.currentTimeMillis()) {
                "Слишком много попыток — подождите минуту"
            } else {
                "Неверный PIN. Осталось попыток: $left"
            }
            pin = ""
        }
    }

    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            if (member != null) {
                MemberAvatar(member, size = 96.dp)
            } else {
                Icon(
                    Icons.Default.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(64.dp),
                )
            }
            Spacer(Modifier.height(20.dp))
            Text(
                // Имя приложения уже есть в системном диалоге — здесь только действие.
                text = "Разблокировка",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = when {
                    blocked ->
                        "Попробуйте через ${blockedSeconds / 60}:${(blockedSeconds % 60).toString().padStart(2, '0')}"
                    // После отмены системного диалога человек не должен гадать, куда
                    // делся палец: оба способа названы, кнопка отпечатка рядом с PIN.
                    biometricAvailable -> "Приложите палец или введите PIN"
                    else -> "Введите PIN из 4 цифр"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                repeat(4) { index ->
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(
                                if (index < pin.length) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                            ),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = error.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
                modifier = Modifier.height(20.dp),
            )
            Spacer(Modifier.height(8.dp))

            PinPad(
                enabled = !blocked,
                onDigit = { digit ->
                    if (!blocked) {
                        error = null
                        if (pin.length < 4) {
                            pin += digit
                            if (pin.length == 4) submit(pin)
                        }
                    }
                },
                onBackspace = { pin = pin.dropLast(1); error = null },
                onBiometric = if (biometricAvailable) onBiometric else null,
            )

            Spacer(Modifier.height(16.dp))
            TextButton(onClick = { showForgot = true }) { Text("Забыли PIN?") }
        }
    }

    if (showForgot) {
        AlertDialog(
            onDismissRequest = { showForgot = false },
            title = { Text("Сброс защиты") },
            text = {
                Text(
                    "PIN хранится только на этом телефоне и не передаётся на сервер — " +
                        "восстановить его нельзя. Чтобы сбросить защиту, отвяжите это " +
                        "устройство на странице сервера и подключите телефон заново: " +
                        "данные семьи останутся на сервере.",
                )
            },
            confirmButton = {
                TextButton(onClick = { showForgot = false }) { Text("Понятно") }
            },
        )
    }
}

/** Цифровая клавиатура 3×4; левая нижняя клавиша — биометрия (если включена). */
@Composable
internal fun PinPad(
    enabled: Boolean,
    onDigit: (String) -> Unit,
    onBackspace: () -> Unit,
    modifier: Modifier = Modifier,
    onBiometric: (() -> Unit)? = null,
) {
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
    )
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                row.forEach { digit ->
                    PinKey(text = digit, enabled = enabled) { onDigit(digit) }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Box(Modifier.size(72.dp), contentAlignment = Alignment.Center) {
                if (onBiometric != null) {
                    IconButton(onClick = onBiometric, enabled = enabled) {
                        Icon(
                            Icons.Default.Fingerprint,
                            contentDescription = "Войти по биометрии",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }
            }
            PinKey(text = "0", enabled = enabled) { onDigit("0") }
            Box(Modifier.size(72.dp), contentAlignment = Alignment.Center) {
                IconButton(onClick = onBackspace, enabled = enabled) {
                    Icon(
                        Icons.Default.Backspace,
                        contentDescription = "Стереть",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PinKey(text: String, enabled: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.size(72.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = text,
                fontSize = 26.sp,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                },
            )
        }
    }
}
