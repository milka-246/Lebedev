package com.warmuptime.app.core

/** Синтетические окна для тестов: 10 секунд каждое. */
object TestWindows {
    private const val WINDOW = 10_000L

    fun window(
        index: Int,
        std: Float,
        gx: Float = 0f,
        gy: Float = 0f,
        gz: Float = 1f,
        gyro: Float = 0.01f,
        steps: Int = 0,
        samples: Int = 50,
        offsetMillis: Long = 0,
    ) = SensorWindow(
        startMillis = offsetMillis + index * WINDOW,
        endMillis = offsetMillis + (index + 1) * WINDOW,
        accelSamples = samples,
        accelMagMean = 9.81f,
        accelMagStd = std,
        gravityX = gx,
        gravityY = gy,
        gravityZ = gz,
        gyroSamples = samples,
        gyroMagMean = gyro,
        steps = steps,
    )

    /** Телефон в кармане, человек сидит: бедро горизонтально. */
    fun sitting(i: Int, offset: Long = 0) = window(i, std = 0.2f, gx = 0.3f, gy = 0.2f, gz = 0.93f, gyro = 0.1f, offsetMillis = offset)

    /** Человек идёт. */
    fun walking(i: Int, steps: Int = 18, offset: Long = 0) = window(i, std = 2.5f, gy = 0.95f, gz = 0.3f, gyro = 0.8f, steps = steps, offsetMillis = offset)

    /** Человек стоит: длинная ось телефона вертикальна. */
    fun standing(i: Int, offset: Long = 0) = window(i, std = 0.3f, gy = 0.97f, gz = 0.2f, gyro = 0.1f, offsetMillis = offset)

    /** Телефон лежит на столе экраном вверх. */
    fun onTable(i: Int, offset: Long = 0) = window(i, std = 0.01f, gz = 1f, gyro = 0.005f, offsetMillis = offset)
}
