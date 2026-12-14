package com.warmuptime.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BreakJournalTest {
    private val min = 60_000L

    @Test
    fun postponeClosesReminder() {
        val j = BreakJournal()
        assertTrue(j.onReminder(0, 7).isEmpty())
        val r = j.onPostponed().single()
        assertEquals(BreakRecord(0, 7, BreakResponse.POSTPONED, null), r)
        assertNull(j.pending)
    }

    @Test
    fun unansweredReminderIsIgnoredOnNextOne() {
        val j = BreakJournal()
        j.onReminder(0, 1)
        val closed = j.onReminder(10 * min, 1)
        assertEquals(BreakResponse.IGNORED, closed.single().response)
        assertEquals(10 * min, j.pending!!.triggeredAtMillis)
    }

    @Test
    fun acceptedThenWorkoutRecordsDuration() {
        val j = BreakJournal()
        j.onReminder(0, 3)
        j.onAccepted(1 * min)
        assertTrue(j.tick(5 * min).isEmpty())
        val r = j.onWorkoutFinished(6 * min, 4, 120).single()
        assertEquals(BreakRecord(0, 4, BreakResponse.ACCEPTED, 120), r)
    }

    @Test
    fun acceptedWithoutWorkoutClosesAfterTimeout() {
        val j = BreakJournal(acceptTimeoutMillis = 15 * min)
        j.onReminder(0, 3)
        j.onAccepted(1 * min)
        assertTrue(j.onPostponed().isEmpty()) // уже встал — «позже» не отменяет
        val r = j.tick(16 * min).single()
        assertEquals(BreakRecord(0, 3, BreakResponse.ACCEPTED, null), r)
    }

    @Test
    fun workoutWithoutReminderIsSelfInitiated() {
        val j = BreakJournal()
        val r = j.onWorkoutFinished(10 * min, 2, 90).single()
        assertEquals(10 * min - 90_000, r.triggeredAtMillis)
        assertEquals(BreakResponse.ACCEPTED, r.response)
    }

    @Test
    fun breakWithoutReminderIsNotLogged() {
        val j = BreakJournal()
        j.onAccepted(0)
        assertNull(j.pending)
        assertTrue(j.tick(60 * min).isEmpty())
    }

    @Test
    fun sessionLostIgnoresReminder() {
        val j = BreakJournal()
        j.onReminder(0, null)
        assertEquals(BreakResponse.IGNORED, j.onSessionLost().single().response)
    }
}
