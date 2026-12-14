package com.warmuptime.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SessionRecorderTest {

    private fun window(endSec: Long, steps: Int = 0) = SensorWindow(
        startMillis = (endSec - 10) * 1000, endMillis = endSec * 1000, accelSamples = 50,
        accelMagMean = 9.8f, accelMagStd = 0.1f, gravityX = 0f, gravityY = 0f, gravityZ = 1f,
        gyroSamples = 50, gyroMagMean = 0.01f, steps = steps,
    )

    @Test
    fun sessionWithoutReminderIsCompleted() {
        val r = SessionRecorder()
        r.onWindow(window(10), countedSeconds = 10, sittingSeconds = 10)
        r.onWindow(window(130, steps = 3), countedSeconds = 10, sittingSeconds = 130)
        val rec = r.finish(endMillis = 140_000, sittingSeconds = 130, breakTaken = true)!!
        assertEquals(0L, rec.startMillis)
        assertEquals(2, rec.sittingMinutes)
        assertEquals(3, rec.steps)
        assertEquals(SessionStatus.COMPLETED, rec.status)
        assertNull(r.startMillis)
    }

    @Test
    fun breakAfterReminderIsInterrupted() {
        val r = SessionRecorder()
        r.onWindow(window(3000), 10, 3000)
        r.onReminder()
        assertEquals(SessionStatus.INTERRUPTED_BY_BREAK, r.finish(3010_000, 3000, breakTaken = true)!!.status)
    }

    @Test
    fun lostAfterReminderIsIgnored() {
        val r = SessionRecorder()
        r.onWindow(window(3000), 10, 3000)
        r.onReminder()
        assertEquals(SessionStatus.IGNORED, r.finish(3010_000, 3000, breakTaken = false)!!.status)
    }

    @Test
    fun tooShortSessionIsDropped() {
        val r = SessionRecorder(minSessionMinutes = 1)
        r.onWindow(window(30), 10, 30)
        assertNull(r.finish(40_000, 30, breakTaken = true))
    }
}
