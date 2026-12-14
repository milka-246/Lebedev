package com.warmuptime.app.core

data class TrackerConfig(
    /** Считать лежащий неподвижно телефон признаком сидения (человек, скорее всего, рядом за столом). */
    val countPhoneOnTableAsSitting: Boolean = true,
    /** Сколько шагов подряд (без сидения между ними) считается перерывом. */
    val breakSteps: Int = 30,
    /** Сколько секунд ходьбы считается перерывом. */
    val breakWalkingSeconds: Long = 60,
    /** Сколько секунд стояния/движения в сумме считается перерывом. */
    val breakUprightSeconds: Long = 180,
    /** Пропуск данных до этой длины засчитывается в сидение, если до и после человек сидел. */
    val maxBridgedGapSeconds: Long = 120,
    /** Пропуск данных длиннее этого (телефон выключен, ночь) сбрасывает счётчик без записи перерыва. */
    val resetGapSeconds: Long = 30 * 60,
)

sealed interface TrackerEvent {
    /** Человек встал и сделал перерыв после [sittingSeconds] непрерывного сидения. */
    data class BreakTaken(val sittingSeconds: Long, val manual: Boolean) : TrackerEvent

    /** Длинный пропуск данных: сессия сброшена, перерыв не засчитан. */
    data class SessionLost(val sittingSeconds: Long) : TrackerEvent
}

/**
 * Считает длительность непрерывного сидения по последовательности окон.
 * Короткие вставания (поправил стул, взял кружку) не сбрасывают счётчик:
 * для перерыва нужно пройти [TrackerConfig.breakSteps] шагов или достаточно долго не сидеть.
 */
class SittingTracker(var config: TrackerConfig = TrackerConfig()) {

    var sittingSeconds: Long = 0
        private set

    /** Сколько секунд в последнем окне засчитано как сидение (для дневной статистики). */
    var lastCountedSeconds: Long = 0
        private set

    private var lastEndMillis: Long? = null
    private var lastWasSitting = false
    private var pendingSteps = 0
    private var pendingWalkingSeconds = 0L
    private var pendingUprightSeconds = 0L

    fun isSittingPosture(p: Posture): Boolean =
        p == Posture.SITTING || (p == Posture.ON_TABLE && config.countPhoneOnTableAsSitting)

    fun onWindow(w: SensorWindow, posture: Posture): TrackerEvent? {
        lastCountedSeconds = 0
        val gapSeconds = lastEndMillis?.let { ((w.startMillis - it) / 1000).coerceAtLeast(0) } ?: 0
        lastEndMillis = w.endMillis

        var lostEvent: TrackerEvent? = null
        if (gapSeconds >= config.resetGapSeconds) {
            lostEvent = if (sittingSeconds > 0) TrackerEvent.SessionLost(sittingSeconds) else null
            resetSession()
        }

        val duration = w.durationSeconds
        if (isSittingPosture(posture)) {
            val bridged = if (lastWasSitting && gapSeconds in 1..config.maxBridgedGapSeconds) gapSeconds else 0
            lastCountedSeconds = duration + bridged
            sittingSeconds += lastCountedSeconds
            lastWasSitting = true
            clearPending()
            return lostEvent
        }

        lastWasSitting = false
        when (posture) {
            Posture.WALKING -> {
                pendingSteps += w.steps
                pendingWalkingSeconds += duration
                pendingUprightSeconds += duration
            }
            Posture.STANDING -> {
                pendingSteps += w.steps
                pendingUprightSeconds += duration
            }
            else -> pendingSteps += w.steps // UNKNOWN или неучитываемый ON_TABLE: счётчик на паузе
        }

        val isBreak = pendingSteps >= config.breakSteps ||
            pendingWalkingSeconds >= config.breakWalkingSeconds ||
            pendingUprightSeconds >= config.breakUprightSeconds
        if (isBreak && sittingSeconds > 0) {
            val event = TrackerEvent.BreakTaken(sittingSeconds, manual = false)
            resetSession()
            return event
        }
        if (isBreak) clearPending()
        return lostEvent
    }

    /** Пользователь нажал «Я встал». */
    fun manualBreak(): TrackerEvent.BreakTaken {
        val event = TrackerEvent.BreakTaken(sittingSeconds, manual = true)
        resetSession()
        return event
    }

    /** Восстановить счётчик после перезапуска сервиса. */
    fun restore(sittingSeconds: Long, lastEndMillis: Long?) {
        this.sittingSeconds = sittingSeconds.coerceAtLeast(0)
        this.lastEndMillis = lastEndMillis
        this.lastWasSitting = sittingSeconds > 0
    }

    val lastWindowEndMillis: Long? get() = lastEndMillis

    private fun resetSession() {
        sittingSeconds = 0
        lastWasSitting = false
        clearPending()
    }

    private fun clearPending() {
        pendingSteps = 0
        pendingWalkingSeconds = 0
        pendingUprightSeconds = 0
    }
}
