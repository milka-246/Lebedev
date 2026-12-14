package com.warmuptime.app.service

import android.Manifest
import android.app.Notification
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
import com.warmuptime.app.R
import com.warmuptime.app.data.Workout
import com.warmuptime.app.ui.MainActivity

object Notifications {
    const val CHANNEL_MONITOR = "monitor"
    const val CHANNEL_REMINDER = "reminder"
    const val ONGOING_ID = 1
    const val REMINDER_ID = 2

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_MONITOR, "Отслеживание", NotificationManager.IMPORTANCE_MIN).apply {
                description = "Постоянное уведомление, пока приложение следит за временем сидения"
                setShowBadge(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_REMINDER, "Напоминания о перерыве", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Напоминание встать и размяться"
            }
        )
    }

    fun ongoing(context: Context, text: String): Notification =
        NotificationCompat.Builder(context, CHANNEL_MONITOR)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("WarmUp Time следит за перерывами")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openApp(context))
            .addAction(0, "Я встал", serviceAction(context, MonitorService.ACTION_STAND_UP, 10))
            .addAction(0, "Остановить", serviceAction(context, MonitorService.ACTION_STOP, 11))
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()

    fun updateOngoing(context: Context, text: String) = notify(context, ONGOING_ID, ongoing(context, text))

    fun showReminder(context: Context, sittingMinutes: Long, repeat: Boolean, workout: Workout? = null) {
        val title = if (repeat) "Всё ещё сидите: $sittingMinutes мин" else "Пора размяться!"
        val suggestion = workout?.let {
            " Предлагаем «${it.title}» (~${(it.totalSec + 30) / 60} мин): нажмите на уведомление, чтобы начать."
        } ?: " Встаньте и пройдитесь пару минут."
        val text = "Вы сидите уже $sittingMinutes мин.$suggestion"
        val n = NotificationCompat.Builder(context, CHANNEL_REMINDER)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(openApp(context, openWorkout = true))
            .addAction(0, "Встаю", serviceAction(context, MonitorService.ACTION_STAND_UP, 20))
            .addAction(0, "Через 10 мин", serviceAction(context, MonitorService.ACTION_SNOOZE, 21))
            .addAction(0, "Я на встрече", serviceAction(context, MonitorService.ACTION_MEETING, 22))
            .build()
        notify(context, REMINDER_ID, n)
    }

    fun cancelReminder(context: Context) = NotificationManagerCompat.from(context).cancel(REMINDER_ID)

    fun canPost(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    private fun notify(context: Context, id: Int, n: Notification) {
        if (!canPost(context)) return
        try {
            NotificationManagerCompat.from(context).notify(id, n)
        } catch (_: SecurityException) {
            // Разрешение отозвали между проверкой и показом.
        }
    }

    private fun openApp(context: Context, openWorkout: Boolean = false): PendingIntent =
        PendingIntent.getActivity(
            context, if (openWorkout) 1 else 0,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(MainActivity.EXTRA_OPEN_WORKOUT, openWorkout),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun serviceAction(context: Context, action: String, requestCode: Int): PendingIntent =
        PendingIntent.getService(
            context, requestCode,
            Intent(context, MonitorService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
}
