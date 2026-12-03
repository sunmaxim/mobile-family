package ru.ite.family

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import java.time.LocalDate
import ru.ite.family.ui.FamilyViewModel
import ru.ite.family.ui.activities.ActivitiesScreen
import ru.ite.family.ui.settings.SettingsScreen
import ru.ite.family.ui.setup.SetupScreen
import ru.ite.family.ui.shopping.ShoppingCardScreen
import ru.ite.family.ui.shopping.ShoppingScreen
import ru.ite.family.ui.tasks.TasksScreen
import ru.ite.family.ui.theme.FamilyTheme
import ru.ite.family.ui.theme.isDark
import ru.ite.family.ui.today.TodayScreen

private object Dest {
    const val TODAY = "today"
    const val ACTIVITIES = "activities"
    const val TASKS = "tasks"
    const val SHOPPING = "shopping"
    const val DOCUMENTS = "documents"
    const val SETTINGS = "settings"
    const val CARD = "card/{cardId}"
    fun card(id: String) = "card/$id"
}

class MainActivity : ComponentActivity() {
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        enableEdgeToEdge()
        setContent {
            val vm: FamilyViewModel = viewModel()
            val themeMode by vm.themeMode.collectAsState()
            FamilyTheme(darkTheme = themeMode.isDark(isSystemInDarkTheme())) {
                val members by vm.members.collectAsState()
                when {
                    members == null -> LoadingScreen()
                    members.isNullOrEmpty() -> {
                        val joining by vm.syncing.collectAsState()
                        val peeking by vm.peeking.collectAsState()
                        val joinError by vm.syncMessage.collectAsState()
                        val joinPeek by vm.joinPeek.collectAsState()
                        SetupScreen(
                            onSave = { adults, children -> vm.createFamily(adults, children) },
                            onJoin = { name, url, code, memberId ->
                                vm.joinFamily(name, url, code, memberId)
                            },
                            onPeek = { url, code -> vm.peekFamily(url, code) },
                            onResetPeek = { vm.resetJoinPeek() },
                            joining = joining,
                            peeking = peeking,
                            joinError = joinError,
                            joinPeek = joinPeek,
                        )
                    }
                    else -> FamilyRoot(vm)
                }
            }
        }
    }
}

@Composable
private fun LoadingScreen() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

