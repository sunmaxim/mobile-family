package ru.ite.family

import android.content.Context
import ru.ite.family.data.FamilyRepository
import ru.ite.family.data.local.FamilyDatabase
import ru.ite.family.data.sync.FamilyApi
import ru.ite.family.data.sync.SyncManager
import ru.ite.family.data.sync.TokenStore
import ru.ite.family.data.sync.SyncScheduler

class AppContainer(context: Context) {
    val repository = FamilyRepository(FamilyDatabase.get(context))

    private val api = FamilyApi()
    private val tokenStore = TokenStore(context)
    val syncManager = SyncManager(FamilyDatabase.get(context), api, tokenStore)

    private val prefs = context.getSharedPreferences("family_prefs", Context.MODE_PRIVATE)

    init {
        SyncScheduler.schedule(context)
    }

    fun currentMemberId(): String? = prefs.getString("current_member_id", null)

    fun setCurrentMemberId(id: String?) {
        prefs.edit().putString("current_member_id", id).apply()
    }
}
