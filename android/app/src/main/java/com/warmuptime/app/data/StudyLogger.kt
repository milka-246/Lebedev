package com.warmuptime.app.data

import android.content.Context
import com.warmuptime.app.core.Label
import com.warmuptime.app.core.LabelAgreement
import com.warmuptime.app.core.Posture
import com.warmuptime.app.core.SensorWindow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.util.Locale

data class StudyStats(
    val rows: Int = 0,
    val labeled: Int = 0,
    val accuracyPercent: Int = 0,
    val falseSitting: Int = 0,
    val missedSitting: Int = 0,
)

/**
 * Этап 0: пишет каждое окно датчиков в CSV вместе с решением детектора и ручной меткой.
 * Файлы лежат в папке приложения (Android/data/<пакет>/files/study) и отправляются вручную.
 */
class StudyLogger private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("study", Context.MODE_PRIVATE)
    val dir: File = File(context.getExternalFilesDir(null) ?: context.filesDir, "study")
    private val agreement = LabelAgreement().apply {
        restore(
            prefs.getInt("labeled", 0), prefs.getInt("matched", 0),
            prefs.getInt("false_sitting", 0), prefs.getInt("missed_sitting", 0),
        )
    }
    private var rows = prefs.getInt("rows", 0)
    private val _stats = MutableStateFlow(snapshot())
    val stats: StateFlow<StudyStats> = _stats.asStateFlow()

    @Synchronized
    fun log(w: SensorWindow, posture: Posture, label: Label, sittingSeconds: Long, countTableAsSitting: Boolean) {
        dir.mkdirs()
        val file = File(dir, "warmup_${LocalDate.now()}.csv")
        if (!file.exists()) file.writeText(HEADER + "\n")
        val line = String.format(
            Locale.US,
            "%s,%d,%d,%d,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,%d,%s,%s,%d\n",
            Instant.ofEpochMilli(w.endMillis), w.startMillis, w.endMillis, w.accelSamples,
            w.accelMagMean, w.accelMagStd, w.gravityX, w.gravityY, w.gravityZ,
            w.gyroMagMean, w.steps, posture.name, label.name, sittingSeconds,
        )
        file.appendText(line)
        rows++
        agreement.add(label, posture, countTableAsSitting)
        persist()
        _stats.value = snapshot()
    }

    fun files(): List<File> = dir.listFiles { f -> f.extension == "csv" }?.sortedBy { it.name } ?: emptyList()

    @Synchronized
    fun clear() {
        files().forEach { it.delete() }
        rows = 0
        agreement.reset()
        persist()
        _stats.value = snapshot()
    }

    private fun persist() {
        prefs.edit()
            .putInt("rows", rows)
            .putInt("labeled", agreement.labeled)
            .putInt("matched", agreement.matched)
            .putInt("false_sitting", agreement.falseSitting)
            .putInt("missed_sitting", agreement.missedSitting)
            .apply()
    }

    private fun snapshot() = StudyStats(
        rows = rows,
        labeled = agreement.labeled,
        accuracyPercent = agreement.accuracyPercent,
        falseSitting = agreement.falseSitting,
        missedSitting = agreement.missedSitting,
    )

    companion object {
        const val HEADER =
            "time,start_ms,end_ms,accel_samples,accel_mag_mean,accel_mag_std," +
                "gravity_x,gravity_y,gravity_z,gyro_mag_mean,steps,posture,label,sitting_seconds"

        @Volatile private var instance: StudyLogger? = null

        fun get(context: Context): StudyLogger =
            instance ?: synchronized(this) {
                instance ?: StudyLogger(context.applicationContext).also { instance = it }
            }
    }
}
