package com.warmuptime.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.warmuptime.app.data.SettingsStore
import com.warmuptime.app.data.SyncManager
import com.warmuptime.app.data.SyncStore
import com.warmuptime.app.data.Sex
import com.warmuptime.app.data.UserProfile
import java.time.Instant
import java.time.LocalDate
import java.time.Period
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

// Совпадает с лимитом по умолчанию в Концепции и на сервере (UserProfiles.max_sitting_limit_minutes).
const val RECOMMENDED_SIT_LIMIT_MINUTES = 30
private val LIMIT_PRESETS = listOf(30, 45, 60, 90)
private val DATE_FORMAT = DateTimeFormatter.ofPattern("dd.MM.yyyy")

/** Первый запуск: сначала профиль (дата рождения и пол), потом лимит непрерывного сидения. */
@Composable
fun OnboardingScreen() {
    val context = LocalContext.current
    val store = SettingsStore.get(context)
    var step by rememberSaveable { mutableIntStateOf(0) }
    var birthDate by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var sex by rememberSaveable { mutableStateOf<Sex?>(null) }
    var limit by rememberSaveable { mutableIntStateOf(RECOMMENDED_SIT_LIMIT_MINUTES) }

    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Шаг ${step + 1} из 2", style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            when (step) {
                0 -> {
                    Text("Расскажите о себе", style = MaterialTheme.typography.headlineMedium)
                    Text("Дата рождения и лимит сохраняются в вашем профиле на сервере, пол — только на телефоне.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    SectionCard("Дата рождения") {
                        BirthDateField(birthDate, onChange = { birthDate = it })
                    }
                    SectionCard("Пол") {
                        SexSelector(sex, onChange = { sex = it })
                    }
                    Button(
                        onClick = { step = 1 },
                        enabled = birthDate != null && sex != null,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Далее") }
                }
                else -> {
                    Text("Лимит непрерывного сидения", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "Через это время без перерыва приложение напомнит встать и размяться. " +
                            "Рекомендуем $RECOMMENDED_SIT_LIMIT_MINUTES минут. Изменить можно в любой момент в настройках.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SectionCard("Напоминать через $limit мин") {
                        SitLimitPicker(limit, onChange = { limit = it })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(onClick = { step = 0 }, modifier = Modifier.weight(1f)) { Text("Назад") }
                        Button(
                            onClick = {
                                store.update {
                                    it.copy(
                                        profile = UserProfile(birthDate, sex),
                                        reminder = it.reminder.copy(sitLimitMinutes = limit),
                                        onboardingDone = true,
                                    )
                                }
                                SyncStore.get(context).markProfileChanged()
                                SyncManager.requestSync(context, delayMillis = 0)
                            },
                            modifier = Modifier.weight(1f),
                        ) { Text("Готово") }
                    }
                }
            }
            Spacer(Modifier.padding(8.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BirthDateField(value: LocalDate?, onChange: (LocalDate) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
        Text(value?.let { "${it.format(DATE_FORMAT)} · ${ageText(it)}" } ?: "Выбрать дату")
    }
    if (!open) return

    val today = LocalDate.now()
    val state = rememberDatePickerState(
        initialSelectedDateMillis = value?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli(),
        initialDisplayedMonthMillis = (value ?: today.minusYears(25))
            .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        yearRange = (today.year - 100)..today.year,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis.toLocalDate() <= today
            override fun isSelectableYear(year: Int) = year <= today.year
        },
    )
    DatePickerDialog(
        onDismissRequest = { open = false },
        confirmButton = {
            TextButton(
                onClick = {
                    state.selectedDateMillis?.let { onChange(it.toLocalDate()) }
                    open = false
                },
                enabled = state.selectedDateMillis != null,
            ) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = { open = false }) { Text("Отмена") } },
    ) {
        DatePicker(state = state, title = null, showModeToggle = true)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SexSelector(value: Sex?, onChange: (Sex) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Sex.entries.forEach { s ->
            FilterChip(selected = value == s, onClick = { onChange(s) }, label = { Text(s.title) })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SitLimitPicker(value: Int, onChange: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LIMIT_PRESETS.forEach { m ->
            FilterChip(
                selected = value == m,
                onClick = { onChange(m) },
                label = { Text(if (m == RECOMMENDED_SIT_LIMIT_MINUTES) "$m мин · рекомендуем" else "$m мин") },
            )
        }
    }
    Text("Или своё время:", style = MaterialTheme.typography.bodyMedium)
    Slider(
        value = value.toFloat(),
        onValueChange = { onChange(it.roundToInt()) },
        valueRange = 15f..120f,
        steps = 20,
    )
}

private fun Long.toLocalDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

private fun ageText(birthDate: LocalDate): String {
    val years = Period.between(birthDate, LocalDate.now()).years
    val word = when {
        years % 100 in 11..14 -> "лет"
        years % 10 == 1 -> "год"
        years % 10 in 2..4 -> "года"
        else -> "лет"
    }
    return "$years $word"
}
