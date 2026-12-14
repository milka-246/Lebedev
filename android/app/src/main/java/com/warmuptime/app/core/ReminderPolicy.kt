package com.warmuptime.app.core

import java.time.DayOfWeek
import java.time.LocalDateTime

data class ReminderSettings(
    /** Через сколько минут непрерывного сидения напомнить. */
    val sitLimitMinutes: Int = 30,
    /** Начало тихих часов, минут от полуночи. */
    val quietStartMinute: Int = 21 * 60,
    /** Конец тихих часов, минут от полуночи. */
    val quietEndMinute: Int = 8 * 60,
    val activeDays: Set<DayOfWeek> = setOf(
        DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
        DayOfWeek.THURSDAY, DayOfWeek.FRIDAY,
    ),
    /** Базовый интервал повтора, если человек не встал. Каждый следующий повтор реже. */
    val repeatMinutes: Int = 10,
    /** Максимум повторов после первого напоминания за одну сессию сидения. */
    val maxRepeats: Int = 3,
    val pauseDuringCalls: Boolean = true,
    val respectDoNotDisturb: Boolean = true,
)

data class ReminderContext(
    val nowMillis: Long,
    val localTime: LocalDateTime,
    val sittingSeconds: Long,
    val inCall: Boolean,
    val doNotDisturb: Boolean,
    val snoozedUntilMillis: Long,
)

enum class Decision { REMIND, NOT_YET, PAUSED, OUTSIDE_SCHEDULE, SNOOZED, LIMIT_REACHED }

/** Решает, пора ли показать напоминание. Чистая логика, легко тестируется. */
class ReminderPolicy {
    var remindersInSession = 0
        private set
    private var lastReminderMillis = 0L

    fun decide(settings: ReminderSettings, ctx: ReminderContext): Decision {
        if (ctx.sittingSeconds < settings.sitLimitMinutes * 60L) return Decision.NOT_YET
        if (!isActiveTime(settings, ctx.localTime)) return Decision.OUTSIDE_SCHEDULE
        if (settings.pauseDuringCalls && ctx.inCall) return Decision.PAUSED
        if (settings.respectDoNotDisturb && ctx.doNotDisturb) return Decision.PAUSED
        if (ctx.nowMillis < ctx.snoozedUntilMillis) return Decision.SNOOZED
        if (remindersInSession > settings.maxRepeats) return Decision.LIMIT_REACHED
        if (remindersInSession > 0) {
            // Затухание: 10, 20, 30 минут между повторами при repeatMinutes = 10.
            val waitMillis = settings.repeatMinutes * 60_000L * remindersInSession
            if (ctx.nowMillis - lastReminderMillis < waitMillis) return Decision.NOT_YET
        }
        return Decision.REMIND
    }

    fun onReminderShown(nowMillis: Long) {
        remindersInSession++
        lastReminderMillis = nowMillis
    }

    /** Сессия сидения закончилась (перерыв или сброс). */
    fun onSessionReset() {
        remindersInSession = 0
        lastReminderMillis = 0
    }

    companion object {
        fun isActiveTime(settings: ReminderSettings, time: LocalDateTime): Boolean {
            if (time.dayOfWeek !in settings.activeDays) return false
            val minute = time.hour * 60 + time.minute
            val start = settings.quietStartMinute
            val end = settings.quietEndMinute
            val inQuiet = when {
                start == end -> false
                start < end -> minute in start until end
                else -> minute >= start || minute < end // через полночь
            }
            return !inQuiet
        }
    }
}
