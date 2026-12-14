package com.warmuptime.app.service

import com.warmuptime.app.core.Posture
import com.warmuptime.app.core.SensorWindow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class MonitorSnapshot(
    val running: Boolean = false,
    val posture: Posture = Posture.UNKNOWN,
    val sittingSeconds: Long = 0,
    val lastWindow: SensorWindow? = null,
    val hasAccelerometer: Boolean = true,
    val hasGyroscope: Boolean = true,
    val hasStepCounter: Boolean = true,
)

/** Живое состояние сервиса для экранов. Живёт только в памяти процесса. */
object MonitorState {
    private val _state = MutableStateFlow(MonitorSnapshot())
    val state: StateFlow<MonitorSnapshot> = _state.asStateFlow()

    fun update(transform: (MonitorSnapshot) -> MonitorSnapshot) = _state.update(transform)
}
