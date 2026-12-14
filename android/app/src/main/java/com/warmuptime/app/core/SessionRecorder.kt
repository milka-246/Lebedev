package com.warmuptime.app.core

/** Статусы ActivitySessions на сервере (Концепция, табл. 13). */
enum class SessionStatus(val apiValue: String) {
    /** Сессия закончилась до напоминания: человек встал сам. */
    COMPLETED("completed"),
    /** После напоминания человек сделал перерыв. */
    INTERRUPTED_BY_BREAK("interrupted_by_break"),
    /** Напоминания были, но сессия оборвалась без перерыва (телефон выключили, ушёл без телефона). */
    IGNORED("ignored"),
}

/** Сессия непрерывного сидения для отправки на сервер. */
data class SessionRecord(
    val startMillis: Long,
    val endMillis: Long,
    val sittingMinutes: Int,
    val steps: Int,
    val status: SessionStatus,
)

/**
 * Превращает поток окон из [SittingTracker] в агрегированные сессии сидения.
 * На сервер уходят только они, а не сырые данные датчиков.
 */
class SessionRecorder(private val minSessionMinutes: Int = 1) {
    var startMillis: Long? = null
        private set
    var steps: Int = 0
        private set
    var reminded: Boolean = false
        private set

    /** Вызывается после [SittingTracker.onWindow]: [sittingSeconds] — значение счётчика после окна. */
    fun onWindow(w: SensorWindow, countedSeconds: Long, sittingSeconds: Long) {
        if (startMillis == null && countedSeconds > 0) {
            startMillis = w.endMillis - sittingSeconds * 1000
        }
        if (startMillis != null) steps += w.steps
    }

    fun onReminder() {
        reminded = true
    }

    /** Сессия закончилась: [breakTaken] — перерыв (вручную или по шагам), иначе — пропуск данных. */
    fun finish(endMillis: Long, sittingSeconds: Long, breakTaken: Boolean): SessionRecord? {
        val start = startMillis
        val status = when {
            !reminded -> SessionStatus.COMPLETED
            breakTaken -> SessionStatus.INTERRUPTED_BY_BREAK
            else -> SessionStatus.IGNORED
        }
        val minutes = (sittingSeconds / 60).toInt()
        val record = if (start != null && minutes >= minSessionMinutes) {
            SessionRecord(start, maxOf(endMillis, start), minutes, steps, status)
        } else null
        reset()
        return record
    }

    /** Восстановить после перезапуска сервиса (шаги до перезапуска теряются). */
    fun restore(startMillis: Long?, reminded: Boolean) {
        this.startMillis = startMillis
        this.reminded = reminded && startMillis != null
        steps = 0
    }

    private fun reset() {
        startMillis = null
        steps = 0
        reminded = false
    }
}
