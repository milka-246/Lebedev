package com.warmuptime.app.data

import android.content.Context
import com.warmuptime.app.core.Label
import com.warmuptime.app.core.ReminderSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.DayOfWeek
import java.time.LocalDate

enum class Sex(val title: String) {
    MALE("Мужской"),
    FEMALE("Женский"),
}

/**
 * Профиль пользователя. Пол хранится только на телефоне,
 * остальное синхронизируется с UserProfiles на сервере.
 */
data class UserProfile(
    val birthDate: LocalDate? = null,
    val sex: Sex? = null,
    val weightKg: Double? = null,
    val heightCm: Double? = null,
    val goals: String? = null,
    val medicalRestrictions: String? = null,
)

data class AppSettings(
    val monitoringEnabled: Boolean = false,
    val reminder: ReminderSettings = ReminderSettings(),
    val countPhoneOnTableAsSitting: Boolean = true,
    /** Режим исследования (этап 0): писать признаки и метки в CSV. */
    val studyMode: Boolean = false,
    val currentLabel: Label = Label.NONE,
    val profile: UserProfile = UserProfile(),
    /** Первый запуск пройден: профиль заполнен и лимит выбран. */
    val onboardingDone: Boolean = false,
)

/** Настройки и небольшое состояние сервиса. Лежат в SharedPreferences, профиль и лимит синхронизируются с сервером. */
class SettingsStore private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    @Synchronized
    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_settings.value)
        save(next)
        _settings.value = next
    }

    var snoozedUntilMillis: Long
        get() = prefs.getLong(KEY_SNOOZED_UNTIL, 0)
        set(value) = prefs.edit().putLong(KEY_SNOOZED_UNTIL, value).apply()

    fun saveTracker(sittingSeconds: Long, lastWindowEndMillis: Long?) {
        prefs.edit()
            .putLong(KEY_TRACKER_SITTING, sittingSeconds)
            .putLong(KEY_TRACKER_LAST_END, lastWindowEndMillis ?: 0)
            .apply()
    }

    fun loadTracker(): Pair<Long, Long?> {
        val last = prefs.getLong(KEY_TRACKER_LAST_END, 0)
        return prefs.getLong(KEY_TRACKER_SITTING, 0) to (if (last > 0) last else null)
    }

    private fun load(): AppSettings {
        val d = ReminderSettings()
        val days = prefs.getStringSet(KEY_DAYS, null)
            ?.mapNotNull { runCatching { DayOfWeek.valueOf(it) }.getOrNull() }
            ?.toSet()
            ?: d.activeDays
        return AppSettings(
            monitoringEnabled = prefs.getBoolean(KEY_ENABLED, false),
            reminder = ReminderSettings(
                sitLimitMinutes = prefs.getInt(KEY_LIMIT, d.sitLimitMinutes),
                quietStartMinute = prefs.getInt(KEY_QUIET_START, d.quietStartMinute),
                quietEndMinute = prefs.getInt(KEY_QUIET_END, d.quietEndMinute),
                activeDays = days,
                repeatMinutes = prefs.getInt(KEY_REPEAT, d.repeatMinutes),
                maxRepeats = prefs.getInt(KEY_MAX_REPEATS, d.maxRepeats),
                pauseDuringCalls = prefs.getBoolean(KEY_PAUSE_CALLS, d.pauseDuringCalls),
                respectDoNotDisturb = prefs.getBoolean(KEY_DND, d.respectDoNotDisturb),
            ),
            countPhoneOnTableAsSitting = prefs.getBoolean(KEY_TABLE_SITTING, true),
            studyMode = prefs.getBoolean(KEY_STUDY, false),
            currentLabel = runCatching { Label.valueOf(prefs.getString(KEY_LABEL, null) ?: "") }
                .getOrDefault(Label.NONE),
            profile = UserProfile(
                birthDate = prefs.getString(KEY_BIRTH_DATE, null)
                    ?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                sex = prefs.getString(KEY_SEX, null)
                    ?.let { runCatching { Sex.valueOf(it) }.getOrNull() },
                weightKg = prefs.getString(KEY_WEIGHT, null)?.toDoubleOrNull(),
                heightCm = prefs.getString(KEY_HEIGHT, null)?.toDoubleOrNull(),
                goals = prefs.getString(KEY_GOALS, null),
                medicalRestrictions = prefs.getString(KEY_MEDICAL, null),
            ),
            onboardingDone = prefs.getBoolean(KEY_ONBOARDING_DONE, false),
        )
    }

    private fun save(s: AppSettings) {
        prefs.edit()
            .putBoolean(KEY_ENABLED, s.monitoringEnabled)
            .putInt(KEY_LIMIT, s.reminder.sitLimitMinutes)
            .putInt(KEY_QUIET_START, s.reminder.quietStartMinute)
            .putInt(KEY_QUIET_END, s.reminder.quietEndMinute)
            .putStringSet(KEY_DAYS, s.reminder.activeDays.map { it.name }.toSet())
            .putInt(KEY_REPEAT, s.reminder.repeatMinutes)
            .putInt(KEY_MAX_REPEATS, s.reminder.maxRepeats)
            .putBoolean(KEY_PAUSE_CALLS, s.reminder.pauseDuringCalls)
            .putBoolean(KEY_DND, s.reminder.respectDoNotDisturb)
            .putBoolean(KEY_TABLE_SITTING, s.countPhoneOnTableAsSitting)
            .putBoolean(KEY_STUDY, s.studyMode)
            .putString(KEY_LABEL, s.currentLabel.name)
            .putString(KEY_BIRTH_DATE, s.profile.birthDate?.toString())
            .putString(KEY_SEX, s.profile.sex?.name)
            .putString(KEY_WEIGHT, s.profile.weightKg?.toString())
            .putString(KEY_HEIGHT, s.profile.heightCm?.toString())
            .putString(KEY_GOALS, s.profile.goals)
            .putString(KEY_MEDICAL, s.profile.medicalRestrictions)
            .putBoolean(KEY_ONBOARDING_DONE, s.onboardingDone)
            .apply()
    }

    companion object {
        private const val KEY_ENABLED = "monitoring_enabled"
        private const val KEY_LIMIT = "sit_limit_minutes"
        private const val KEY_QUIET_START = "quiet_start"
        private const val KEY_QUIET_END = "quiet_end"
        private const val KEY_DAYS = "active_days"
        private const val KEY_REPEAT = "repeat_minutes"
        private const val KEY_MAX_REPEATS = "max_repeats"
        private const val KEY_PAUSE_CALLS = "pause_calls"
        private const val KEY_DND = "respect_dnd"
        private const val KEY_TABLE_SITTING = "table_as_sitting"
        private const val KEY_STUDY = "study_mode"
        private const val KEY_LABEL = "current_label"
        private const val KEY_BIRTH_DATE = "birth_date"
        private const val KEY_SEX = "sex"
        private const val KEY_WEIGHT = "weight_kg"
        private const val KEY_HEIGHT = "height_cm"
        private const val KEY_GOALS = "goals"
        private const val KEY_MEDICAL = "medical_restrictions"
        private const val KEY_ONBOARDING_DONE = "onboarding_done"
        private const val KEY_SNOOZED_UNTIL = "snoozed_until"
        private const val KEY_TRACKER_SITTING = "tracker_sitting"
        private const val KEY_TRACKER_LAST_END = "tracker_last_end"

        @Volatile private var instance: SettingsStore? = null

        fun get(context: Context): SettingsStore =
            instance ?: synchronized(this) {
                instance ?: SettingsStore(context.applicationContext).also { instance = it }
            }
    }
}
