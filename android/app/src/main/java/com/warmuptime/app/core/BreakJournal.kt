package com.warmuptime.app.core

/** Реакция на напоминание (BreaksLog.response_status). */
enum class BreakResponse(val apiValue: String) {
    ACCEPTED("accepted"),
    IGNORED("ignored"),
    POSTPONED("postponed"),
}

/** Запись журнала разминок для отправки на сервер. */
data class BreakRecord(
    val triggeredAtMillis: Long,
    val workoutId: Int?,
    val response: BreakResponse,
    val actualDurationSec: Int?,
)

/** Напоминание, по которому ещё не известен итог. */
data class PendingBreak(
    val triggeredAtMillis: Long,
    val workoutId: Int?,
    /** Человек встал; ждём, выполнит ли он разминку в приложении, чтобы записать длительность. */
    val acceptedAtMillis: Long? = null,
)

/**
 * Ведёт журнал реакций на напоминания (BreaksLog).
 *
 * Запись формируется один раз, когда итог известен: сервер принимает записи только на создание.
 * «Встаю» или перерыв по шагам после напоминания — accepted; длительность пишется,
 * если в течение [acceptTimeoutMillis] пользователь выполнил комплекс в приложении.
 */
class BreakJournal(private val acceptTimeoutMillis: Long = 15 * 60_000L) {
    var pending: PendingBreak? = null
        private set

    /** Показано напоминание. Предыдущее, оставшееся без ответа, считается проигнорированным. */
    fun onReminder(nowMillis: Long, workoutId: Int?): List<BreakRecord> {
        val closed = closePending(BreakResponse.IGNORED)
        pending = PendingBreak(nowMillis, workoutId)
        return closed
    }

    /** «Через 10 мин» или «Я на встрече». */
    fun onPostponed(): List<BreakRecord> {
        val p = pending ?: return emptyList()
        if (p.acceptedAtMillis != null) return emptyList()
        return closePending(BreakResponse.POSTPONED)
    }

    /** Человек встал после напоминания (кнопкой или по шагам). Без напоминания ничего не пишем. */
    fun onAccepted(nowMillis: Long) {
        val p = pending ?: return
        if (p.acceptedAtMillis == null) pending = p.copy(acceptedAtMillis = nowMillis)
    }

    /** Пользователь выполнил комплекс в приложении. */
    fun onWorkoutFinished(nowMillis: Long, workoutId: Int?, durationSec: Int): List<BreakRecord> {
        val p = pending
        pending = null
        val triggered = p?.triggeredAtMillis ?: (nowMillis - durationSec * 1000L)
        return listOf(BreakRecord(triggered, workoutId ?: p?.workoutId, BreakResponse.ACCEPTED, durationSec))
    }

    /** Сессия сидения оборвалась без перерыва (длинный пропуск данных). */
    fun onSessionLost(): List<BreakRecord> =
        if (pending?.acceptedAtMillis != null) closePending(BreakResponse.ACCEPTED) else closePending(BreakResponse.IGNORED)

    /** Периодическая проверка: закрыть «встал, но разминку не открыл». */
    fun tick(nowMillis: Long): List<BreakRecord> {
        val accepted = pending?.acceptedAtMillis ?: return emptyList()
        return if (nowMillis - accepted >= acceptTimeoutMillis) closePending(BreakResponse.ACCEPTED) else emptyList()
    }

    fun restore(p: PendingBreak?) {
        pending = p
    }

    private fun closePending(response: BreakResponse): List<BreakRecord> {
        val p = pending ?: return emptyList()
        pending = null
        return listOf(BreakRecord(p.triggeredAtMillis, p.workoutId, response, null))
    }
}
