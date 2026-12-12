package ru.ite.family.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Блок «Повтор» для событий и задач: раньше был скопирован в двух экранах
 * (~250 строк) и расходился (в задачах не было «Ежедневно»). Раскладку задаёт
 * вызывающий экран — компонент рисуется одной колонкой внутри `item { }`.
 */
@Composable
fun RepeatPicker(
    repeatType: String,
    onRepeatType: (String) -> Unit,
    weekdays: Set<Int>,
    onWeekdays: (Set<Int>) -> Unit,
    monthlyDay: Int,
    onMonthlyDay: (Int) -> Unit,
    seedWeekday: Int,
    seedMonthDay: Int,
    enabled: Boolean = true,
    includeDaily: Boolean = false,
    hint: String? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Повтор", style = MaterialTheme.typography.labelLarge)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            buildList {
                add("none" to "Нет")
                if (includeDaily) add("daily" to "Ежедневно")
                add("weekly" to "Еженедельно")
                add("monthly" to "Ежемесячно")
            }.forEach { (value, label) ->
                FilterChip(
                    colors = familyFilterChipColors(),
                    selected = repeatType == value,
                    enabled = enabled,
                    onClick = {
                        onRepeatType(value)
                        if (value == "weekly" && weekdays.isEmpty()) {
                            onWeekdays(setOf(seedWeekday))
                        }
                        if (value == "monthly") onMonthlyDay(seedMonthDay)
                    },
                    label = { Text(label) },
                )
            }
        }
        if (hint != null) {
            Text(
                hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (repeatType == "weekly") {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")
                    .forEachIndexed { index, label ->
                        val day = index + 1
                        FilterChip(
                            colors = familyFilterChipColors(),
                            selected = day in weekdays,
                            enabled = enabled,
                            onClick = {
                                onWeekdays(
                                    if (day in weekdays) weekdays - day else weekdays + day,
                                )
                            },
                            label = { Text(label) },
                        )
                    }
            }
        }
        if (repeatType == "monthly") {
            FamilyTextField(
                value = monthlyDay.toString(),
                onValueChange = { value ->
                    val parsed = value.filter { it.isDigit() }.take(2).toIntOrNull()
                    if (parsed != null) onMonthlyDay(parsed.coerceIn(1, 31))
                },
                label = { Text("День месяца") },
                modifier = Modifier.width(160.dp),
                singleLine = true,
                enabled = enabled,
            )
        }
        if (repeatType != "none") {
            Text(
                "Вхождения создаются на 6 месяцев вперёд",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
