package ru.ite.family

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.app.KeyguardManager
import androidx.activity.compose.setContent
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.delay
import ru.ite.family.util.isTaskMine
import ru.ite.family.data.local.EventStatus
import ru.ite.family.data.local.eventStatus
import ru.ite.family.ui.FamilyViewModel
import ru.ite.family.ui.components.FamilySnackbarHost
import ru.ite.family.ui.lock.LockScreen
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

class MainActivity : FragmentActivity() {
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private val power by lazy { getSystemService(PowerManager::class.java) }

    /** Приложение вернулось на экран: блокируем, только если телефон блокировали. */
    private val processLifecycle = object : DefaultLifecycleObserver {
        override fun onStart(owner: LifecycleOwner) {
            (application as FamilyApp).container.onForeground()
        }

        /**
         * Экран гас по таймеру (не кнопкой): системный ACTION_SCREEN_OFF иногда
         * до нас не доходит. Если в момент ухода в фон дисплей уже не интерактивен —
         * телефон заблокирован, значит при возврате нужен PIN. Пикер файлов и камера
         * экран не гасят, поэтому их это не задевает.
         */
        override fun onStop(owner: LifecycleOwner) {
            if (!power.isInteractive) (application as FamilyApp).container.onScreenOff()
        }
    }

    /**
     * Возврат именно в эту Activity. На части прошивок после гашения экрана по
     * таймеру приходит только ON_RESUME без ON_START (процесс не уходил в фон),
     * и блокировка пропускалась (инбокс, 05.12.2026).
     */
    private val activityLifecycle = LifecycleEventObserver { _, event ->
        if (event == Lifecycle.Event.ON_RESUME) {
            lastResumeAt = System.currentTimeMillis()
            (application as FamilyApp).container.onForeground()
        }
    }

