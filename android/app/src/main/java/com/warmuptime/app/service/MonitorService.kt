package com.warmuptime.app.service

import android.Manifest
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.warmuptime.app.core.BreakJournal
import com.warmuptime.app.core.BreakRecord
import com.warmuptime.app.core.Decision
import com.warmuptime.app.core.ReminderContext
import com.warmuptime.app.core.ReminderPolicy
import com.warmuptime.app.core.SensorWindowBuilder
import com.warmuptime.app.core.SessionRecorder
import com.warmuptime.app.core.SitDetector
import com.warmuptime.app.core.SittingTracker
import com.warmuptime.app.core.TrackerConfig
import com.warmuptime.app.core.TrackerEvent
import com.warmuptime.app.data.AppSettings
import com.warmuptime.app.data.SettingsStore
import com.warmuptime.app.data.StatsStore
import com.warmuptime.app.data.StudyLogger
import com.warmuptime.app.data.SyncManager
import com.warmuptime.app.data.SyncStore
import com.warmuptime.app.data.chooseWorkout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.time.LocalDateTime

/**
 * Фоновый сервис: слушает акселерометр, гироскоп и шагомер, раз в 10 секунд
 * собирает окно признаков, определяет позу, считает время сидения и показывает напоминания.
 * Детекция работает на устройстве и без сети; на сервер уходят только агрегированные
 * сессии сидения и журнал реакций на напоминания (через офлайн-очередь [SyncStore]).
 */
class MonitorService : Service(), SensorEventListener {

    private lateinit var sensorManager: SensorManager
    private lateinit var settingsStore: SettingsStore
    private lateinit var stats: StatsStore
    private lateinit var logger: StudyLogger
    private lateinit var syncStore: SyncStore
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var lastSyncMillis = 0L

    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private val builder = SensorWindowBuilder()
    private val detector = SitDetector()
    private val tracker = SittingTracker()
    private val policy = ReminderPolicy()
    private val recorder = SessionRecorder()
    private val journal = BreakJournal()

