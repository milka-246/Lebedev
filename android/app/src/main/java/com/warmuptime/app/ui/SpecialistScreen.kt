package com.warmuptime.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.warmuptime.app.data.AuthStore
import com.warmuptime.app.data.Exercise
import com.warmuptime.app.data.Role
import com.warmuptime.app.data.Workout
import com.warmuptime.app.net.objects
import com.warmuptime.app.net.optIntOrNull
import com.warmuptime.app.net.optStringOrNull
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/** Кабинет специалиста: подопечные тренера или пациенты врача. */
@Composable
fun ClientsScreen() {
    val context = LocalContext.current
    val account = AuthStore.get(context).state.collectAsStateWithLifecycle().value.account ?: return
    var openedId by rememberSaveable { mutableStateOf<Int?>(null) }
    val opened = openedId
    if (opened != null) {
        ClientDetail(opened, account.role, onBack = { openedId = null })
        return
    }

    val scope = rememberCoroutineScope()
    var connections by remember { mutableStateOf<List<JSONObject>?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var email by rememberSaveable { mutableStateOf("") }
    val noun = if (account.role == Role.DOCTOR) "пациент" else "подопечный"

    LaunchedEffect(reload) {
        io { AuthStore.get(context).api().getArray("/connections").objects() }
            .onSuccess { connections = it }
            .onFailure { context.toast(it.message); connections = emptyList() }
    }

    fun invite() = scope.launch {
        io { AuthStore.get(context).api().post("/connections", JSONObject().put("email", email.trim())) }
            .onSuccess { email = ""; reload++; context.toast("Запрос отправлен, ждём подтверждения") }
            .onFailure { context.toast(it.message) }
    }

    fun revoke(id: Int) = scope.launch {
        io { AuthStore.get(context).api().patch("/connections/$id", JSONObject().put("status", "revoked")) }
            .onSuccess { reload++ }
            .onFailure { context.toast(it.message) }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(if (account.role == Role.DOCTOR) "Пациенты" else "Подопечные", style = MaterialTheme.typography.headlineMedium)
        SectionCard("Пригласить") {
            OutlinedTextField(
                email, { email = it }, label = { Text("Email пользователя") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth(),
            )
            Button(onClick = { invite() }, enabled = email.contains("@")) { Text("Отправить запрос") }
        }
        val list = connections
        if (list == null) Text("Загрузка…")
        list?.filter { it.getString("status") == "active" }?.let { active ->
            SectionCard("Активные (${active.size})") {
                if (active.isEmpty()) Text("Пока нет. Пользователь должен подтвердить запрос в приложении.")
                active.forEach { c ->
                    val u = c.getJSONObject("user")
                    Row(Modifier.fillMaxWidth().clickable { openedId = u.getInt("id") }.padding(vertical = 6.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(personName(u), style = MaterialTheme.typography.bodyLarge)
                            Text(u.getString("email"), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text("Открыть ›", color = MaterialTheme.colorScheme.primary)
                    }
                    HorizontalDivider()
                }
            }
        }
        list?.filter { it.getString("status") == "pending" }?.takeIf { it.isNotEmpty() }?.let { pending ->
            SectionCard("Ожидают подтверждения") {
                pending.forEach { c ->
                    Row(Modifier.fillMaxWidth()) {
                        Text(personName(c.getJSONObject("user")), Modifier.weight(1f))
                        TextButton(onClick = { revoke(c.getInt("id")) }) { Text("Отменить") }
                    }
                }
            }
        }
        Text(
            "Данные $noun" + "а доступны, пока связь активна. Пользователь может разорвать её в любой момент.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun personName(u: JSONObject) =
    "${u.optString("first_name")} ${u.optString("last_name")}".trim().ifEmpty { u.getString("email") }

@Composable
private fun ClientDetail(userId: Int, role: Role, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var user by remember { mutableStateOf<JSONObject?>(null) }
    var profile by remember { mutableStateOf<JSONObject?>(null) }
    var stats by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var breaks by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var workouts by remember { mutableStateOf<List<Workout>>(emptyList()) }
    var reload by remember { mutableIntStateOf(0) }
    var limit by remember { mutableIntStateOf(30) }

    LaunchedEffect(userId, reload) {
        io {
            val api = AuthStore.get(context).api()
            user = api.getObject("/users/$userId")
            profile = api.getObject("/users/$userId/profile")
            stats = api.getObject("/users/$userId/stats?days=7&tz_offset_minutes=${tzOffsetMinutes()}")
                .getJSONArray("days").objects()
            breaks = api.getArray("/breaks?user_id=$userId").objects().takeLast(10).reversed()
            if (role == Role.COACH) workouts = Workout.listFromJson(api.getArray("/workouts?assigned_to_user_id=$userId"))
        }.onSuccess { profile?.let { limit = it.getInt("max_sitting_limit_minutes") } }
            .onFailure { context.toast(it.message) }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row {
            IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = "Назад") }
            Text(user?.let(::personName) ?: "Загрузка…", style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(top = 6.dp))
        }

        profile?.let { p ->
            SectionCard("Профиль") {
                StatRow("Дата рождения", p.optStringOrNull("birth_date") ?: "—")
                StatRow("Рост / вес", "${p.optStringOrNull("height_cm") ?: "—"} см / ${p.optStringOrNull("weight_kg") ?: "—"} кг")
                StatRow("Лимит сидения", "${p.getInt("max_sitting_limit_minutes")} мин")
                p.optStringOrNull("goals")?.let { Text("Цели: $it", style = MaterialTheme.typography.bodyMedium) }
                p.optStringOrNull("medical_restrictions")?.let {
                    Text("Ограничения: $it", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        if (role == Role.DOCTOR && profile != null) {
            SectionCard("Безопасный лимит сидения") {
                Text("Напоминать после $limit мин непрерывного сидения")
                Slider(
                    value = limit.toFloat(),
                    onValueChange = { limit = (it / 5).roundToInt() * 5 },
                    valueRange = 15f..120f,
                    steps = 20,
                )
                Button(onClick = {
                    scope.launch {
                        io {
                            AuthStore.get(context).api()
                                .put("/users/$userId/profile", JSONObject().put("max_sitting_limit_minutes", limit))
                        }.onSuccess { reload++; context.toast("Лимит изменён, телефон пациента получит его при синхронизации") }
                            .onFailure { context.toast(it.message) }
                    }
                }) { Text("Сохранить лимит") }
            }
        }

        SectionCard("Последние 7 дней") {
            stats.forEach { d ->
                StatRow(
                    d.getString("date").substring(5).split("-").reversed().joinToString("."),
                    "сидение ${d.getInt("sitting_minutes")} мин · макс ${d.getInt("longest_session_minutes")} · " +
                        "разминок ${d.getInt("accepted")}/${d.getInt("reminders")}",
                )
            }
            val totalRem = stats.sumOf { it.getInt("reminders") }
            if (totalRem > 0) {
                val pct = stats.sumOf { it.getInt("accepted") } * 100 / totalRem
                Text("Выполнено разминок по напоминаниям: $pct %", style = MaterialTheme.typography.bodyMedium)
            }
        }

        SectionCard("Журнал разминок") {
            if (breaks.isEmpty()) Text("Записей пока нет.")
            breaks.forEach { b ->
                val status = when (b.getString("response_status")) {
                    "accepted" -> "выполнил" + (b.optIntOrNull("actual_duration_sec")?.let { " за ${it / 60}:%02d".format(it % 60) } ?: "")
                    "postponed" -> "отложил"
                    else -> "проигнорировал"
                }
                StatRow(formatIsoLocal(b.getString("triggered_at")), status)
            }
        }

        if (role == Role.COACH) {
            SectionCard("Назначенные комплексы") {
                if (workouts.isEmpty()) Text("Пока нет персональных комплексов.")
                workouts.forEach { w ->
                    WorkoutRow(w, onDelete = {
                        scope.launch {
                            io { AuthStore.get(context).api().delete("/workouts/${w.id}") }
                                .onSuccess { reload++ }.onFailure { context.toast(it.message) }
                        }
                    })
                }
            }
            WorkoutEditor("Назначить новый комплекс", assignedTo = userId, onSaved = { reload++ })
        }
    }
}

@Composable
fun WorkoutRow(w: Workout, onDelete: () -> Unit) {
    Column {
        Text(w.title, style = MaterialTheme.typography.bodyLarge)
        Text(
            w.exercises.joinToString(" → ") { it.title } + " · ~${(w.totalSec + 30) / 60} мин",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = onDelete) { Text("Удалить") }
    }
}

/** Создание комплекса из справочника: упражнения добавляются по порядку нажатия. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorkoutEditor(title: String, assignedTo: Int?, onSaved: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var exercises by remember { mutableStateOf<List<Exercise>>(emptyList()) }
    var name by rememberSaveable { mutableStateOf("") }
    val picked = remember { mutableStateListOf<Exercise>() }

    LaunchedEffect(Unit) {
        io { AuthStore.get(context).api().getArray("/exercises").objects().map(Exercise::fromJson) }
            .onSuccess { exercises = it }
    }

    SectionCard(title) {
        OutlinedTextField(name, { name = it }, label = { Text("Название") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Text("Состав (нажмите, чтобы убрать):", style = MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (picked.isEmpty()) Text("пусто", color = MaterialTheme.colorScheme.onSurfaceVariant)
            picked.forEachIndexed { i, e ->
                InputChip(selected = true, onClick = { picked.removeAt(i) }, label = { Text("${i + 1}. ${e.title}") })
            }
        }
        Text("Справочник:", style = MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            exercises.forEach { e ->
                AssistChip(onClick = { picked.add(e) }, label = { Text("${e.title} · ${e.durationSec} с · ${e.difficultyTitle}") })
            }
        }
        Text("Итого ~${(picked.sumOf { it.durationSec } + 30) / 60} мин", style = MaterialTheme.typography.bodySmall)
        Button(enabled = name.isNotBlank() && picked.isNotEmpty(), onClick = {
            val body = JSONObject()
                .put("title", name.trim())
                .put("assigned_to_user_id", assignedTo ?: JSONObject.NULL)
                .put("exercise_ids", JSONArray(picked.map { it.id }))
            scope.launch {
                io { AuthStore.get(context).api().post("/workouts", body) }
                    .onSuccess { name = ""; picked.clear(); context.toast("Комплекс сохранён"); onSaved() }
                    .onFailure { context.toast(it.message) }
            }
        }) { Text("Сохранить") }
    }
}

/** Тренер: все свои комплексы, шаблоны для всех подопечных. */
@Composable
fun CoachWorkoutsScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var workouts by remember { mutableStateOf<List<Workout>?>(null) }
    var reload by remember { mutableIntStateOf(0) }

    LaunchedEffect(reload) {
        io { Workout.listFromJson(AuthStore.get(context).api().getArray("/workouts")) }
            .onSuccess { workouts = it }.onFailure { context.toast(it.message); workouts = emptyList() }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Мои комплексы", style = MaterialTheme.typography.headlineMedium)
        val list = workouts
        if (list == null) Text("Загрузка…")
        list?.let { all ->
            SectionCard("Шаблоны для всех подопечных") {
                val templates = all.filter { !it.personal }
                if (templates.isEmpty()) Text("Шаблонов нет.")
                templates.forEach { w ->
                    WorkoutRow(w) {
                        scope.launch {
                            io { AuthStore.get(context).api().delete("/workouts/${w.id}") }
                                .onSuccess { reload++ }.onFailure { context.toast(it.message) }
                        }
                    }
                }
            }
            SectionCard("Персональные") {
                val personal = all.filter { it.personal }
                if (personal.isEmpty()) Text("Назначайте комплексы из карточки подопечного.")
                personal.forEach { w ->
                    Text("${w.title} — подопечный #${w.assignedToUserId}", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        WorkoutEditor("Новый шаблон", assignedTo = null, onSaved = { reload++ })
        OutlinedButton(onClick = { reload++ }) { Text("Обновить") }
    }
}