    /**
     * Экран погас — значит телефон ушёл в блокировку. Выбор файла и камера экран
     * не гасят, поэтому возврат из системного пикера больше не требует PIN.
     */
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                (application as FamilyApp).container.onScreenOff()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        enableEdgeToEdge()
        // Один экземпляр на Activity и именно в onCreate: при нескольких экземплярах
        // колбэк получает только последний, а при пересоздании Activity — никто.
        biometricPrompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), biometricCallback)
        ProcessLifecycleOwner.get().lifecycle.addObserver(processLifecycle)
        lifecycle.addObserver(activityLifecycle)
        ContextCompat.registerReceiver(
            this,
            screenReceiver,
            IntentFilter(Intent.ACTION_SCREEN_OFF),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        setContent {
            val vm: FamilyViewModel = viewModel()
            val themeMode by vm.themeMode.collectAsState()
            FamilyTheme(darkTheme = themeMode.isDark(isSystemInDarkTheme())) {
                val locked by vm.locked.collectAsState()
                val members by vm.members.collectAsState()
                // Навигация живёт вне ветки блокировки: после разблокировки
                // возвращаемся на тот же экран (включая открытую карточку списка).
                val nav = rememberNavController()
                if (locked) {
                    val currentId by vm.currentMemberId.collectAsState()
                    val biometricOn by vm.biometricEnabled.collectAsState()
                    LockScreen(
                        member = members?.firstOrNull { it.id == currentId },
                        biometricAvailable = biometricOn && canUseBiometrics(),
                        attemptsLeft = { vm.lockAttemptsLeft() },
                        blockedUntil = { vm.lockBlockedUntil() },
                        onTryPin = { vm.verifyLockPin(it) },
                        onUnlock = { vm.unlockApp() },
                        onBiometric = { promptBiometric { vm.unlockApp() } },
                    )
                } else when {
                    members == null -> LoadingScreen()
                    members.isNullOrEmpty() -> {
                        val joining by vm.syncing.collectAsState()
                        val peeking by vm.peeking.collectAsState()
                        val joinError by vm.connectError.collectAsState()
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
                    else -> FamilyRoot(vm, nav)
                }
            }
        }
    }

    override fun onDestroy() {
        ProcessLifecycleOwner.get().lifecycle.removeObserver(processLifecycle)
        lifecycle.removeObserver(activityLifecycle)
        runCatching { unregisterReceiver(screenReceiver) }
        super.onDestroy()
    }

    private fun canUseBiometrics(): Boolean =
        BiometricManager.from(this)
            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
            BiometricManager.BIOMETRIC_SUCCESS

    /** Один системный диалог за раз. */
    private var biometricInFlight = false

    /** Колбэк успеха текущего запроса: prompt один на Activity, обработчик меняется. */
    private var biometricOnSuccess: (() -> Unit)? = null

    /** Когда показали диалог и каким был мир в этот момент — для разбора в логах. */
    private var biometricStartedAt = 0L
    private var biometricStartContext = ""

    /** Время последнего ON_RESUME: видно, сколько прошло от возврата до запроса. */
    private var lastResumeAt = System.currentTimeMillis()

    /**
     * Диалог создаётся один раз (в `onCreate`): при нескольких экземплярах колбэк
     * получает только последний, при пересоздании Activity — никто.
     */
    private lateinit var biometricPrompt: BiometricPrompt

    private val biometricCallback = object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
            val done = biometricOnSuccess
            biometricInFlight = false
            biometricOnSuccess = null
            done?.invoke()
        }

        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
            biometricInFlight = false
            biometricOnSuccess = null
            val elapsed = System.currentTimeMillis() - biometricStartedAt
            // 10 — диалог закрыл человек (свайп/назад/кнопка питания), 13 — нажал
            // «Ввести PIN», 5 — систему перехватила другая аутентификация.
            // Повторно не навязываемся: по докам после отмены нужен PIN и кнопка
            // возврата к отпечатку, а повтор сразу после закрытия на части устройств
            // отменяется сам (b/157783075).
            clientLogs.error(
                tag = "biometric",
                message = "BiometricPrompt error $errorCode: $errString",
                context = "$biometricStartContext, elapsed=${elapsed}ms",
            )
        }

        override fun onAuthenticationFailed() {
            // Палец не распознан: системный диалог продолжает жить, это не результат.
        }
    }

    private val clientLogs by lazy { (application as FamilyApp).container.clientLogs }

    private val promptInfo by lazy {
        BiometricPrompt.PromptInfo.Builder()
            // Системный диалог уже показывает имя приложения сверху —
            // не дублируем его в заголовке.
            .setTitle("Вход в приложение")
            .setSubtitle("Отпечаток пальца или PIN")
            .setNegativeButtonText("Ввести PIN")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
            // После распознавания лица не просим ещё раз нажать «Подтвердить»:
            // лишний шаг выглядел как «палец не сработал».
            .setConfirmationRequired(false)
            .build()
    }

    private fun promptBiometric(onSuccess: () -> Unit) {
        if (biometricInFlight) return
        if (!canUseBiometrics()) return
        val keyguard = getSystemService(KeyguardManager::class.java)
        // Пока keyguard не снят, система отменяет диалог. Не ждём в цикле: следующий
        // ON_RESUME перевзведёт запрос (см. LockScreen), а «догоняющий» показ из фона
        // только плодит отмены.
        if (keyguard?.isKeyguardLocked != false) return
        biometricInFlight = true
        biometricOnSuccess = onSuccess
        biometricStartedAt = System.currentTimeMillis()
        // Фокус снимаем здесь, до показа: в колбэке ошибки окно уже без фокуса
        // (он у системного диалога), и значение всегда false.
        biometricStartContext = "focus=${window.decorView.hasWindowFocus()}, " +
            "keyguard=${keyguard?.isKeyguardLocked}, " +
            "interactive=${power.isInteractive}, " +
            "state=${lifecycle.currentState}, " +
            "sinceResume=${System.currentTimeMillis() - lastResumeAt}ms"
        runCatching { biometricPrompt.authenticate(promptInfo) }.onFailure { error ->
            biometricInFlight = false
            biometricOnSuccess = null
            clientLogs.error(
                tag = "biometric",
                message = "Не удалось показать запрос отпечатка",
                throwable = error,
                context = biometricStartContext,
            )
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
private fun FamilyRoot(vm: FamilyViewModel, nav: NavHostController) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHost = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        vm.userMessage.collect { snackbarHost.showSnackbar(it) }
    }

    // Открыли приложение или вернулись в него — сразу тянем изменения,
    // не дожидаясь 15-минутного worker'а. Повторы гасит throttle во ViewModel.
    LaunchedEffect(Unit) { vm.syncOnResume() }
    // Индикатор связи: проверяем сервер, пока приложение открыто.
    LaunchedEffect(Unit) {
        while (true) {
            vm.refreshServerStatus()
            delay(30_000)
        }
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) vm.syncOnResume()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Телефон подключён, а его участника в семье нет (удалили на другом телефоне):
    // без выбора приложение подставило бы первого взрослого.
    val memberPickNeeded by vm.needsMemberPick.collectAsState()
    val familyMembers by vm.members.collectAsState()
    if (memberPickNeeded) {
        ru.ite.family.ui.components.MemberPickDialog(
            adults = familyMembers.orEmpty()
                .filter { it.kind == "adult" && it.deletedAt == null },
            onPick = { vm.bindSelf(it) },
        )
    }

    val backStackEntry by nav.currentBackStackEntryAsState()
    val route = backStackEntry?.destination?.route
    // Перешли в раздел — подтягиваем изменения сразу, а не ждём, пока
    // приложение уйдёт в фон и вернётся. Троттлинг общий с resume.
    LaunchedEffect(route) {
        if (route != null) vm.syncOnScreenOpen(route)
    }
    var pendingCreate by remember { mutableStateOf<String?>(null) }
    val topLevel = setOf(Dest.TODAY, Dest.ACTIVITIES, Dest.TASKS, Dest.SHOPPING, Dest.DOCUMENTS)
    val todayEvents by vm.todayEvents.collectAsState()
    val tasks by vm.tasks.collectAsState()
    val cards by vm.cards.collectAsState()
    val currentMember by vm.currentMember.collectAsState()
    // Бейдж — только точка «есть что показать на странице», без счётчика.
    val activitiesBadge = todayEvents.any { it.event.eventStatus == EventStatus.PLANNED }
    val tasksBadge = tasks.any { item ->
        item.task.status == "open" && isTaskMine(item, currentMember?.id)
    }
    val shoppingBadge = cards.any { it.card.status == "active" }
    val navColors = NavigationBarItemDefaults.colors(
        selectedIconColor = MaterialTheme.colorScheme.primary,
        selectedTextColor = MaterialTheme.colorScheme.primary,
        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Scaffold(
        snackbarHost = { FamilySnackbarHost(snackbarHost) },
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
 * Точка на иконке нижней навигации: раздел непустой. Цифры не показываем —
 * на экране и так видно, сколько элементов. Цвет — тот же синий акцент,
 * красный Material по умолчанию добавил бы третий цвет.
 */
@Composable
private fun NavBadge(show: Boolean, icon: @Composable () -> Unit) {
    if (!show) {
        icon()
        return
    }
    BadgedBox(
        badge = {
            // Крупнее стандартной 6 dp и с ободком цвета фона — иначе точку
            // на иконке почти не видно (инбокс, 04.12.2026).
            Box(
                Modifier
                    .offset(x = 3.dp, y = (-3).dp)
                    .size(11.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape)
                    .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape),
            )
        },
    ) {
        icon()
    }
}
