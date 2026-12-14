package com.warmuptime.app.data

import android.content.Context
import android.util.Log
import com.warmuptime.app.net.ApiClient
import com.warmuptime.app.net.ApiException
import com.warmuptime.app.net.optDoubleOrNull
import com.warmuptime.app.net.optStringOrNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate

/**
 * Синхронизация клиента с сервером (ВВ-3): отправка очереди, профиль, справочник комплексов.
 * Вызывается сервисом раз в несколько минут и экранами при открытии. Детекция и напоминания
 * от неё не зависят: без сети приложение продолжает работать, данные ждут в очереди.
 */
object SyncManager {
    private const val TAG = "SyncManager"
    private const val BATCH = 100
    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pending: Job? = null

    /**
     * Синхронизировать вскоре после изменения на телефоне (например, лимита в настройках).
     * Задержка склеивает серию изменений ползунка в один запрос.
     */
    fun requestSync(context: Context, delayMillis: Long = 1_500) {
        val app = context.applicationContext
        synchronized(this) {
            pending?.cancel()
            pending = scope.launch {
                delay(delayMillis)
                sync(app)
            }
        }
    }

    suspend fun sync(context: Context): Boolean = withContext(Dispatchers.IO) {
        val auth = AuthStore.get(context)
        val account = auth.state.value.account ?: return@withContext false
        if (account.role != Role.USER) return@withContext true
        // Если синхронизация уже идёт, ждём её: изменение, сделанное во время неё, тоже должно уйти.
        mutex.withLock {
            val store = SyncStore.get(context)
            store.setRunning(true)
            val error = try {
                val api = auth.api()
                push(api, store, SyncStore.KEY_SESSIONS, "/activity-sessions")
                push(api, store, SyncStore.KEY_BREAKS, "/breaks")
                syncProfile(api, context, account.id)
                store.saveWorkouts(api.getArray("/workouts"))
                null
            } catch (e: ApiException) {
                if (e.code == 401) signOut(context)
                Log.w(TAG, "Синхронизация не удалась: ${e.message}")
                e.message
            } catch (e: Exception) {
                Log.e(TAG, "Синхронизация не удалась", e)
                e.message ?: e.javaClass.simpleName
            } finally {
                store.setRunning(false)
            }
            store.markSynced(error)
            error == null
        }
    }

    private fun push(api: ApiClient, store: SyncStore, key: String, path: String) {
        while (true) {
            val batch = store.peek(key).chunk(0, BATCH)
            if (batch.length() == 0) return
            api.post(path, batch)
            store.drop(key, batch.length())
        }
    }

    private fun syncProfile(api: ApiClient, context: Context, userId: Int) {
        val settingsStore = SettingsStore.get(context)
        val sync = SyncStore.get(context)
        val path = "/users/$userId/profile"
        val server = api.getObject(path)
        val serverUpdated = runCatching { Instant.parse(server.getString("updated_at")).toEpochMilli() }.getOrDefault(0)
        val changedAt = sync.profileChangedAt
        // Побеждает более позднее изменение: правка на телефоне или, например, лимит, который позже выставил врач.
        if (changedAt > 0 && changedAt >= serverUpdated) {
            val s = settingsStore.settings.value
            val body = JSONObject()
                .put("birth_date", s.profile.birthDate?.toString() ?: JSONObject.NULL)
                .put("weight_kg", s.profile.weightKg ?: JSONObject.NULL)
                .put("height_cm", s.profile.heightCm ?: JSONObject.NULL)
                .put("goals", s.profile.goals ?: JSONObject.NULL)
                .put("medical_restrictions", s.profile.medicalRestrictions ?: JSONObject.NULL)
                .put("max_sitting_limit_minutes", s.reminder.sitLimitMinutes.coerceIn(10, 240))
            val saved = api.put(path, body) as JSONObject
            sync.clearProfileChange(changedAt)
            sync.setServerLimit(saved.getInt("max_sitting_limit_minutes"))
            return
        }
        if (changedAt > 0) sync.clearProfileChange(changedAt)  // на сервере изменение новее
        val p = server
        settingsStore.update {
            it.copy(
                profile = it.profile.copy(
                    birthDate = p.optStringOrNull("birth_date")?.let(LocalDate::parse) ?: it.profile.birthDate,
                    weightKg = p.optDoubleOrNull("weight_kg"),
                    heightCm = p.optDoubleOrNull("height_cm"),
                    goals = p.optStringOrNull("goals"),
                    medicalRestrictions = p.optStringOrNull("medical_restrictions"),
                ),
                reminder = it.reminder.copy(sitLimitMinutes = p.getInt("max_sitting_limit_minutes")),
            )
        }
        sync.setServerLimit(p.getInt("max_sitting_limit_minutes"))
    }

    /** Выход: остановить отслеживание и забыть данные прежнего пользователя на телефоне. */
    fun signOut(context: Context) {
        AuthStore.get(context).signOut()
        SyncStore.get(context).clearAll()
        SettingsStore.get(context).update { AppSettings() }
        StatsStore.get(context).clearAll()
    }
}
