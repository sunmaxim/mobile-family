package ru.ite.family

import android.content.Context
import ru.ite.family.data.FamilyRepository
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

    private val api = FamilyApi()
    private val tokenStore = TokenStore(context)
    val syncManager = SyncManager(FamilyDatabase.get(context), api, tokenStore)

    private val prefs = context.getSharedPreferences("family_prefs", Context.MODE_PRIVATE)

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
