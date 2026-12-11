package ru.ite.family.data.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit
import ru.ite.family.FamilyApp

class SyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as FamilyApp).container
        if (!container.syncManager.isConnected()) return Result.success()
        return runCatching {
            container.syncManager.syncNow()
            ru.ite.family.reminders.ReminderScheduler.refresh(
                applicationContext,
                container.repository.upcomingForReminders(),
            )
            Result.success()
        }.getOrElse { error ->
            // Раньше сбой фонового синка терялся молча: данные устаревали без
            // следов в логах (жалоба 11.12 на отложенную синхронизацию).
            container.clientLogs.error(
                "sync",
                "Фоновый синк не прошёл",
                error,
                "tags=${tags.joinToString(",")}",
            )
            Result.retry()
        }
    }
}

object SyncScheduler {
    private const val PERIODIC = "family-sync-periodic"
    private const val NOW = "family-sync-now"
    private const val TAG_PERIODIC = "sync-periodic"
    private const val TAG_NOW = "sync-now"

    private val network = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(network)
            .addTag(TAG_PERIODIC)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun requestNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(network)
            .addTag(TAG_NOW)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, request)
    }
}
