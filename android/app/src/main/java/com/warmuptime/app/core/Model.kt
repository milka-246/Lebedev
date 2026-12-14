package com.warmuptime.app.core

/** Поза/состояние, которое детектор определяет по одному окну датчиков. */
enum class Posture(val title: String) {
    SITTING("Сидит"),
    ON_TABLE("Телефон лежит"),
    STANDING("Стоит"),
    WALKING("Ходит"),
    UNKNOWN("Не понятно"),
}

/** Ручная метка пользователя в режиме исследования (этап 0). */
enum class Label(val title: String) {
    NONE("Без метки"),
    SITTING("Сижу"),
    STANDING("Стою"),
    WALKING("Хожу"),
    PHONE_AWAY("Телефон не со мной"),
}

/**
 * Агрегированные признаки за одно окно (по умолчанию 10 секунд).
 * Гравитация нормирована: (x, y, z) — единичный вектор среднего ускорения.
 */
data class SensorWindow(
    val startMillis: Long,
    val endMillis: Long,
    val accelSamples: Int,
    val accelMagMean: Float,
    val accelMagStd: Float,
    val gravityX: Float,
    val gravityY: Float,
    val gravityZ: Float,
    val gyroSamples: Int,
    val gyroMagMean: Float,
    val steps: Int,
) {
    val durationSeconds: Long get() = ((endMillis - startMillis) / 1000).coerceAtLeast(0)
}
