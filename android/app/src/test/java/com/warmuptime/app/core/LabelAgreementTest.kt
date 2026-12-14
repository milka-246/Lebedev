package com.warmuptime.app.core

import org.junit.Assert.assertEquals
import org.junit.Test

class LabelAgreementTest {
    @Test fun countsMatchesAndErrors() {
        val a = LabelAgreement()
        a.add(Label.SITTING, Posture.SITTING)
        a.add(Label.SITTING, Posture.ON_TABLE)
        a.add(Label.SITTING, Posture.STANDING)
        a.add(Label.WALKING, Posture.SITTING)
        a.add(Label.NONE, Posture.SITTING)
        a.add(Label.STANDING, Posture.UNKNOWN)
        assertEquals(4, a.labeled)
        assertEquals(2, a.matched)
        assertEquals(1, a.falseSitting)
        assertEquals(1, a.missedSitting)
        assertEquals(50, a.accuracyPercent)
    }
}
