package com.warmuptime.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.warmuptime.app.data.AuthStore
import com.warmuptime.app.data.Role
import com.warmuptime.app.data.SyncManager
import com.warmuptime.app.data.SyncStore
import com.warmuptime.app.net.objects
import com.warmuptime.app.service.MonitorService
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Отдельная вкладка «Аккаунт» для тренера, врача и администратора. */
@Composable
fun AccountScreen() {
    val account = AuthStore.get(LocalContext.current).state.collectAsStateWithLifecycle().value.account
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Аккаунт", style = MaterialTheme.typography.headlineMedium)
        if (account?.role == Role.ADMIN) {
            SectionCard("Администрирование") {
                Text(
                    "Справочник упражнений, системные комплексы, учётные записи и связи ведутся " +
                        "в веб-панели: откройте адрес сервера /admin/ в браузере.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        AccountCard()
    }
}

@Composable
fun AccountCard() {
    val context = LocalContext.current
    val auth by AuthStore.get(context).state.collectAsStateWithLifecycle()
    val status by SyncStore.get(context).status.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var confirmLogout by remember { mutableStateOf(false) }
    val account = auth.account ?: return

    SectionCard("Учётная запись") {
        StatRow("Имя", account.displayName)
        StatRow("Email", account.email)
        StatRow("Роль", account.role.title)
        StatRow("Сервер", auth.serverUrl)
        if (account.role == Role.USER) {
            HorizontalDivider()
            StatRow("Синхронизация", if (status.running) "идёт…" else formatMillisLocal(status.lastSyncMillis))
            StatRow("Ждут отправки", "сессий ${status.pendingSessions}, реакций ${status.pendingBreaks}")
            status.lastError?.let {
                Text("Ошибка: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (account.role == Role.USER) {
                OutlinedButton(onClick = {
                    scope.launch { if (SyncManager.sync(context)) context.toast("Синхронизировано") }
                }) { Text("Синхронизировать") }
            }
            TextButton(onClick = { confirmLogout = true }) { Text("Выйти") }
        }
    }

    if (confirmLogout) {
        val pending = status.pendingSessions + status.pendingBreaks
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text("Выйти из учётной записи?") },
            text = {
                Text(
                    "Отслеживание остановится, локальная статистика будет удалена с телефона." +
                        if (pending > 0) " $pending неотправленных записей будут потеряны." else "",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    MonitorService.stop(context)
                    SyncManager.signOut(context)
                    confirmLogout = false
                }) { Text("Выйти") }
            },
            dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text("Отмена") } },
        )
    }
}

/** Пользователь: список тренеров и врачей, подтверждение и отклонение запросов. */
@Composable
fun ConnectionsCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<JSONObject>?>(null) }
    var reload by remember { mutableIntStateOf(0) }

    LaunchedEffect(reload) {
        io { AuthStore.get(context).api().getArray("/connections").objects() }
            .onSuccess { items = it }
            .onFailure { items = emptyList() }
    }

    fun setStatus(id: Int, status: String) = scope.launch {
        io { AuthStore.get(context).api().patch("/connections/$id", JSONObject().put("status", status)) }
            .onSuccess { reload++; SyncManager.sync(context) }
            .onFailure { context.toast(it.message) }
    }

    SectionCard("Мои специалисты") {
        val list = items?.filter { it.getString("status") != "revoked" }
        when {
            list == null -> Text("Загрузка…")
            list.isEmpty() -> Text(
                "Пока никого. Тренер или врач может пригласить вас по email, запрос появится здесь.",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        list?.forEach { c ->
            val s = c.getJSONObject("specialist")
            val role = Role.parse(s.getString("role")).title
            val name = "${s.optString("first_name")} ${s.optString("last_name")}".trim().ifEmpty { s.getString("email") }
            Text("$role: $name", style = MaterialTheme.typography.bodyLarge)
            if (c.getString("status") == "pending") {
                Text(
                    "Хочет видеть вашу статистику сидения и разминок" +
                        if (s.getString("role") == "doctor") " и сможет менять лимит сидения." else " и назначать комплексы.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { setStatus(c.getInt("id"), "active") }) { Text("Принять") }
                    OutlinedButton(onClick = { setStatus(c.getInt("id"), "revoked") }) { Text("Отклонить") }
                }
            } else {
                TextButton(onClick = { setStatus(c.getInt("id"), "revoked") }) { Text("Разорвать связь") }
            }
        }
    }
}
