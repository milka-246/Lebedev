package com.warmuptime.app.data

import android.content.Context
import com.warmuptime.app.core.BreakRecord
import com.warmuptime.app.core.PendingBreak
import com.warmuptime.app.core.SessionRecord
import com.warmuptime.app.net.optIntOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.temporal.ChronoUnit

data class SyncStatus(
    val pendingSessions: Int = 0,
    val pendingBreaks: Int = 0,
    val lastSyncMillis: Long = 0,
    val lastError: String? = null,
    val running: Boolean = false,
    /** Лимит сидения, который сейчас записан на сервере (null — ещё не знаем). */
    val serverLimitMinutes: Int? = null,
    /** На телефоне есть изменения профиля, которые сервер ещё не получил. */
    val profilePending: Boolean = false,
)

/**
 * Офлайн-очередь для сервера и локальный кэш с него.
 * Сессии и журнал разминок копятся здесь, пока нет сети, и уходят пачкой при синхронизации.
 * Сервер не создаёт дублей (UNIQUE по времени начала), поэтому повторная отправка безопасна.
 */
class SyncStore private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("sync", Context.MODE_PRIVATE)
    private val _status = MutableStateFlow(SyncStatus())
    val status: StateFlow<SyncStatus> = _status.asStateFlow()
    private val _workouts = MutableStateFlow(loadWorkouts())
    val workouts: StateFlow<List<Workout>> = _workouts.asStateFlow()

    init {
        refreshCounts()
        _status.value = _status.value.copy(
            lastSyncMillis = prefs.getLong(KEY_LAST_SYNC, 0),
            profilePending = profileChangedAt > 0,
            serverLimitMinutes = prefs.getInt(KEY_SERVER_LIMIT, 0).takeIf { it > 0 },
        )
    }

    // --- Очередь -----------------------------------------------------------------

    @Synchronized
    fun enqueueSession(r: SessionRecord) = append(KEY_SESSIONS, r.toJson())

    @Synchronized
    fun enqueueBreaks(records: List<BreakRecord>) = records.forEach { append(KEY_BREAKS, it.toJson()) }

    @Synchronized
    fun peek(key: String): JSONArray = JSONArray(prefs.getString(key, "[]"))

    /** Убрать из очереди первые [count] элементов, которые сервер уже принял. */
    @Synchronized
    fun drop(key: String, count: Int) {
        val all = peek(key)
        val rest = JSONArray()
        for (i in count until all.length()) rest.put(all.get(i))
        prefs.edit().putString(key, rest.toString()).apply()
        refreshCounts()
    }

    private fun append(key: String, o: JSONObject) {
        val all = peek(key).put(o)
        // Ограничение на случай очень долгого офлайна: старые записи отбрасываются.
        while (all.length() > MAX_QUEUE) all.remove(0)
        prefs.edit().putString(key, all.toString()).apply()
        refreshCounts()
    }

    private fun refreshCounts() {
        _status.value = _status.value.copy(
            pendingSessions = peek(KEY_SESSIONS).length(),
            pendingBreaks = peek(KEY_BREAKS).length(),
        )
    }

    fun setRunning(running: Boolean) {
        _status.value = _status.value.copy(running = running)
    }

    fun markSynced(error: String?) {
        val now = System.currentTimeMillis()
        if (error == null) prefs.edit().putLong(KEY_LAST_SYNC, now).apply()
        _status.value = _status.value.copy(
            lastSyncMillis = if (error == null) now else _status.value.lastSyncMillis,
            lastError = error,
        )
    }

    // --- Профиль ------------------------------------------------------------------

    /**
     * Когда пользователь последний раз менял профиль или лимит на телефоне (0 — изменений нет).
     * При синхронизации сравнивается с updated_at на сервере: побеждает более позднее изменение.
     */
    val profileChangedAt: Long get() = prefs.getLong(KEY_PROFILE_CHANGED_AT, 0)

    @Synchronized
    fun markProfileChanged() {
        prefs.edit().putLong(KEY_PROFILE_CHANGED_AT, System.currentTimeMillis()).apply()
        _status.value = _status.value.copy(profilePending = true)
    }

    /** Снять отметку, только если после [changedAt] профиль не меняли ещё раз (иначе новое изменение потерялось бы). */
    @Synchronized
    fun clearProfileChange(changedAt: Long) {
        if (profileChangedAt != changedAt) return
        prefs.edit().putLong(KEY_PROFILE_CHANGED_AT, 0).apply()
        _status.value = _status.value.copy(profilePending = false)
    }

    fun setServerLimit(minutes: Int) {
        prefs.edit().putInt(KEY_SERVER_LIMIT, minutes).apply()
        _status.value = _status.value.copy(serverLimitMinutes = minutes)
    }

    // --- Комплексы -------------------------------------------------------------------

    fun saveWorkouts(json: JSONArray) {
        prefs.edit().putString(KEY_WORKOUTS, json.toString()).apply()
        _workouts.value = Workout.listFromJson(json)
    }

    private fun loadWorkouts(): List<Workout> =
        runCatching { Workout.listFromJson(JSONArray(prefs.getString(KEY_WORKOUTS, "[]"))) }.getOrDefault(emptyList())

    var reminderRotation: Int
        get() = prefs.getInt(KEY_ROTATION, 0)
        set(value) = prefs.edit().putInt(KEY_ROTATION, value).apply()

    // --- Состояние журнала и сессии (переживает перезапуск сервиса) -------------------

    fun savePendingBreak(p: PendingBreak?) {
        prefs.edit().putString(
            KEY_PENDING_BREAK,
            p?.let {
                JSONObject().put("t", it.triggeredAtMillis).put("w", it.workoutId ?: JSONObject.NULL)
                    .put("a", it.acceptedAtMillis ?: JSONObject.NULL).toString()
            },
        ).apply()
    }

    fun loadPendingBreak(): PendingBreak? = prefs.getString(KEY_PENDING_BREAK, null)?.let {
        runCatching {
            val o = JSONObject(it)
            PendingBreak(o.getLong("t"), o.optIntOrNull("w"), if (o.isNull("a")) null else o.getLong("a"))
        }.getOrNull()
    }

    fun saveSessionState(startMillis: Long?, reminded: Boolean) {
        prefs.edit().putLong(KEY_SESSION_START, startMillis ?: 0).putBoolean(KEY_SESSION_REMINDED, reminded).apply()
    }

    fun loadSessionState(): Pair<Long?, Boolean> {
        val start = prefs.getLong(KEY_SESSION_START, 0)
        return (if (start > 0) start else null) to prefs.getBoolean(KEY_SESSION_REMINDED, false)
    }

    /** Выход из учётной записи: неотправленные данные принадлежат прежнему пользователю. */
    fun clearAll() {
        prefs.edit().clear().apply()
        _workouts.value = emptyList()
        _status.value = SyncStatus()
    }

    companion object {
        const val KEY_SESSIONS = "queue_sessions"
        const val KEY_BREAKS = "queue_breaks"
        private const val KEY_WORKOUTS = "workouts"
        private const val KEY_LAST_SYNC = "last_sync"
        private const val KEY_PROFILE_CHANGED_AT = "profile_changed_at"
        private const val KEY_SERVER_LIMIT = "server_limit"
        private const val KEY_ROTATION = "reminder_rotation"
        private const val KEY_PENDING_BREAK = "pending_break"
        private const val KEY_SESSION_START = "session_start"
        private const val KEY_SESSION_REMINDED = "session_reminded"
        private const val MAX_QUEUE = 2000

        fun iso(millis: Long): String = Instant.ofEpochMilli(millis).truncatedTo(ChronoUnit.SECONDS).toString()

        @Volatile private var instance: SyncStore? = null

        fun get(context: Context): SyncStore =
            instance ?: synchronized(this) {
                instance ?: SyncStore(context.applicationContext).also { instance = it }
            }
    }
}

/** Формат элемента POST /activity-sessions. */
fun SessionRecord.toJson(): JSONObject = JSONObject()
    .put("start_time", SyncStore.iso(startMillis))
    .put("end_time", SyncStore.iso(endMillis))
    .put("sitting_duration_minutes", sittingMinutes)
    .put("steps_count", steps)
    .put("status", status.apiValue)

/** Формат элемента POST /breaks. */
fun BreakRecord.toJson(): JSONObject = JSONObject()
    .put("workout_id", workoutId ?: JSONObject.NULL)
    .put("triggered_at", SyncStore.iso(triggeredAtMillis))
    .put("response_status", response.apiValue)
    .put("actual_duration_sec", actualDurationSec ?: JSONObject.NULL)

fun JSONArray.chunk(from: Int, size: Int): JSONArray {
    val out = JSONArray()
    for (i in from until minOf(length(), from + size)) out.put(get(i))
    return out
}
