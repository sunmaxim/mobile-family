package ru.ite.family

import android.app.Application

class FamilyApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        ru.ite.family.reminders.ReminderNotifications.ensureChannel(this)
    }
}
