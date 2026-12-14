package com.warmuptime.app.core

import kotlin.math.abs

/**
 * Пороги детектора. Значения стартовые: их и предстоит откалибровать
 * на данных этапа 0 (режим исследования пишет CSV с признаками и метками).
 */
data class DetectorConfig(
    /** Минимум замеров акселерометра в окне, иначе данных мало. */
    val minSamples: Int = 10,
    /** Шагов за окно, начиная с которых считаем, что человек идёт. */
    val walkingStepsPerWindow: Int = 4,
    /** СКО модуля ускорения (м/с²), выше которого это ходьба/активное движение. */
    val walkingAccelStd: Float = 1.5f,
    /** Телефон «мёртво» неподвижен: СКО ускорения ниже порога... */
    val stillAccelStd: Float = 0.05f,
    /** ...и средняя угловая скорость ниже порога (рад/с). */
    val stillGyro: Float = 0.03f,
    /** |gravity.z| выше порога — экран смотрит вверх/вниз, телефон лежит плашмя. */
    val flatZ: Float = 0.93f,
    /** Мелкие движения тела (телефон в кармане/руке). */
    val bodyAccelStd: Float = 0.8f,
    /**
     * |gravity.y| выше порога — длинная ось телефона вертикальна.
     * В кармане брюк это значит «бедро вертикально» — человек стоит.
     * Когда человек сидит, бедро горизонтально и |y| мал.
     */
    val uprightY: Float = 0.85f,
)

/** Эвристический классификатор позы по одному окну. Без Android-зависимостей. */
class SitDetector(private val config: DetectorConfig = DetectorConfig()) {

    fun classify(w: SensorWindow): Posture {
        if (w.accelSamples < config.minSamples) return Posture.UNKNOWN

        if (w.steps >= config.walkingStepsPerWindow || w.accelMagStd >= config.walkingAccelStd) {
            return Posture.WALKING
        }

        val still = w.accelMagStd < config.stillAccelStd && w.gyroMagMean < config.stillGyro
        if (still && abs(w.gravityZ) >= config.flatZ) return Posture.ON_TABLE

        if (w.accelMagStd < config.bodyAccelStd) {
            return if (abs(w.gravityY) >= config.uprightY) Posture.STANDING else Posture.SITTING
        }
        return Posture.UNKNOWN
    }
}