    private var monitoring = false
    private var windowStart = 0L
    private var lastStepCounter: Float? = null
    private var lastOngoingMinute = -1L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        settingsStore = SettingsStore.get(this)
        stats = StatsStore.get(this)
        logger = StudyLogger.get(this)
        syncStore = SyncStore.get(this)
        Notifications.ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_STOP) {
            settingsStore.update { it.copy(monitoringEnabled = false) }
            Notifications.cancelReminder(this)
            stopMonitoring()
            stopSelf()
            return START_NOT_STICKY
        }
        if (!settingsStore.settings.value.monitoringEnabled) {
            // Нажали кнопку в старом уведомлении, а отслеживание уже выключено.
            Notifications.cancelReminder(this)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!startInForeground()) return START_NOT_STICKY
        if (!monitoring) startMonitoring()

        when (action) {
            ACTION_STAND_UP -> handler?.post { onBreak(tracker.manualBreak()) }
            ACTION_SNOOZE -> handler?.post { snooze(10) }
            ACTION_MEETING -> handler?.post { snooze(60) }
            ACTION_WORKOUT_DONE -> {
                val workoutId = intent.getIntExtra(EXTRA_WORKOUT_ID, -1).takeIf { it >= 0 }
                val duration = intent.getIntExtra(EXTRA_DURATION, 0)
                handler?.post { onWorkoutDone(workoutId, duration) }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        stopMonitoring()
        scope.cancel()
        super.onDestroy()
    }

    private fun startInForeground(): Boolean {
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH else 0
        return try {
            ServiceCompat.startForeground(this, Notifications.ONGOING_ID, Notifications.ongoing(this, ongoingText()), type)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Не удалось запустить foreground-сервис", e)
            stopSelf()
            false
        }
    }

    private fun startMonitoring() {
        monitoring = true
        val t = HandlerThread("warmup-sensors").also { it.start() }
        val h = Handler(t.looper)
        thread = t
        handler = h

        wakeLock = (getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "WarmUpTime:monitor")
            .apply {
                setReferenceCounted(false)
                acquire(WAKELOCK_TIMEOUT_MS)
            }

        val (sitting, lastEnd) = settingsStore.loadTracker()
        tracker.restore(sitting, lastEnd)
        val (sessionStart, reminded) = syncStore.loadSessionState()
        val fallbackStart = if (sitting > 0 && lastEnd != null) lastEnd - sitting * 1000 else null
        recorder.restore(sessionStart ?: fallbackStart, reminded)
        journal.restore(syncStore.loadPendingBreak())

        val accel = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val gyro = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
        val steps = if (hasActivityPermission()) sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) else null
        accel?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL, h) }
        gyro?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL, h) }
        steps?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL, h) }

        MonitorState.update {
            it.copy(
                running = true,
                sittingSeconds = tracker.sittingSeconds,
                hasAccelerometer = accel != null,
                hasGyroscope = gyro != null,
                hasStepCounter = steps != null,
            )
        }
        windowStart = System.currentTimeMillis()
        h.postDelayed(tick, WINDOW_MS)
    }

    private fun stopMonitoring() {
        if (!monitoring) return
        monitoring = false
        handler?.removeCallbacksAndMessages(null)
        sensorManager.unregisterListener(this)
        thread?.quitSafely()
        thread = null
        handler = null
        lastStepCounter = null
        builder.reset()
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        MonitorState.update { it.copy(running = false) }
    }

    private val tick = object : Runnable {
        override fun run() {
            try {
                processWindow()
            } catch (e: Exception) {
                Log.e(TAG, "Ошибка обработки окна", e)
            }
            handler?.postDelayed(this, WINDOW_MS)
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        val v = event.values
        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> builder.addAccel(v[0], v[1], v[2])
            Sensor.TYPE_GYROSCOPE -> builder.addGyro(v[0], v[1], v[2])
            Sensor.TYPE_STEP_COUNTER -> {
                val total = v[0]
                lastStepCounter?.let { builder.addSteps((total - it).toInt()) }
                lastStepCounter = total
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun processWindow() {
        wakeLock?.acquire(WAKELOCK_TIMEOUT_MS)
        val now = System.currentTimeMillis()
        val window = builder.build(windowStart, now)
        builder.reset()
        windowStart = now

        val settings = settingsStore.settings.value
        if (!settings.monitoringEnabled) {
            // Отслеживание выключили не через сервис (например, выход из учётной записи).
            Notifications.cancelReminder(this)
            stopMonitoring()
            stopSelf()
            return
        }
        tracker.config = TrackerConfig(countPhoneOnTableAsSitting = settings.countPhoneOnTableAsSitting)
        val posture = detector.classify(window)
        val prevEnd = tracker.lastWindowEndMillis
        val event = tracker.onWindow(window, posture)

        stats.refresh()
        if (tracker.lastCountedSeconds > 0) stats.addSitting(tracker.lastCountedSeconds, tracker.sittingSeconds)
        when (event) {
            is TrackerEvent.BreakTaken -> onBreak(event)
            is TrackerEvent.SessionLost -> {
                policy.onSessionReset()
                recorder.finish(prevEnd ?: window.startMillis, event.sittingSeconds, breakTaken = false)
                    ?.let(syncStore::enqueueSession)
                enqueue(journal.onSessionLost())
            }
            null -> Unit
        }
        recorder.onWindow(window, tracker.lastCountedSeconds, tracker.sittingSeconds)
        enqueue(journal.tick(now))
        persistSession()
        settingsStore.saveTracker(tracker.sittingSeconds, tracker.lastWindowEndMillis)

        if (settings.studyMode) {
            logger.log(window, posture, settings.currentLabel, tracker.sittingSeconds, settings.countPhoneOnTableAsSitting)
        }
        MonitorState.update { it.copy(posture = posture, sittingSeconds = tracker.sittingSeconds, lastWindow = window) }

        checkReminder(settings, now)
        if (now - lastSyncMillis >= SYNC_INTERVAL_MS) {
            lastSyncMillis = now
            scope.launch { SyncManager.sync(this@MonitorService) }
        }
        val minute = tracker.sittingSeconds / 60
        if (minute != lastOngoingMinute) {
            lastOngoingMinute = minute
            Notifications.updateOngoing(this, ongoingText())
        }
    }

    private fun checkReminder(settings: AppSettings, now: Long) {
        val ctx = ReminderContext(
            nowMillis = now,
            localTime = LocalDateTime.now(),
            sittingSeconds = tracker.sittingSeconds,
            inCall = isInCall(),
            doNotDisturb = isDoNotDisturb(),
            snoozedUntilMillis = settingsStore.snoozedUntilMillis,
        )
        if (policy.decide(settings.reminder, ctx) == Decision.REMIND) {
            val rotation = syncStore.reminderRotation
            val workout = chooseWorkout(syncStore.workouts.value, rotation)
            syncStore.reminderRotation = rotation + 1
            enqueue(journal.onReminder(now, workout?.id))
            recorder.onReminder()
            persistSession()
            Notifications.showReminder(
                this, tracker.sittingSeconds / 60, repeat = policy.remindersInSession > 0, workout = workout,
            )
            policy.onReminderShown(now)
            stats.addReminder()
        }
    }

    private fun onBreak(event: TrackerEvent.BreakTaken) {
        val now = System.currentTimeMillis()
        // Короткие «сессии» вроде минуты сидения в транспорте перерывом не считаем.
        if (event.manual || event.sittingSeconds >= MIN_SESSION_FOR_BREAK_S) stats.addBreak()
        recorder.finish(now, event.sittingSeconds, breakTaken = true)?.let(syncStore::enqueueSession)
        journal.onAccepted(now)
        persistSession()
        policy.onSessionReset()
        settingsStore.snoozedUntilMillis = 0
        settingsStore.saveTracker(tracker.sittingSeconds, tracker.lastWindowEndMillis)
        Notifications.cancelReminder(this)
        MonitorState.update { it.copy(sittingSeconds = tracker.sittingSeconds) }
        lastOngoingMinute = -1
    }

    private fun snooze(minutes: Int) {
        settingsStore.snoozedUntilMillis = System.currentTimeMillis() + minutes * 60_000L
        stats.addSnooze()
        enqueue(journal.onPostponed())
        persistSession()
        Notifications.cancelReminder(this)
    }

    /** Пользователь выполнил комплекс на экране «Разминка». Разминка — это и перерыв. */
    private fun onWorkoutDone(workoutId: Int?, durationSec: Int) {
        if (tracker.sittingSeconds > 0) onBreak(tracker.manualBreak())
        enqueue(journal.onWorkoutFinished(System.currentTimeMillis(), workoutId, durationSec))
        persistSession()
        scope.launch { SyncManager.sync(this@MonitorService) }
    }

    private fun enqueue(records: List<BreakRecord>) {
        if (records.isNotEmpty()) syncStore.enqueueBreaks(records)
    }

    private fun persistSession() {
        syncStore.saveSessionState(recorder.startMillis, recorder.reminded)
        syncStore.savePendingBreak(journal.pending)
    }

    private fun ongoingText(): String {
        val min = tracker.sittingSeconds / 60
        return if (min > 0) "Сидите без перерыва: $min мин" else "Перерыв засчитан, отсчёт начат заново"
    }

    private fun isInCall(): Boolean {
        val mode = (getSystemService(Context.AUDIO_SERVICE) as AudioManager).mode
        return mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION
    }

    private fun isDoNotDisturb(): Boolean {
        val filter = (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).currentInterruptionFilter
        return filter != NotificationManager.INTERRUPTION_FILTER_ALL &&
            filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
    }

    private fun hasActivityPermission(): Boolean =
        Build.VERSION.SDK_INT < 29 ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACTIVITY_RECOGNITION) ==
            PackageManager.PERMISSION_GRANTED

    companion object {
        private const val TAG = "MonitorService"
        const val WINDOW_MS = 10_000L
        private const val WAKELOCK_TIMEOUT_MS = 10 * 60_000L
        private const val MIN_SESSION_FOR_BREAK_S = 5 * 60L
        private const val SYNC_INTERVAL_MS = 5 * 60_000L

        const val ACTION_START = "com.warmuptime.app.START"
        const val ACTION_STOP = "com.warmuptime.app.STOP"
        const val ACTION_STAND_UP = "com.warmuptime.app.STAND_UP"
        const val ACTION_SNOOZE = "com.warmuptime.app.SNOOZE"
        const val ACTION_MEETING = "com.warmuptime.app.MEETING"
        const val ACTION_WORKOUT_DONE = "com.warmuptime.app.WORKOUT_DONE"
        const val EXTRA_WORKOUT_ID = "workout_id"
        const val EXTRA_DURATION = "duration_sec"

        fun start(context: Context) {
            SettingsStore.get(context).update { it.copy(monitoringEnabled = true) }
            ContextCompat.startForegroundService(
                context, Intent(context, MonitorService::class.java).setAction(ACTION_START)
            )
        }

        fun stop(context: Context) {
            context.startService(Intent(context, MonitorService::class.java).setAction(ACTION_STOP))
        }

        /** Перезапустить, чтобы подхватить новые разрешения (например, шагомер). */
        fun restart(context: Context) {
            context.stopService(Intent(context, MonitorService::class.java))
            start(context)
        }

        fun standUp(context: Context) {
            context.startService(Intent(context, MonitorService::class.java).setAction(ACTION_STAND_UP))
        }

        /**
         * Разминка выполнена. Если отслеживание идёт, сервис свяжет её с последним напоминанием;
         * иначе запись сразу ставится в очередь как самостоятельная разминка.
         */
        fun workoutDone(context: Context, workoutId: Int?, durationSec: Int) {
            if (MonitorState.state.value.running) {
                context.startService(
                    Intent(context, MonitorService::class.java)
                        .setAction(ACTION_WORKOUT_DONE)
                        .putExtra(EXTRA_WORKOUT_ID, workoutId ?: -1)
                        .putExtra(EXTRA_DURATION, durationSec),
                )
            } else {
                SyncStore.get(context).enqueueBreaks(
                    BreakJournal().onWorkoutFinished(System.currentTimeMillis(), workoutId, durationSec),
                )
            }
        }
    }
}
