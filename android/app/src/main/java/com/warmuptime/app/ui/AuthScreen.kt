package com.warmuptime.app.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.warmuptime.app.data.Account
import com.warmuptime.app.data.AuthStore
import com.warmuptime.app.data.Role
import com.warmuptime.app.data.SettingsStore
import com.warmuptime.app.data.SyncManager
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Вход и регистрация. Без учётной записи приложение не работает: данные привязаны к серверу. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AuthScreen() {
    val context = LocalContext.current
    val auth = AuthStore.get(context)
    val state by auth.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var register by rememberSaveable { mutableStateOf(false) }
    var server by rememberSaveable { mutableStateOf(state.serverUrl) }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var firstName by rememberSaveable { mutableStateOf("") }
    var lastName by rememberSaveable { mutableStateOf("") }
    var role by rememberSaveable { mutableStateOf(Role.USER) }
    var busy by rememberSaveable { mutableStateOf(false) }

    fun submit() {
        busy = true
        auth.setServerUrl(server)
        scope.launch {
            val result = io {
                val body = JSONObject().put("email", email.trim()).put("password", password)
                if (register) {
                    body.put("first_name", firstName.trim()).put("last_name", lastName.trim()).put("role", role.apiValue)
                }
                auth.api().post(if (register) "/auth/register" else "/auth/login", body) as JSONObject
            }
            busy = false
            result.onSuccess { r ->
                val account = Account.fromJson(r.getJSONObject("user"))
                auth.signIn(r.getString("access_token"), account)
                if (account.role == Role.USER && !register) {
                    // Вернувшийся пользователь: профиль уже на сервере, онбординг не нужен.
                    SettingsStore.get(context).update { it.copy(onboardingDone = true) }
                }
                SyncManager.sync(context)
            }.onFailure { Toast.makeText(context, it.message, Toast.LENGTH_LONG).show() }
        }
    }

    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("WarmUp Time", style = MaterialTheme.typography.headlineLarge)
            Text(
                if (register) "Создайте учётную запись" else "Войдите, чтобы сохранять статистику и получать комплексы от тренера",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                email, { email = it }, label = { Text("Email") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                password, { password = it }, label = { Text("Пароль") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
            if (register) {
                OutlinedTextField(firstName, { firstName = it }, label = { Text("Имя") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(lastName, { lastName = it }, label = { Text("Фамилия") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("Я —", style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(Role.USER, Role.COACH, Role.DOCTOR).forEach { r ->
                        FilterChip(selected = role == r, onClick = { role = r }, label = { Text(r.title) })
                    }
                }
            }
            Button(
                onClick = ::submit,
                enabled = !busy && email.isNotBlank() && password.length >= 6,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (busy) "Подключаемся…" else if (register) "Зарегистрироваться" else "Войти") }
            TextButton(onClick = { register = !register }, modifier = Modifier.fillMaxWidth()) {
                Text(if (register) "Уже есть учётная запись? Войти" else "Нет учётной записи? Регистрация")
            }

            SectionCard("Сервер") {
                OutlinedTextField(
                    server, { server = it }, label = { Text("Адрес сервера") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "Эмулятор: http://10.0.2.2:8000. Телефон по USB: выполните «adb reverse tcp:8000 tcp:8000» " +
                        "и укажите http://localhost:8000.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "Демо-учётки (пароль demo123): user@, coach@, doctor@warmup.local",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
