package com.warmuptime.app.net

import com.warmuptime.app.core.BreakJournal
import com.warmuptime.app.core.SessionRecorder
import com.warmuptime.app.core.SensorWindow
import com.warmuptime.app.data.Account
import com.warmuptime.app.data.Role
import com.warmuptime.app.data.Workout
import com.warmuptime.app.data.chooseWorkout
import com.warmuptime.app.data.chunk
import com.warmuptime.app.data.toJson
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/**
 * Сквозная проверка сетевого слоя клиента против живого сервера с демо-данными.
 * Запуск: docker compose up -d, затем
 *   ./gradlew testDebugUnitTest -PwarmupServer=http://localhost:8000
 * Без параметра тест пропускается.
 */
class ServerIntegrationTest {
    private val server = System.getProperty("warmup.server").orEmpty()

    @Before
    fun requireServer() = assumeTrue("сервер не задан", server.isNotBlank())

    private fun login(email: String, password: String = "demo123"): Pair<ApiClient, Account> {
        val r = ApiClient(server, null).post("/auth/login", JSONObject().put("email", email).put("password", password)) as JSONObject
        val account = Account.fromJson(r.getJSONObject("user"))
        return ApiClient(server, r.getString("access_token")) to account
    }

    @Test
    fun fullClientScenario() {
        // Регистрация нового пользователя, как на экране входа.
        val email = "it-${System.currentTimeMillis()}@warmup.local"
        val reg = ApiClient(server, null).post(
            "/auth/register",
            JSONObject().put("email", email).put("password", "secret1").put("first_name", "Тест"),
        ) as JSONObject
        val me = Account.fromJson(reg.getJSONObject("user"))
        assertEquals(Role.USER, me.role)
        val user = ApiClient(server, reg.getString("access_token"))

        // Кэш комплексов и выбор комплекса для напоминания.
        val workouts = Workout.listFromJson(user.getArray("/workouts"))
        assertTrue(workouts.isNotEmpty())
        val offered = chooseWorkout(workouts, rotation = 0)!!

        // Сессия и реакция формируются ядром клиента и уходят пачкой из очереди.
        val recorder = SessionRecorder()
        val journal = BreakJournal()
        val t0 = System.currentTimeMillis() - 3_600_000
        val w = SensorWindow(t0, t0 + 10_000, 50, 9.8f, 0.1f, 0f, 0f, 1f, 50, 0.01f, 4)
        recorder.onWindow(w, 10, 10)
        val reminderAt = t0 + 46 * 60_000L
        journal.onReminder(reminderAt, offered.id)
        recorder.onReminder()
        journal.onAccepted(reminderAt + 30_000)
        val session = recorder.finish(t0 + 47 * 60_000L, 47 * 60, breakTaken = true)!!
        val breaks = journal.onWorkoutFinished(reminderAt + 200_000, offered.id, 140)

        val queue = JSONArray().put(session.toJson())
        assertEquals(1, (user.post("/activity-sessions", queue.chunk(0, 100)) as JSONObject).getInt("created"))
        // Повторная отправка (ответ потерялся) не создаёт дубль.
        assertEquals(1, (user.post("/activity-sessions", queue) as JSONObject).getInt("skipped_duplicates"))
        user.post("/breaks", JSONArray(breaks.map { it.toJson() }))
        val saved = user.getArray("/breaks").objects().single()
        assertEquals("accepted", saved.getString("response_status"))
        assertEquals(140, saved.getInt("actual_duration_sec"))

        // Врач приглашает, пользователь принимает, врач меняет лимит — клиент видит его при синхронизации.
        val (doctor, _) = login("doctor@warmup.local")
        val conn = doctor.post("/connections", JSONObject().put("email", email)) as JSONObject
        user.patch("/connections/${conn.getInt("id")}", JSONObject().put("status", "active"))
        doctor.put("/users/${me.id}/profile", JSONObject().put("max_sitting_limit_minutes", 35))
        assertEquals(35, user.getObject("/users/${me.id}/profile").getInt("max_sitting_limit_minutes"))
        val stats = doctor.getObject("/users/${me.id}/stats?days=1&tz_offset_minutes=180").getJSONArray("days")
        assertEquals(1, stats.length())

        // Тренер без связи данных не видит: клиент получает понятную ошибку 403.
        val (coach, _) = login("coach@warmup.local")
        val e = runCatching { coach.getObject("/users/${me.id}/profile") }.exceptionOrNull() as ApiException
        assertEquals(403, e.code)
        assertTrue(e.message!!.isNotBlank())
    }

    @Test
    fun wrongPasswordGivesReadableError() {
        val e = runCatching { login("user@warmup.local", "wrong-pass") }.exceptionOrNull() as ApiException
        assertEquals(401, e.code)
        assertEquals("Неверный email или пароль", e.message)
    }
}
