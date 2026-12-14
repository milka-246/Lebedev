package com.warmuptime.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class ReminderPolicyTest {
    private val settings = ReminderSettings(sitLimitMinutes = 50)
    private val wednesdayNoon = LocalDateTime.of(2026, 10, 7, 12, 0)

    private fun ctx(
        sitMinutes: Long,
        nowMinutes: Long = 0,
        time: LocalDateTime = wednesdayNoon,
        inCall: Boolean = false,
        dnd: Boolean = false,
        snoozedUntilMinutes: Long = 0,
    ) = ReminderContext(
        nowMillis = nowMinutes * 60_000,
        localTime = time,
        sittingSeconds = sitMinutes * 60,
        inCall = inCall,
        doNotDisturb = dnd,
        snoozedUntilMillis = snoozedUntilMinutes * 60_000,
    )

    @Test fun remindsAfterLimit() {
        val p = ReminderPolicy()
        assertEquals(Decision.NOT_YET, p.decide(settings, ctx(49)))
        assertEquals(Decision.REMIND, p.decide(settings, ctx(50)))
    }

    @Test fun pausesDuringCallAndDnd() {
        val p = ReminderPolicy()
        assertEquals(Decision.PAUSED, p.decide(settings, ctx(60, inCall = true)))
        assertEquals(Decision.PAUSED, p.decide(settings, ctx(60, dnd = true)))
        val noDnd = settings.copy(respectDoNotDisturb = false)
        assertEquals(Decision.REMIND, p.decide(noDnd, ctx(60, dnd = true)))
    }

    @Test fun respectsSchedule() {
        val p = ReminderPolicy()
        val saturday = LocalDateTime.of(2026, 10, 10, 12, 0)
        assertEquals(Decision.OUTSIDE_SCHEDULE, p.decide(settings, ctx(60, time = saturday)))
        val lateEvening = LocalDateTime.of(2026, 10, 7, 22, 30)
        assertEquals(Decision.OUTSIDE_SCHEDULE, p.decide(settings, ctx(60, time = lateEvening)))
        val earlyMorning = LocalDateTime.of(2026, 10, 7, 7, 59)
        assertEquals(Decision.OUTSIDE_SCHEDULE, p.decide(settings, ctx(60, time = earlyMorning)))
    }

    @Test fun quietHoursWithinOneDay() {
        val lunch = settings.copy(quietStartMinute = 13 * 60, quietEndMinute = 14 * 60)
        assertFalse(ReminderPolicy.isActiveTime(lunch, LocalDateTime.of(2026, 10, 7, 13, 30)))
        assertTrue(ReminderPolicy.isActiveTime(lunch, LocalDateTime.of(2026, 10, 7, 22, 30)))
    }

    @Test fun snoozeDelaysReminder() {
        val p = ReminderPolicy()
        assertEquals(Decision.SNOOZED, p.decide(settings, ctx(60, nowMinutes = 5, snoozedUntilMinutes = 10)))
    }

    @Test fun repeatsWithGrowingIntervalAndStops() {
        val p = ReminderPolicy()
        var now = 100L
        assertEquals(Decision.REMIND, p.decide(settings, ctx(50, now)))
        p.onReminderShown(now * 60_000)

        assertEquals(Decision.NOT_YET, p.decide(settings, ctx(59, now + 9)))
        now += 10
        assertEquals(Decision.REMIND, p.decide(settings, ctx(60, now)))
        p.onReminderShown(now * 60_000)

        assertEquals(Decision.NOT_YET, p.decide(settings, ctx(79, now + 19)))
        now += 20
        assertEquals(Decision.REMIND, p.decide(settings, ctx(80, now)))
        p.onReminderShown(now * 60_000)

        now += 30
        assertEquals(Decision.REMIND, p.decide(settings, ctx(110, now)))
        p.onReminderShown(now * 60_000)

        assertEquals(Decision.LIMIT_REACHED, p.decide(settings, ctx(300, now + 200)))
        p.onSessionReset()
        assertEquals(Decision.REMIND, p.decide(settings, ctx(50, now + 300)))
    }
}
