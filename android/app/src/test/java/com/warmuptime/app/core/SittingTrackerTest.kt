package com.warmuptime.app.core

import com.warmuptime.app.core.TestWindows.onTable
import com.warmuptime.app.core.TestWindows.sitting
import com.warmuptime.app.core.TestWindows.standing
import com.warmuptime.app.core.TestWindows.walking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SittingTrackerTest {
    private val detector = SitDetector()

    private fun SittingTracker.feed(w: SensorWindow) = onWindow(w, detector.classify(w))

    @Test fun accumulatesSitting() {
        val t = SittingTracker()
        repeat(6) { t.feed(sitting(it)) }
        assertEquals(60, t.sittingSeconds)
    }

    @Test fun shortStandUpDoesNotReset() {
        val t = SittingTracker()
        repeat(6) { t.feed(sitting(it)) }
        assertNull(t.feed(standing(6)))
        assertNull(t.feed(walking(7, steps = 8)))
        t.feed(sitting(8))
        assertEquals(70, t.sittingSeconds)
    }

    @Test fun walkingThirtyStepsIsBreak() {
        val t = SittingTracker()
        repeat(6) { t.feed(sitting(it)) }
        assertNull(t.feed(walking(6, steps = 18)))
        val event = t.feed(walking(7, steps = 18))
        assertEquals(TrackerEvent.BreakTaken(60, manual = false), event)
        assertEquals(0, t.sittingSeconds)
    }

    @Test fun longStandingIsBreak() {
        val t = SittingTracker()
        repeat(3) { t.feed(sitting(it)) }
        var event: TrackerEvent? = null
        for (i in 3 until 3 + 18) event = t.feed(standing(i))
        assertTrue(event is TrackerEvent.BreakTaken)
    }

    @Test fun phoneOnTableCountsAsSittingByDefault() {
        val t = SittingTracker()
        repeat(3) { t.feed(onTable(it)) }
        assertEquals(30, t.sittingSeconds)

        val strict = SittingTracker(TrackerConfig(countPhoneOnTableAsSitting = false))
        repeat(3) { strict.feed(onTable(it)) }
        assertEquals(0, strict.sittingSeconds)
    }

    @Test fun shortGapBetweenSittingIsBridged() {
        val t = SittingTracker()
        t.feed(sitting(0))
        t.feed(sitting(0, offset = 70_000)) // пропуск 60 секунд
        assertEquals(80, t.sittingSeconds)
    }

    @Test fun longGapResetsWithoutBreak() {
        val t = SittingTracker()
        repeat(3) { t.feed(sitting(it)) }
        val event = t.feed(sitting(0, offset = 60 * 60_000L))
        assertEquals(TrackerEvent.SessionLost(30), event)
        assertEquals(10, t.sittingSeconds)
    }

    @Test fun manualBreakResets() {
        val t = SittingTracker()
        repeat(3) { t.feed(sitting(it)) }
        assertEquals(TrackerEvent.BreakTaken(30, manual = true), t.manualBreak())
        assertEquals(0, t.sittingSeconds)
    }
}
