package com.warmuptime.app.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.warmuptime.app.core.Posture
import com.warmuptime.app.data.SettingsStore
import com.warmuptime.app.data.StatsStore
import com.warmuptime.app.service.MonitorService
import com.warmuptime.app.service.MonitorState
import java.time.format.DateTimeFormatter
import java.util.Locale

private fun granted(context: Context, permission: String) =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

private fun neededPermissions(context: Context): List<String> = buildList {
    if (Build.VERSION.SDK_INT >= 33 && !granted(context, Manifest.permission.POST_NOTIFICATIONS)) {
        add(Manifest.permission.POST_NOTIFICATIONS)
    }
    if (Build.VERSION.SDK_INT >= 29 && !granted(context, Manifest.permission.ACTIVITY_RECOGNITION)) {
        add(Manifest.permission.ACTIVITY_RECOGNITION)
    }
}

private fun ignoresBatteryOptimizations(context: Context): Boolean =
    (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(context.packageName)

@Composable
fun TodayScreen() {
    val context = LocalContext.current
    val settings by SettingsStore.get(context).settings.collectAsStateWithLifecycle()
    val monitor by MonitorState.state.collectAsStateWithLifecycle()
    val today by StatsStore.get(context).today.collectAsStateWithLifecycle()

    // Перечитываем разрешения при каждом возвращении на экран.
    var resumeTick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        resumeTick++
        StatsStore.get(context).refresh()
    }
    val missing = remember(resumeTick) { neededPermissions(context) }
    val batteryOk = remember(resumeTick) { ignoresBatteryOptimizations(context) }
    val week = remember(resumeTick, today) { StatsStore.get(context).recent(7) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        resumeTick++
        if (settings.monitoringEnabled) MonitorService.restart(context)
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("WarmUp Time", style = MaterialTheme.typography.headlineMedium)

        if (missing.isNotEmpty() || !batteryOk) {
            SectionCard("Нужно для работы") {
                if (missing.isNotEmpty()) {
                    Text(
                        "Уведомления нужны для напоминаний, «Физическая активность» нужна для шагомера: " +
                            "по шагам приложение понимает, что вы встали и прошлись.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(onClick = { permissionLauncher.launch(missing.toTypedArray()) }) {
                        Text("Выдать разрешения")
                    }
                }
                if (!batteryOk) {
                    Text(
                        "Чтобы Android не останавливал отслеживание в фоне, отключите для приложения оптимизацию батареи. " +
                            "На Xiaomi, Huawei, Samsung также разрешите автозапуск и работу в фоне.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    OutlinedButton(onClick = {
                        context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                    }) { Text("Открыть настройки батареи") }
                }
            }
        }

        SectionCard("Сейчас") {
            if (settings.monitoringEnabled) {
                Text(
                    formatDuration(monitor.sittingSeconds),
                    style = MaterialTheme.typography.displayMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "сидите без перерыва · лимит ${settings.reminder.sitLimitMinutes} мин",
                    style = MaterialTheme.typography.bodyMedium,
                )
                val postureText = if (monitor.running) monitor.posture.title else "запускается…"
                Text(
                    "Состояние: $postureText" + if (monitor.posture == Posture.ON_TABLE) " (считается сидением)" else "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (monitor.running && !monitor.hasStepCounter) {
                    Text(
                        "Шагомер недоступен: перерывы определяются только по движению.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { MonitorService.standUp(context) }) { Text("Я встал") }
                    TextButton(onClick = { MonitorService.stop(context) }) { Text("Остановить") }
                }
            } else {
                Text("Отслеживание выключено.", style = MaterialTheme.typography.bodyLarge)
                Button(onClick = {
                    if (missing.isNotEmpty()) permissionLauncher.launch(missing.toTypedArray())
                    MonitorService.start(context)
                }) { Text("Начать отслеживание") }
            }
        }

        SectionCard("Сегодня") {
            StatRow("Всего сидения", formatDuration(today.sittingSeconds))
            StatRow("Самый длинный отрезок", formatDuration(today.longestSittingSeconds))
            StatRow("Перерывов", today.breaks.toString())
            StatRow("Напоминаний", today.reminders.toString())
            StatRow("Отложено", today.snoozes.toString())
        }

        SectionCard("Последние 7 дней") {
            val fmt = DateTimeFormatter.ofPattern("EE, d MMM", Locale.forLanguageTag("ru"))
            week.forEach { d ->
                StatRow(
                    d.date.format(fmt),
                    "${formatDuration(d.sittingSeconds)} · перерывов ${d.breaks}",
                )
            }
        }

        Text(
            "Детекция работает на телефоне и без интернета. На сервер отправляются только итоги " +
                "сессий сидения и реакции на напоминания: их видят тренер и врач, если вы приняли их запрос.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
