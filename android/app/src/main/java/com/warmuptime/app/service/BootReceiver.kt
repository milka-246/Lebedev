package com.warmuptime.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.warmuptime.app.data.SettingsStore

/** После перезагрузки или обновления приложения возобновляет отслеживание, если оно было включено. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (!SettingsStore.get(context).settings.value.monitoringEnabled) return
        try {
            MonitorService.start(context)
        } catch (e: Exception) {
            Log.w("BootReceiver", "Не удалось возобновить отслеживание", e)
        }
    }
}
