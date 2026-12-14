package com.warmuptime.app.core

import com.warmuptime.app.core.TestWindows.onTable
import com.warmuptime.app.core.TestWindows.sitting
import com.warmuptime.app.core.TestWindows.standing
import com.warmuptime.app.core.TestWindows.walking
import com.warmuptime.app.core.TestWindows.window
import org.junit.Assert.assertEquals
import org.junit.Test

class SitDetectorTest {
    private val detector = SitDetector()

    @Test fun classifiesBasicPostures() {
        assertEquals(Posture.SITTING, detector.classify(sitting(0)))
        assertEquals(Posture.WALKING, detector.classify(walking(0)))
        assertEquals(Posture.STANDING, detector.classify(standing(0)))
        assertEquals(Posture.ON_TABLE, detector.classify(onTable(0)))
    }

    @Test fun stepsAloneMeanWalking() {
        assertEquals(Posture.WALKING, detector.classify(window(0, std = 0.3f, steps = 6)))
    }

    @Test fun tooFewSamplesIsUnknown() {
        assertEquals(Posture.UNKNOWN, detector.classify(window(0, std = 0.2f, samples = 2)))
    }

    @Test fun strongShakingWithoutStepsIsWalkingNotSitting() {
        assertEquals(Posture.WALKING, detector.classify(window(0, std = 2f)))
    }

    @Test fun builderComputesFeatures() {
        val b = SensorWindowBuilder()
        repeat(20) { i -> b.addAccel(0f, 0f, if (i % 2 == 0) 9.0f else 10.0f) }
        b.addGyro(0f, 0f, 0.2f)
        b.addSteps(3)
        val w = b.build(0, 10_000)
        assertEquals(20, w.accelSamples)
        assertEquals(9.5f, w.accelMagMean, 0.001f)
        assertEquals(0.513f, w.accelMagStd, 0.01f)
        assertEquals(1f, w.gravityZ, 0.001f)
        assertEquals(0.2f, w.gyroMagMean, 0.001f)
        assertEquals(3, w.steps)
        b.reset()
        assertEquals(0, b.build(0, 1).accelSamples)
    }
}
