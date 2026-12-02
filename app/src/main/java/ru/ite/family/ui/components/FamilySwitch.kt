package ru.ite.family.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Переключатель в стиле приложения.
 *
 * Стандартный M3 красит бегунок в выключенном состоянии в `outline`, а дорожку —
 * в `surfaceContainerHighest`; в нашей палитре это два почти одинаковых светлых
 * цвета, и тогл читается как пятно. Здесь бегунок контрастный, дорожка — muted.
 */
@Composable
fun FamilySwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedThumbColor = colors.onPrimary,
            checkedTrackColor = colors.primary,
            checkedBorderColor = colors.primary,
            checkedIconColor = colors.primary,
            uncheckedThumbColor = colors.onSurfaceVariant,
            uncheckedTrackColor = colors.surfaceContainerHigh,
            uncheckedBorderColor = colors.outline,
            disabledUncheckedThumbColor = colors.onSurfaceVariant.copy(alpha = 0.38f),
            disabledUncheckedTrackColor = colors.surfaceContainerHigh.copy(alpha = 0.38f),
            disabledUncheckedBorderColor = colors.outline.copy(alpha = 0.38f),
        ),
    )
}
