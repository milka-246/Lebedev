package com.warmuptime.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate

data class DailyStats(
    val date: LocalDate,
    val sittingSeconds: Long = 0,
    val longestSittingSeconds: Long = 0,
    val breaks: Int = 0,
    val reminders: Int = 0,
    val snoozes: Int = 0,
)

/** Статистика по дням. Только на устройстве. */
class StatsStore private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("stats", Context.MODE_PRIVATE)
    private val _today = MutableStateFlow(load(LocalDate.now()))
    val today: StateFlow<DailyStats> = _today.asStateFlow()

    fun addSitting(seconds: Long, currentSessionSeconds: Long) = modify {
        it.copy(
            sittingSeconds = it.sittingSeconds + seconds,
            longestSittingSeconds = maxOf(it.longestSittingSeconds, currentSessionSeconds),
        )
    }

    fun addBreak() = modify { it.copy(breaks = it.breaks + 1) }
    fun addReminder() = modify { it.copy(reminders = it.reminders + 1) }
    fun addSnooze() = modify { it.copy(snoozes = it.snoozes + 1) }

    /** Последние [days] дней, начиная с сегодняшнего. */
    fun recent(days: Int): List<DailyStats> {
        val today = LocalDate.now()
        return (0 until days).map { load(today.minusDays(it.toLong())) }
    }

    /** Обновить «сегодня» после полуночи, даже если ничего не записывалось. */
    fun refresh() {
        _today.value = load(LocalDate.now())
    }

    @Synchronized
    private fun modify(transform: (DailyStats) -> DailyStats) {
        val next = transform(load(LocalDate.now()))
        val p = "d_${next.date}_"
        prefs.edit()
            .putLong(p + "sit", next.sittingSeconds)
            .putLong(p + "longest", next.longestSittingSeconds)
            .putInt(p + "breaks", next.breaks)
            .putInt(p + "reminders", next.reminders)
            .putInt(p + "snoozes", next.snoozes)
            .apply()
        _today.value = next
    }

    private fun load(date: LocalDate): DailyStats {
        val p = "d_${date}_"
        return DailyStats(
            date = date,
            sittingSeconds = prefs.getLong(p + "sit", 0),
            longestSittingSeconds = prefs.getLong(p + "longest", 0),
            breaks = prefs.getInt(p + "breaks", 0),
            reminders = prefs.getInt(p + "reminders", 0),
            snoozes = prefs.getInt(p + "snoozes", 0),
        )
    }

    fun clearAll() {
        prefs.edit().clear().apply()
        refresh()
    }

    companion object {
        @Volatile private var instance: StatsStore? = null

        fun get(context: Context): StatsStore =
            instance ?: synchronized(this) {
                instance ?: StatsStore(context.applicationContext).also { instance = it }
            }
    }
}
