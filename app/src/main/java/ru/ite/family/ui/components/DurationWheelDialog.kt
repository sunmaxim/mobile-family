package ru.ite.family.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import android.view.HapticFeedbackConstants

/**
 * Выбор длительности: два колеса «часы / минуты», как в будильнике.
 * Круглый TimePicker для этого не подходит — он про время суток, а не про интервал.
 */
@Composable
fun DurationWheelDialog(
    initialMinutes: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
) {
    val safeInitial = initialMinutes.coerceAtLeast(0)
    var hours by remember { mutableIntStateOf((safeInitial / 60).coerceIn(0, 23)) }
    var minutes by remember { mutableIntStateOf(safeInitial % 60) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Длительность") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "$hours ч %02d мин".format(minutes),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Medium,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    LabelledWheel(
                        label = "часы",
                        values = (0..23).map { it.toString() },
                        initialIndex = hours,
                        onSelected = { hours = it },
                    )
                    LabelledWheel(
                        label = "минуты",
                        values = (0..59).map { "%02d".format(it) },
                        initialIndex = minutes,
                        onSelected = { minutes = it },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(hours * 60 + minutes) }) { Text("Готово") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        },
        shape = RoundedCornerShape(20.dp),
    )
}

@Composable
private fun LabelledWheel(
    label: String,
    values: List<String>,
    initialIndex: Int,
    onSelected: (Int) -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Wheel(
            values = values,
            initialIndex = initialIndex,
            onSelected = onSelected,
            modifier = Modifier.width(88.dp),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Wheel(
    values: List<String>,
    initialIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    itemHeight: Dp = 40.dp,
) {
    val itemHeightPx = with(LocalDensity.current) { itemHeight.toPx() }
    val state = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex)
    val fling = rememberSnapFlingBehavior(lazyListState = state)
    val view = LocalView.current
    val centerIndex by remember {
        derivedStateOf {
            val shift = if (state.firstVisibleItemScrollOffset > itemHeightPx / 2) 1 else 0
            (state.firstVisibleItemIndex + shift).coerceIn(values.indices)
        }
    }
    var lastTicked by remember { mutableIntStateOf(initialIndex) }
    LaunchedEffect(centerIndex) {
        // Лёгкий тик на каждое новое значение под «прицелом» — как в системном будильнике.
        if (centerIndex != lastTicked) {
            // CONTEXT_CLICK — системный лёгкий «тик» (Prebaked TICK). CLOCK_TICK и
            // Compose-овый TextHandleMove на прошивке A069 приходят как
            // ignored_unsupported и не вибрируют вовсе.
            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
            lastTicked = centerIndex
        }
        onSelected(centerIndex)
    }

    LazyColumn(
        modifier = modifier.height(itemHeight * 3),
        state = state,
        flingBehavior = fling,
        contentPadding = PaddingValues(vertical = itemHeight),
    ) {
        itemsIndexed(values) { index, value ->
            val selected = index == centerIndex
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(itemHeight)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (selected) {
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                        } else {
                            Color.Transparent
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = value,
                    style = if (selected) {
                        MaterialTheme.typography.titleLarge
                    } else {
                        MaterialTheme.typography.bodyLarge
                    },
                    fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                    color = if (selected) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                    },
                )
            }
        }
    }
}
