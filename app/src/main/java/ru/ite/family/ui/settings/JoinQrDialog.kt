package ru.ite.family.ui.settings

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import ru.ite.family.ui.JoinQrState

/**
 * QR для подключения нового телефона, нарисованный внутри приложения — без перехода
 * на сайт сервера. Ссылку `family://join` отдаёт сервер подключённому устройству.
 */
@Composable
fun JoinQrDialog(state: JoinQrState, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Подключение телефона") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val link = state.link
                when {
                    link != null -> {
                        // Белая подложка обязательна и в тёмной теме: на тёмном QR не читается.
                        Surface(
                            color = Color.White,
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            val bitmap = remember(link.link) { qrBitmap(link.link) }
                            Image(
                                bitmap = bitmap,
                                contentDescription = "QR для подключения телефона",
                                modifier = Modifier.padding(12.dp).size(240.dp),
                            )
                        }
                        Spacer(Modifier.height(16.dp))
                        Text(
                            "На новом телефоне: «Семья» → «Подключить сервер» → " +
                                "«Сканировать QR».",
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                        )
                        if (link.server.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                link.server,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    state.error != null -> Text(
                        "${state.error}. QR можно показать на странице сервера.",
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                    )
                    else -> CircularProgressIndicator()
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } },
    )
}

/** Чёрно-белый QR без сглаживания: так его надёжнее читает камера. */
private fun qrBitmap(text: String): androidx.compose.ui.graphics.ImageBitmap {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 720, 720)
    val pixels = IntArray(matrix.width * matrix.height)
    for (y in 0 until matrix.height) {
        val offset = y * matrix.width
        for (x in 0 until matrix.width) {
            pixels[offset + x] = if (matrix[x, y]) {
                android.graphics.Color.BLACK
            } else {
                android.graphics.Color.WHITE
            }
        }
    }
    return Bitmap.createBitmap(
        pixels,
        matrix.width,
        matrix.height,
        Bitmap.Config.ARGB_8888,
    ).asImageBitmap()
}
