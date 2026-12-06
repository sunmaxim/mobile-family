package ru.ite.family.ui.components

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pool
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.TheaterComedy
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.sp

/** Эмодзи из старых данных превращаем в Material-иконку; новые (например 🐶) рисуем как есть. */
fun categoryImage(emoji: String): ImageVector? = when (emoji.trim()) {
    "🏊" -> Icons.Rounded.Pool
    "🎭" -> Icons.Rounded.TheaterComedy
    "🎨" -> Icons.Rounded.Palette
    else -> null
}

@Composable
fun CategoryIcon(
    emoji: String,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    val vector = categoryImage(emoji)
    when {
        vector != null -> Icon(
            imageVector = vector,
            contentDescription = null,
            tint = tint,
            modifier = modifier,
        )
        emoji.isBlank() -> Icon(
            imageVector = Icons.Rounded.PushPin,
            contentDescription = null,
            tint = tint,
            modifier = modifier,
        )
        // Незнакомая категория (например «Собачки» 🐶) — показываем сам эмодзи:
        // Material-иконки не покрывают новые типы, а подменять их булавкой нельзя.
        else -> BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
            Text(text = emoji, fontSize = (maxWidth.value * 0.85f).sp)
        }
    }
}
