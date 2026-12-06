package ru.ite.family.ui.components

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import ru.ite.family.ui.FamilyViewModel

/**
 * Обёртка «потянуть вниз = синхронизация» для списков.
 * Индикатор виден сразу после жеста и крутится, пока идёт sync.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncRefreshBox(
    vm: FamilyViewModel,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val syncing by vm.syncing.collectAsState()
    PullToRefreshBox(
        isRefreshing = syncing,
        onRefresh = { vm.syncNow() },
        modifier = modifier,
        content = content,
    )
}
