package ru.ite.family

import android.content.Context
import ru.ite.family.data.FamilyRepository
import ru.ite.family.data.logs.ClientLogs
import ru.ite.family.data.security.AppLock
import ru.ite.family.data.local.FamilyDatabase
import ru.ite.family.data.sync.FamilyApi
import ru.ite.family.data.sync.SyncManager
import ru.ite.family.data.sync.TokenStore
import ru.ite.family.data.sync.SyncScheduler
import ru.ite.family.ui.theme.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class AppContainer(context: Context) {
    val repository = FamilyRepository(FamilyDatabase.get(context))

    private val tokenStore = TokenStore(context)
    private val appVersion = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull()
    private val api = FamilyApi(
        deviceKey = tokenStore.deviceKey(),
        appVersion = appVersion,
    )
    val clientLogs = ClientLogs(context)
    val syncManager = SyncManager(FamilyDatabase.get(context), api, tokenStore, clientLogs)

    val appLock = AppLock(context)

    /** Доступен ли сервер: null — ещё не проверяли. */
    private val _serverOnline = MutableStateFlow<Boolean?>(null)
    val serverOnline: StateFlow<Boolean?> = _serverOnline

    /** Синк сам знает, ответил ли сервер: не ждём следующей health-проверки. */
    fun setServerOnline(value: Boolean?) {
        _serverOnline.value = value
    }

    suspend fun refreshServerStatus() {
        val state = syncManager.state() ?: return
        if (state.serverUrl.isBlank()) {
            _serverOnline.value = null
            return
        }
        _serverOnline.value = api.health(state.serverUrl)
    }

    private val prefs = context.getSharedPreferences("family_prefs", Context.MODE_PRIVATE)

    /**
     * Заблокировано ли приложение. Холодный старт с включённой защитой — сразу закрыто,
     * чтобы данные не мелькнули до проверки PIN.
     */
    private val _locked = MutableStateFlow(appLock.isEnabled)
    val locked: StateFlow<Boolean> = _locked

    /** Экран гас, пока приложение было в фоне (телефон заблокировали). */
    private var screenLocked = false

    fun unlock() {
        _locked.value = false
    }

    /**
     * Блокируем не по времени в фоне, а по блокировке телефона: выбор файла или
     * камера — это тот же сеанс работы. Если экран гас (или телефон заблокировали),
     * при возврате просим PIN.
     */
    fun onScreenOff() {
        screenLocked = true
    }

    fun onForeground() {
        val lock = shouldLockOnForeground(appLock.isEnabled, _locked.value, screenLocked)
        screenLocked = false
        if (lock) _locked.value = true
    }

    fun lockNow() {
        if (appLock.isEnabled) _locked.value = true
    }

    /** После включения/выключения защиты приложение остаётся открытым до блокировки телефона. */
    fun onProtectionChanged() {
        _locked.value = false
    }

    private val _themeMode = MutableStateFlow(
        ThemeMode.entries.firstOrNull { it.name == prefs.getString(KEY_THEME, null) }
            ?: ThemeMode.SYSTEM,
    )
    val themeMode: StateFlow<ThemeMode> = _themeMode

    init {
        SyncScheduler.schedule(context)
    }

    fun currentMemberId(): String? = prefs.getString("current_member_id", null)

    fun setCurrentMemberId(id: String?) {
        prefs.edit().putString("current_member_id", id).apply()
    }

    /** Участник, к которому надо перепривязать устройство, когда появится связь. */
    fun pendingRebindMemberId(): String? = prefs.getString("pending_rebind_member_id", null)

    fun setPendingRebindMemberId(id: String?) {
        prefs.edit().putString("pending_rebind_member_id", id).apply()
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME, mode.name).apply()
        _themeMode.value = mode
    }

    /** Выбранный вид «Активностей» (Сегодня/Неделя/Месяц) переживает перезапуск. */
    fun activitiesView(): String? = prefs.getString(KEY_ACTIVITIES_VIEW, null)

    fun setActivitiesView(name: String) {
        prefs.edit().putString(KEY_ACTIVITIES_VIEW, name).apply()
    }

    private companion object {
        const val KEY_THEME = "theme_mode"
        const val KEY_ACTIVITIES_VIEW = "activities_view"

    }
}

/**
 * Нужно ли запереть приложение при возврате на экран. Запираем, только если защита
 * включена, приложение ещё открыто и экран гас (телефон блокировали). Уход в пикер
 * файлов или камеру экран не гасит — сеанс работы не прерывается.
 */
internal fun shouldLockOnForeground(
    protectionEnabled: Boolean,
    alreadyLocked: Boolean,
    screenWasOff: Boolean,
): Boolean = protectionEnabled && !alreadyLocked && screenWasOff
