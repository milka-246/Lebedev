package com.warmuptime.app.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.warmuptime.app.core.ReminderSettings
import com.warmuptime.app.data.AppSettings
import com.warmuptime.app.data.SettingsStore
import com.warmuptime.app.data.SyncManager
import com.warmuptime.app.data.SyncStore
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.input.KeyboardType
import com.warmuptime.app.data.StatsStore
import com.warmuptime.app.data.StudyLogger
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val store = SettingsStore.get(context)
    val settings by store.settings.collectAsStateWithLifecycle()
    val r = settings.reminder
    fun updateReminder(transform: (ReminderSettings) -> ReminderSettings) =
        store.update { it.copy(reminder = transform(it.reminder)) }
    var confirmWipe by remember { mutableStateOf(false) }
    val sync = SyncStore.get(context)
    val scope = rememberCoroutineScope()
    val syncStatus by sync.status.collectAsStateWithLifecycle()
    /** Изменение профиля или лимита сразу уходит на сервер: сервер хранит то же, что стоит на телефоне. */
    fun updateProfile(transform: (AppSettings) -> AppSettings) {
        store.update(transform)
        sync.markProfileChanged()
        SyncManager.requestSync(context)
    }
    // Поля следят за профилем: изменения с сервера появляются, пока пользователь их не правит (D-09).
    var weight by rememberProfileField(settings.profile.weightKg?.toString().orEmpty(), ::sameNumber)
    var height by rememberProfileField(settings.profile.heightCm?.toString().orEmpty(), ::sameNumber)
    var goals by rememberProfileField(settings.profile.goals.orEmpty(), ::sameText)
    var medical by rememberProfileField(settings.profile.medicalRestrictions.orEmpty(), ::sameText)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Настройки", style = MaterialTheme.typography.headlineMedium)

        SectionCard("Профиль") {
            Text("Дата рождения")
            BirthDateField(settings.profile.birthDate) { d ->
                updateProfile { it.copy(profile = it.profile.copy(birthDate = d)) }
            }
            Text("Пол")
            SexSelector(settings.profile.sex) { sex ->
                store.update { it.copy(profile = it.profile.copy(sex = sex)) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    height, { height = it }, label = { Text("Рост, см") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    weight, { weight = it }, label = { Text("Вес, кг") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
            }
            OutlinedTextField(goals, { goals = it }, label = { Text("Цели (видит тренер)") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(
                medical, { medical = it }, label = { Text("Медицинские ограничения (видит врач)") },
                modifier = Modifier.fillMaxWidth(),
            )
            Button(onClick = {
                updateProfile {
                    it.copy(
                        profile = it.profile.copy(
                            weightKg = weight.replace(',', '.').toDoubleOrNull(),
                            heightCm = height.replace(',', '.').toDoubleOrNull(),
                            goals = goals.trim().ifEmpty { null },
                            medicalRestrictions = medical.trim().ifEmpty { null },
                        ),
                    )
                }
                scope.launch { if (SyncManager.sync(context)) context.toast("Профиль сохранён") }
            }) { Text("Сохранить профиль") }
        }

        ConnectionsCard()

        SectionCard("Напоминания") {
            Text("Напомнить после ${r.sitLimitMinutes} мин сидения")
            SitLimitPicker(r.sitLimitMinutes) { m ->
                updateProfile { it.copy(reminder = it.reminder.copy(sitLimitMinutes = m)) }
            }
            val serverLimit = syncStatus.serverLimitMinutes
            Text(
                when {
                    syncStatus.profilePending -> "Отправляем лимит на сервер…"
                    serverLimit == r.sitLimitMinutes -> "Совпадает с сервером: $serverLimit мин"
                    serverLimit != null -> "На сервере пока $serverLimit мин, синхронизируем…"
                    else -> "Лимит синхронизируется с сервером"
                } + ". Его может скорректировать ваш врач.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text("Повтор через ${r.repeatMinutes} мин, затем реже")
            Slider(
                value = r.repeatMinutes.toFloat(),
                onValueChange = { v -> updateReminder { it.copy(repeatMinutes = v.roundToInt()) } },
                valueRange = 5f..30f,
                steps = 4,
            )
            Text("Повторов не больше: ${r.maxRepeats}")
            Slider(
                value = r.maxRepeats.toFloat(),
                onValueChange = { v -> updateReminder { it.copy(maxRepeats = v.roundToInt()) } },
                valueRange = 0f..5f,
                steps = 4,
            )
        }

        SectionCard("Расписание") {
            Text("Дни, когда напоминать")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DayOfWeek.values().forEach { day ->
                    val on = day in r.activeDays
                    FilterChip(
                        selected = on,
                        onClick = {
                            updateReminder { it.copy(activeDays = if (on) it.activeDays - day else it.activeDays + day) }
                        },
                        label = { Text(day.getDisplayName(TextStyle.SHORT, Locale.forLanguageTag("ru"))) },
                    )
                }
            }
            Text("Тихие часы: с ${formatMinuteOfDay(r.quietStartMinute)} до ${formatMinuteOfDay(r.quietEndMinute)}")
            Text("Начало", style = MaterialTheme.typography.bodySmall)
            Slider(
                value = (r.quietStartMinute / 30).toFloat(),
                onValueChange = { v -> updateReminder { it.copy(quietStartMinute = v.roundToInt() * 30) } },
                valueRange = 0f..47f,
                steps = 46,
            )
            Text("Конец", style = MaterialTheme.typography.bodySmall)
            Slider(
                value = (r.quietEndMinute / 30).toFloat(),
                onValueChange = { v -> updateReminder { it.copy(quietEndMinute = v.roundToInt() * 30) } },
                valueRange = 0f..47f,
                steps = 46,
            )
        }

        SectionCard("Когда не беспокоить") {
            SwitchRow("Во время звонка", r.pauseDuringCalls, { on -> updateReminder { it.copy(pauseDuringCalls = on) } })
            SwitchRow(
                "В режиме «Не беспокоить»",
                r.respectDoNotDisturb,
                { on -> updateReminder { it.copy(respectDoNotDisturb = on) } },
            )
        }

        SectionCard("Детекция") {
            SwitchRow(
                "Лежащий телефон = сидение",
                settings.countPhoneOnTableAsSitting,
                { on -> store.update { it.copy(countPhoneOnTableAsSitting = on) } },
                hint = "Если телефон неподвижно лежит на столе, скорее всего, вы сидите рядом",
            )
        }

        SectionCard("Данные") {
            Text(
                "Статистика на этом экране и записи режима исследования хранятся на телефоне. " +
                    "Удаление не затрагивает данные, уже отправленные на сервер.",
                style = MaterialTheme.typography.bodyMedium,
            )
            OutlinedButton(onClick = { confirmWipe = true }) { Text("Удалить данные с телефона") }
        }

        AccountCard()
    }

    if (confirmWipe) {
        AlertDialog(
            onDismissRequest = { confirmWipe = false },
            title = { Text("Удалить все данные?") },
            text = { Text("Статистика и записи режима исследования будут удалены. Настройки сохранятся.") },
            confirmButton = {
                TextButton(onClick = {
                    StatsStore.get(context).clearAll()
                    StudyLogger.get(context).clear()
                    confirmWipe = false
                    Toast.makeText(context, "Данные удалены", Toast.LENGTH_SHORT).show()
                }) { Text("Удалить") }
            },
            dismissButton = { TextButton(onClick = { confirmWipe = false }) { Text("Отмена") } },
        )
    }
}
