package ru.ite.family.ui.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import ru.ite.family.data.local.EventEntity
import ru.ite.family.data.local.ShoppingCardWithItems
import ru.ite.family.data.local.TaskWithAssignees
import ru.ite.family.ui.FamilyViewModel
import ru.ite.family.ui.components.EmptyHint
import ru.ite.family.ui.components.EventRow
import ru.ite.family.ui.components.MemberAvatar
import ru.ite.family.ui.components.SectionHeader
import ru.ite.family.ui.components.TaskRow
import ru.ite.family.ui.sync.ConflictsDialog
import ru.ite.family.util.dayMonthYear
import ru.ite.family.util.weekdayShort

@Composable
fun TodayScreen(
    vm: FamilyViewModel,
    onOpenActivities: () -> Unit,
    onOpenTasks: () -> Unit,
    onOpenShopping: () -> Unit,
    onOpenSettings: () -> Unit,
    onCreate: (String) -> Unit,
) {
    val member by vm.currentMember.collectAsState()
    val events by vm.upcomingEvents.collectAsState()
    val tasks by vm.tasks.collectAsState()
    val cards by vm.cards.collectAsState()
    val categories by vm.categories.collectAsState()
    val conflictCount by vm.conflictCount.collectAsState()
    var showConflicts by remember { mutableStateOf(false) }

    val categoryById = remember(categories) { categories.associateBy { it.id } }
    val today = LocalDate.now()
    val myTasks = tasks.filter { item ->
        item.task.status == "open" &&
            (item.assignees.isEmpty() || item.assignees.any { it.id == member?.id })
    }
    val activeCards = cards.filter { it.card.status == "active" }
    val pendingItems = activeCards.sumOf { card -> card.items.count { !it.checked } }

    Scaffold(
        floatingActionButton = {
            var menu by remember { mutableStateOf(false) }
            Column(horizontalAlignment = Alignment.End) {
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text("Событие") },
                        leadingIcon = { Icon(Icons.Default.Event, contentDescription = null) },
                        onClick = { menu = false; onCreate("event") },
                    )
                    DropdownMenuItem(
                        text = { Text("Задача") },
                        leadingIcon = { Icon(Icons.Default.CheckCircle, contentDescription = null) },
                        onClick = { menu = false; onCreate("task") },
                    )
                    DropdownMenuItem(
                        text = { Text("Покупка") },
                        leadingIcon = { Icon(Icons.Default.ShoppingCart, contentDescription = null) },
                        onClick = { menu = false; onCreate("shopping") },
                    )
                }
                FloatingActionButton(onClick = { menu = true }) {
                    Icon(Icons.Default.Add, contentDescription = "Добавить")
                }
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text(
                            "Сегодня",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "${today.weekdayShort()}, ${today.dayMonthYear()}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onOpenSettings) {
                        if (member != null) {
                            MemberAvatar(member!!, size = 38.dp)
                        } else {
                            Icon(Icons.Default.Person, contentDescription = "Семья")
                        }
                    }
                }
            }

            if (member != null) {
                item {
                    Text(
                        "Привет, ${member!!.name}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (conflictCount > 0) {
                item {
                    Card(
                        onClick = { showConflicts = true },
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                        ),
                    ) {
                        Text(
                            "Конфликты синхронизации: $conflictCount",
                            modifier = Modifier.padding(16.dp),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }

            item {
                Spacer(Modifier.height(4.dp))
                SectionHeader("Ближайшие события", action = "Все") { onOpenActivities() }
            }

            if (events.isEmpty()) {
                item { EmptyHint("Пока ничего не запланировано") }
            } else {
                items(events.take(3), key = { it.event.id }) { item ->
                    EventRow(
                        event = item.event,
                        category = categoryById[item.event.categoryId],
                        participants = item.participants,
                        showDate = true,
                        onClick = onOpenActivities,
                    )
                }
            }

            item {
                Spacer(Modifier.height(4.dp))
                SectionHeader("Мои задачи", action = "Все") { onOpenTasks() }
            }

            if (myTasks.isEmpty()) {
                item { EmptyHint("Задач нет — можно выдохнуть") }
            } else {
                items(myTasks.take(4), key = { it.task.id }) { task ->
                    TaskRow(
                        item = task,
                        onClick = onOpenTasks,
                        onToggle = { vm.setTaskDone(task.task.id, it) },
                    )
                }
            }

            item {
                Spacer(Modifier.height(4.dp))
                SectionHeader("Покупки", action = "Открыть") { onOpenShopping() }
            }

            if (activeCards.isEmpty()) {
                item { EmptyHint("Списков покупок нет") }
            } else {
                item {
                    Card(
                        onClick = onOpenShopping,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        ),
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Text(
                                if (pendingItems == 0) "Всё куплено" else "Купить: $pendingItems",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(8.dp))
                            activeCards.take(3).forEach { card ->
                                ShoppingSummaryRow(card)
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(72.dp)) }
        }
    }

    if (showConflicts) {
        ConflictsDialog(vm, onDismiss = { showConflicts = false })
    }
}

@Composable
private fun ShoppingSummaryRow(card: ShoppingCardWithItems) {
    Text(
        text = card.card.title,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        style = MaterialTheme.typography.bodyMedium,
    )
}
