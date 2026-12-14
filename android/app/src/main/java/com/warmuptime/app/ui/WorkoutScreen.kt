package com.warmuptime.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.warmuptime.app.data.AuthStore
import com.warmuptime.app.data.SyncManager
import com.warmuptime.app.data.SyncStore
import com.warmuptime.app.data.Workout
import com.warmuptime.app.service.MonitorService
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Вкладка «Разминка»: доступные комплексы (системные и от тренера) и проигрыватель упражнений. */
@Composable
fun WorkoutScreen() {
    val context = LocalContext.current
    val sync = SyncStore.get(context)
    val workouts by sync.workouts.collectAsStateWithLifecycle()
    var runningId by rememberSaveable { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) { SyncManager.sync(context) }

    val running = workouts.firstOrNull { it.id == runningId }
    if (running != null) {
        WorkoutPlayer(running, onClose = { runningId = null })
        return
    }

    // Комплекс из последнего напоминания, если на него ещё нет ответа.
    val suggestedId = remember(workouts) { sync.loadPendingBreak()?.workoutId }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Разминка", style = MaterialTheme.typography.headlineMedium)
        if (workouts.isEmpty()) {
            Text(
                "Комплексы ещё не загружены. Проверьте подключение к серверу.",
                style = MaterialTheme.typography.bodyMedium,
            )
            OutlinedButton(onClick = { scope.launch { SyncManager.sync(context) } }) { Text("Обновить") }
        }
        val ordered = workouts.sortedWith(compareByDescending<Workout> { it.id == suggestedId }.thenByDescending { it.personal })
        ordered.forEach { w ->
            SectionCard(w.title) {
                Text(
                    "${w.sourceTitle} · ${w.exercises.size} упр. · ~${(w.totalSec + 30) / 60} мин" +
                        if (w.id == suggestedId) " · предложен в напоминании" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (w.id == suggestedId) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    w.exercises.joinToString(" → ") { it.title },
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(onClick = { runningId = w.id }) { Text("Начать") }
            }
        }
        GenerateCard()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GenerateCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var difficulty by rememberSaveable { mutableStateOf("easy") }
    var minutes by rememberSaveable { mutableIntStateOf(2) }
    var busy by remember { mutableStateOf(false) }

    SectionCard("Подобрать персональный комплекс") {
        Text(
            "Система соберёт комплекс из справочника по сложности и длительности.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("easy" to "Лёгкий", "medium" to "Средний", "hard" to "Интенсивный").forEach { (k, t) ->
                FilterChip(selected = difficulty == k, onClick = { difficulty = k }, label = { Text(t) })
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1, 2, 3, 5).forEach { m ->
                FilterChip(selected = minutes == m, onClick = { minutes = m }, label = { Text("$m мин") })
            }
        }
        Button(enabled = !busy, onClick = {
            busy = true
            scope.launch {
                io {
                    AuthStore.get(context).api().post(
                        "/workouts/generate",
                        JSONObject().put("difficulty", difficulty).put("target_duration_sec", minutes * 60),
                    )
                }.onSuccess { SyncManager.sync(context); context.toast("Комплекс добавлен в список") }
                    .onFailure { context.toast(it.message) }
                busy = false
            }
        }) { Text(if (busy) "Подбираем…" else "Подобрать") }
    }
}

@Composable
private fun WorkoutPlayer(workout: Workout, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var index by rememberSaveable { mutableIntStateOf(0) }
    var left by rememberSaveable { mutableIntStateOf(workout.exercises.first().durationSec) }
    val startedAt by rememberSaveable { mutableLongStateOf(System.currentTimeMillis()) }
    var paused by rememberSaveable { mutableStateOf(false) }
    val exercise = workout.exercises[index]
    val last = index == workout.exercises.lastIndex

    fun finish() {
        val duration = ((System.currentTimeMillis() - startedAt) / 1000).toInt()
        MonitorService.workoutDone(context, workout.id, duration)
        scope.launch { SyncManager.sync(context) }
        context.toast("Разминка засчитана: ${duration / 60} мин ${duration % 60} с")
        onClose()
    }

    fun next() {
        if (last) finish() else {
            index++
            left = workout.exercises[index].durationSec
        }
    }

    LaunchedEffect(index, paused) {
        while (!paused && left > 0) {
            delay(1000)
            left--
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(workout.title, style = MaterialTheme.typography.titleLarge)
        Text(
            "Упражнение ${index + 1} из ${workout.exercises.size}",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LinearProgressIndicator(
            progress = { (index + 1f - left.toFloat() / exercise.durationSec) / workout.exercises.size },
            modifier = Modifier.fillMaxWidth(),
        )
        SectionCard(exercise.title) {
            Text(exercise.description, style = MaterialTheme.typography.bodyLarge)
            Text(
                if (left > 0) "%d:%02d".format(left / 60, left % 60) else "Готово!",
                style = MaterialTheme.typography.displayMedium,
                fontWeight = FontWeight.Bold,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = ::next) { Text(if (last) "Завершить" else "Дальше") }
            OutlinedButton(onClick = { paused = !paused }) { Text(if (paused) "Продолжить" else "Пауза") }
        }
        if (workout.exercises.size > index + 1) {
            Text(
                "Далее: " + workout.exercises.drop(index + 1).joinToString(", ") { it.title },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = onClose) { Text("Прервать без записи") }
    }
}
