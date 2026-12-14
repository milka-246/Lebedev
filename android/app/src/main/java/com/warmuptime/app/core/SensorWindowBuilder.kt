package com.warmuptime.app.core

import kotlin.math.sqrt

/** Накапливает сырые показания датчиков и превращает их в [SensorWindow]. */
class SensorWindowBuilder {
    private var accelCount = 0
    private var magMean = 0.0
    private var magM2 = 0.0
    private var sumX = 0.0
    private var sumY = 0.0
    private var sumZ = 0.0
    private var gyroCount = 0
    private var gyroSum = 0.0
    private var steps = 0

    fun addAccel(x: Float, y: Float, z: Float) {
        val mag = sqrt((x * x + y * y + z * z).toDouble())
        accelCount++
        // Алгоритм Уэлфорда: устойчивое среднее и дисперсия.
        val delta = mag - magMean
        magMean += delta / accelCount
        magM2 += delta * (mag - magMean)
        sumX += x
        sumY += y
        sumZ += z
    }

    fun addGyro(x: Float, y: Float, z: Float) {
        gyroCount++
        gyroSum += sqrt((x * x + y * y + z * z).toDouble())
    }

    fun addSteps(count: Int) {
        if (count > 0) steps += count
    }

    fun build(startMillis: Long, endMillis: Long): SensorWindow {
        val std = if (accelCount > 1) sqrt(magM2 / (accelCount - 1)) else 0.0
        val norm = sqrt(sumX * sumX + sumY * sumY + sumZ * sumZ)
        val gx = if (norm > 0) sumX / norm else 0.0
        val gy = if (norm > 0) sumY / norm else 0.0
        val gz = if (norm > 0) sumZ / norm else 0.0
        return SensorWindow(
            startMillis = startMillis,
            endMillis = endMillis,
            accelSamples = accelCount,
            accelMagMean = magMean.toFloat(),
            accelMagStd = std.toFloat(),
            gravityX = gx.toFloat(),
            gravityY = gy.toFloat(),
            gravityZ = gz.toFloat(),
            gyroSamples = gyroCount,
            gyroMagMean = if (gyroCount > 0) (gyroSum / gyroCount).toFloat() else 0f,
            steps = steps,
        )
    }

    fun reset() {
        accelCount = 0
        magMean = 0.0
        magM2 = 0.0
        sumX = 0.0
        sumY = 0.0
        sumZ = 0.0
        gyroCount = 0
        gyroSum = 0.0
        steps = 0
    }
}
