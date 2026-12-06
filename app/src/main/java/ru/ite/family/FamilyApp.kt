package ru.ite.family

import android.app.Application

class FamilyApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        ru.ite.family.reminders.ReminderNotifications.ensureChannel(this)
        // Краш сохраняем на диск до смерти процесса; уйдёт на сервер при следующем синке.
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { container.clientLogs.crash(thread, throwable) }
            previous?.uncaughtException(thread, throwable)
        }
    }
}
