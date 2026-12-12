package ru.ite.family.ui.components

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Строка со свайпом влево/вправо. Действие срабатывает только по расстоянию:
 * быстрый «щипок» на пару пикселей ничего не делает, а медленный сдвиг за порог —
 * срабатывает. Стандартный `SwipeToDismissBox` так не умеет: он отпускает по
 * скорости (125 dp/с) и требует половину ширины по расстоянию — отсюда «лёгкий
 * сдвиг срабатывает, а длинный медленный нет».
 *
 * Порог — [SwipeThreshold]; после действия строка плавно возвращается на место,
 * потому что обычно действие меняет статус, а не удаляет строку.
 */
private val SwipeThreshold = 96.dp
private val SwipeMax = 144.dp

@Composable
internal fun SwipeActionRow(
    swipeLeftLabel: String,
    swipeLeftIcon: ImageVector,
    swipeLeftColor: Color,
    swipeRightLabel: String,
    swipeRightIcon: ImageVector,
    swipeRightColor: Color,
    onSwipeLeft: () -> Unit,
    onSwipeRight: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val thresholdPx = with(density) { SwipeThreshold.toPx() }
    val maxPx = with(density) { SwipeMax.toPx() }

    var dragX by remember { mutableFloatStateOf(0f) }
    // -1 — уже за порогом влево, +1 — вправо, 0 — нет. Нужен, чтобы вибро
    // срабатывало один раз за жест, а не на каждом событии перетаскивания.
    var armed by remember { mutableIntStateOf(0) }
    val currentLeft by rememberUpdatedState(onSwipeLeft)
    val currentRight by rememberUpdatedState(onSwipeRight)
    // Анимация возврата — отдельная задача: новый жест её отменяет, иначе
    // анимация и палец пишут в dragX одновременно и строка дёргается.
    var settleJob by remember { mutableStateOf<Job?>(null) }

    fun settleBack() {
        settleJob?.cancel()
        val from = dragX
        armed = 0
        settleJob = scope.launch {
            animate(from, 0f, animationSpec = tween(durationMillis = 180)) { value, _ ->
                dragX = value
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = {
                        settleJob?.cancel()
                        armed = 0
                    },
                    onDragEnd = {
                        val dx = dragX
                        settleBack()
                        when {
                            dx <= -thresholdPx -> currentLeft()
                            dx >= thresholdPx -> currentRight()
                        }
                    },
                    onDragCancel = { settleBack() },
                    onHorizontalDrag = { change, amount ->
                        change.consume()
                        dragX = (dragX + amount).coerceIn(-maxPx, maxPx)
                        val nowArmed = when {
                            dragX <= -thresholdPx -> -1
                            dragX >= thresholdPx -> 1
                            else -> 0
                        }
                        if (nowArmed != 0 && nowArmed != armed) {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                        armed = nowArmed
                    },
                )
            },
    ) {
        val swipingLeft = dragX < 0f
        val color = if (swipingLeft) swipeLeftColor else swipeRightColor
        val progress = (abs(dragX) / thresholdPx).coerceIn(0f, 1f)

        // Подложка видна только во время жеста: в покое строка остаётся чистой.
        // matchParentSize — ровно высота плитки (в LazyColumn высота не ограничена,
        // fillMaxSize здесь схлопнулся бы до высоты текста).
        Row(
            modifier = Modifier
                .matchParentSize()
                .clip(RoundedCornerShape(14.dp))
                .background(color.copy(alpha = 0.16f * progress))
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (swipingLeft) Arrangement.End else Arrangement.Start,
        ) {
            val alpha = (0.35f + 0.65f * progress).coerceIn(0f, 1f)
            if (swipingLeft) {
                Text(
                    swipeLeftLabel,
                    color = color.copy(alpha = alpha),
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.width(8.dp))
                Icon(swipeLeftIcon, contentDescription = null, tint = color.copy(alpha = alpha))
            } else {
                Icon(swipeRightIcon, contentDescription = null, tint = color.copy(alpha = alpha))
                Spacer(Modifier.width(8.dp))
                Text(
                    swipeRightLabel,
                    color = color.copy(alpha = alpha),
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        // Содержимое сдвигается за пальцем и возвращается на место само.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(dragX.roundToInt(), 0) }
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.background),
        ) {
            content()
        }
    }
}
