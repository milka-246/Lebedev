package com.warmuptime.app.core

/**
 * Метрика этапа 0: насколько детектор совпадает с ручными метками.
 * Окна без метки или с меткой «телефон не со мной» не учитываются.
 */
class LabelAgreement {
    var labeled = 0
        private set
    var matched = 0
        private set
    /** Человек не сидел, а детектор решил, что сидит: ложные напоминания. */
    var falseSitting = 0
        private set
    /** Человек сидел, а детектор этого не увидел: пропущенные напоминания. */
    var missedSitting = 0
        private set

    fun add(label: Label, posture: Posture, countTableAsSitting: Boolean = true) {
        val truthSitting = when (label) {
            Label.SITTING -> true
            Label.STANDING, Label.WALKING -> false
            Label.NONE, Label.PHONE_AWAY -> return
        }
        if (posture == Posture.UNKNOWN) return
        val predictedSitting = posture == Posture.SITTING ||
            (posture == Posture.ON_TABLE && countTableAsSitting)
        labeled++
        when {
            truthSitting == predictedSitting -> matched++
            predictedSitting -> falseSitting++
            else -> missedSitting++
        }
    }

    val accuracyPercent: Int get() = if (labeled == 0) 0 else matched * 100 / labeled

    fun restore(labeled: Int, matched: Int, falseSitting: Int, missedSitting: Int) {
        this.labeled = labeled
        this.matched = matched
        this.falseSitting = falseSitting
        this.missedSitting = missedSitting
    }

    fun reset() = restore(0, 0, 0, 0)
}