@Composable
private fun FamilyRoot(vm: FamilyViewModel) {
    val nav = rememberNavController()
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHost = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        vm.userMessage.collect { snackbarHost.showSnackbar(it) }
    }

    // Открыли приложение или вернулись в него — сразу тянем изменения,
    // не дожидаясь 15-минутного worker'а. Повторы гасит throttle во ViewModel.
    LaunchedEffect(Unit) { vm.syncOnResume() }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) vm.syncOnResume()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val backStackEntry by nav.currentBackStackEntryAsState()
    val route = backStackEntry?.destination?.route
    var pendingCreate by remember { mutableStateOf<String?>(null) }
    val topLevel = setOf(Dest.TODAY, Dest.ACTIVITIES, Dest.TASKS, Dest.SHOPPING, Dest.DOCUMENTS)
    val todayEvents by vm.todayEvents.collectAsState()
    val tasks by vm.tasks.collectAsState()
    val cards by vm.cards.collectAsState()
    val today = LocalDate.now()
    val activitiesBadge = todayEvents.count { it.event.status == "planned" }
    val tasksBadge = tasks.count {
        it.task.status == "open" && it.task.dueDateEpochDay == today.toEpochDay()
    }
    val shoppingBadge = cards.count { it.card.status == "active" }
    val navColors = NavigationBarItemDefaults.colors(
        selectedIconColor = MaterialTheme.colorScheme.primary,
        selectedTextColor = MaterialTheme.colorScheme.primary,
        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHost) },
        bottomBar = {
            if (route in topLevel) {
                NavigationBar {
                    NavigationBarItem(
                        selected = route == Dest.TODAY,
                        onClick = { nav.navigateToTop(Dest.TODAY) },
                        icon = { Icon(Icons.Default.Home, contentDescription = null) },
                        label = { Text("Сегодня", maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelSmall) },
                        colors = navColors,
                    )
                    NavigationBarItem(
                        selected = route == Dest.ACTIVITIES,
                        onClick = { nav.navigateToTop(Dest.ACTIVITIES) },
                        icon = {
                            NavBadge(activitiesBadge) {
                                Icon(Icons.Default.Event, contentDescription = null)
                            }
                        },
                        label = { Text("Активности", maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelSmall) },
                        colors = navColors,
                    )
                    NavigationBarItem(
                        selected = route == Dest.TASKS,
                        onClick = { nav.navigateToTop(Dest.TASKS) },
                        icon = {
                            NavBadge(tasksBadge) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null)
                            }
                        },
                        label = { Text("Задачи", maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelSmall) },
                        colors = navColors,
                    )
                    NavigationBarItem(
                        selected = route == Dest.DOCUMENTS,
                        onClick = { nav.navigateToTop(Dest.DOCUMENTS) },
                        icon = { Icon(Icons.Default.Folder, contentDescription = null) },
                        label = { Text("Документы", maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelSmall) },
                        colors = navColors,
                    )
                    NavigationBarItem(
                        selected = route == Dest.SHOPPING,
                        onClick = { nav.navigateToTop(Dest.SHOPPING) },
                        icon = {
                            NavBadge(shoppingBadge) {
                                Icon(Icons.Default.ShoppingCart, contentDescription = null)
                            }
                        },
                        label = { Text("Покупки", maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelSmall) },
                        colors = navColors,
                    )
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = Dest.TODAY,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                // Внешний Scaffold уже учёл статус-бар и нижнюю панель;
                // без этого экраны добавляют системные отступы второй раз.
                .consumeWindowInsets(padding),
        ) {
            composable(Dest.TODAY) {
                TodayScreen(
                    vm = vm,
                    onOpenActivities = { nav.navigateToTop(Dest.ACTIVITIES) },
                    onOpenTasks = { nav.navigateToTop(Dest.TASKS) },
                    onOpenShopping = { nav.navigateToTop(Dest.SHOPPING) },
                    onOpenSettings = { nav.navigate(Dest.SETTINGS) },
                    onCreate = { target ->
                        pendingCreate = target
                        nav.navigateToTop(
                            when (target) {
                                "event" -> Dest.ACTIVITIES
                                "task" -> Dest.TASKS
                                else -> Dest.SHOPPING
                            }
                        )
                    },
                )
            }
            composable(Dest.ACTIVITIES) {
                ActivitiesScreen(
                    vm = vm,
                    startCreate = pendingCreate == "event",
                    onCreateHandled = { pendingCreate = null },
                )
            }
            composable(Dest.TASKS) {
                TasksScreen(
                    vm = vm,
                    startCreate = pendingCreate == "task",
                    onCreateHandled = { pendingCreate = null },
                )
            }
            composable(Dest.DOCUMENTS) {
                ru.ite.family.ui.documents.DocumentsScreen(vm)
            }
            composable(Dest.SHOPPING) {
                ShoppingScreen(
                    vm = vm,
                    onOpenCard = { id -> nav.navigate(Dest.card(id)) },
                    startCreate = pendingCreate == "shopping",
                    onCreateHandled = { pendingCreate = null },
                )
            }
            composable(Dest.SETTINGS) {
                SettingsScreen(vm, onBack = { nav.popBackStack() })
            }
            composable(Dest.CARD) { entry ->
                val cardId = entry.arguments?.getString("cardId").orEmpty()
                ShoppingCardScreen(vm, cardId, onBack = { nav.popBackStack() })
            }
        }
    }

}

private fun androidx.navigation.NavHostController.navigateToTop(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/**
 * Бейдж-счётчик на иконке нижней навигации. Цвет — тот же синий акцент,
 * красный Material по умолчанию добавил бы третий цвет.
 */
@Composable
private fun NavBadge(count: Int, icon: @Composable () -> Unit) {
    if (count <= 0) {
        icon()
        return
    }
    BadgedBox(
        badge = {
            Badge(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Text(if (count > 99) "99+" else count.toString())
            }
        },
    ) {
        icon()
    }
}
