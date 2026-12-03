package ru.ite.family.reminders

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import ru.ite.family.MainActivity
import ru.ite.family.R
import ru.ite.family.data.local.EventEntity
import ru.ite.family.util.toLocalDateTime
import ru.ite.family.util.timeFormatter

object ReminderNotifications {
    const val CHANNEL_ID = "family-reminders"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Напоминания о событиях",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "За сутки до события или в 09:00 для событий на весь день"
        }
        manager.createNotificationChannel(channel)
    }

    fun show(context: Context, event: EventEntity, text: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        ensureChannel(context)
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            context,
            event.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(event.title)
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(event.id.hashCode(), notification)
        }
    }

    fun eventTimeText(event: EventEntity): String =
        if (event.allDay) {
            "Сегодня · весь день"
        } else {
            val moment = event.startsAt.toLocalDateTime()
            "${moment.dayOfMonth} ${moment.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale("ru"))} " +
                "${moment.format(timeFormatter)}"
        }
}
