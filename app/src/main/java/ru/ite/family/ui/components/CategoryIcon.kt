package ru.ite.family.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ConfirmationNumber
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pool
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.TheaterComedy
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/** Эмодзи из старых данных превращаем в Material-иконку; новые категории — PushPin. */
fun categoryImage(emoji: String): ImageVector = when (emoji.trim()) {
    "🏊" -> Icons.Rounded.Pool
    "🎭" -> Icons.Rounded.TheaterComedy
    "🎨" -> Icons.Rounded.Palette
    "🎟️", "🎟" -> Icons.Rounded.ConfirmationNumber
    else -> Icons.Rounded.PushPin
}

@Composable
fun CategoryIcon(
    emoji: String,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Icon(
        imageVector = categoryImage(emoji),
        contentDescription = null,
        tint = tint,
        modifier = modifier,
    )
}
