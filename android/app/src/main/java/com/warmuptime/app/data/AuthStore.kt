package com.warmuptime.app.data

import android.content.Context
import com.warmuptime.app.net.ApiClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

enum class Role(val title: String) {
    USER("Пользователь"),
    COACH("Тренер"),
    DOCTOR("Врач"),
    ADMIN("Администратор");

    val apiValue: String get() = name.lowercase()

    companion object {
        fun parse(s: String) = entries.firstOrNull { it.apiValue == s } ?: USER
    }
}

data class Account(
    val id: Int,
    val email: String,
    val role: Role,
    val firstName: String,
    val lastName: String,
) {
    val displayName: String get() = "$firstName $lastName".trim().ifEmpty { email }

    companion object {
        fun fromJson(o: JSONObject) = Account(
            id = o.getInt("id"),
            email = o.getString("email"),
            role = Role.parse(o.getString("role")),
            firstName = o.optString("first_name"),
            lastName = o.optString("last_name"),
        )
    }
}

data class AuthState(
    val serverUrl: String = DEFAULT_SERVER_URL,
    val token: String? = null,
    val account: Account? = null,
) {
    val loggedIn: Boolean get() = token != null && account != null
}

/** Эмулятор видит компьютер разработчика по 10.0.2.2. Для телефона: adb reverse tcp:8000 tcp:8000. */
const val DEFAULT_SERVER_URL = "http://10.0.2.2:8000"

/** Адрес сервера, JWT и учётная запись. Токен хранится только в приватных настройках приложения. */
class AuthStore private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("auth", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<AuthState> = _state.asStateFlow()

    fun api(): ApiClient = _state.value.let { ApiClient(it.serverUrl, it.token) }

    fun setServerUrl(url: String) = save(_state.value.copy(serverUrl = url.trim().trimEnd('/')))

    fun signIn(token: String, account: Account) = save(_state.value.copy(token = token, account = account))

    fun updateAccount(account: Account) = save(_state.value.copy(account = account))

    fun signOut() = save(_state.value.copy(token = null, account = null))

    private fun save(s: AuthState) {
        prefs.edit()
            .putString(KEY_URL, s.serverUrl)
            .putString(KEY_TOKEN, s.token)
            .putString(KEY_ACCOUNT, s.account?.let { a ->
                JSONObject()
                    .put("id", a.id).put("email", a.email).put("role", a.role.apiValue)
                    .put("first_name", a.firstName).put("last_name", a.lastName)
                    .toString()
            })
            .apply()
        _state.value = s
    }

    private fun load() = AuthState(
        serverUrl = prefs.getString(KEY_URL, null) ?: DEFAULT_SERVER_URL,
        token = prefs.getString(KEY_TOKEN, null),
        account = prefs.getString(KEY_ACCOUNT, null)?.let { runCatching { Account.fromJson(JSONObject(it)) }.getOrNull() },
    )

    companion object {
        private const val KEY_URL = "server_url"
        private const val KEY_TOKEN = "token"
        private const val KEY_ACCOUNT = "account"

        @Volatile private var instance: AuthStore? = null

        fun get(context: Context): AuthStore =
            instance ?: synchronized(this) {
                instance ?: AuthStore(context.applicationContext).also { instance = it }
            }
    }
}
