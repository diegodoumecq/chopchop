package com.hachazo.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.TriggerEvent
import android.hardware.TriggerEventListener
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.hachazo.app.MainActivity
import com.hachazo.app.R
import com.hachazo.app.data.PowerMode
import com.hachazo.app.data.Prefs
import com.hachazo.app.sensor.ChopDetector
import com.hachazo.app.torch.TorchController
import com.hachazo.app.util.HapticHelper
import java.util.concurrent.CopyOnWriteArraySet

class ChopListenerService : Service(), SensorEventListener {

    companion object {
        const val ACTION_START = "com.hachazo.app.action.START"
        const val ACTION_STOP = "com.hachazo.app.action.STOP"
        const val ACTION_REFRESH_CONFIG = "com.hachazo.app.action.REFRESH_CONFIG"

        const val LISTENER_CHANNEL_ID = "hachazo_listener_v1"
        private const val NOTIFICATION_ID = 1001
        private const val MOTION_SAMPLING_US = 10_000 // 100 Hz for sharp accel->brake chop capture
        private const val SMART_WAKE_WINDOW_MS = 8_000L
        private const val TORCH_ACTIVE_WAKELOCK_MS = 30 * 60 * 1000L
        private const val ALWAYS_ON_WAKELOCK_MS = 12 * 60 * 60 * 1000L
        private const val HAPTIC_SUPPRESS_MS = 350L
        private const val PROXIMITY_NEAR_CM = 5.0f
        private const val PROXIMITY_INITIAL_SETTLE_MS = 250L

        fun ensureListenerChannel(context: Context) {
            val appContext = context.applicationContext
            val nm = appContext.getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                LISTENER_CHANNEL_ID,
                appContext.getString(R.string.notif_listener_channel_name),
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = appContext.getString(R.string.notif_listener_channel_desc)
                setShowBadge(false)
                enableLights(false)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_SECRET
            }
            nm.createNotificationChannel(channel)
        }

        @Volatile
        var isRunning: Boolean = false
            private set

        @Volatile
        var usingLinearAcceleration: Boolean = false
            private set

        @Volatile
        var usingGyroscope: Boolean = false
            private set

        private val stateListeners = CopyOnWriteArraySet<() -> Unit>()
        private val telemetryListeners = CopyOnWriteArraySet<(ChopDetector.Telemetry) -> Unit>()

        fun addStateListener(listener: () -> Unit) {
            stateListeners.add(listener)
        }

        fun removeStateListener(listener: () -> Unit) {
            stateListeners.remove(listener)
        }

        fun addTelemetryListener(listener: (ChopDetector.Telemetry) -> Unit) {
            telemetryListeners.add(listener)
        }

        fun removeTelemetryListener(listener: (ChopDetector.Telemetry) -> Unit) {
            telemetryListeners.remove(listener)
        }

        private fun notifyStateListeners() {
            for (listener in stateListeners) {
                listener.invoke()
            }
        }

        fun hasMotionSensor(context: Context): Boolean {
            val sm = context.applicationContext.getSystemService(SENSOR_SERVICE) as SensorManager
            return sm.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION) != null ||
                sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null
        }

        fun hasSignificantMotionSensor(context: Context): Boolean {
            val sm = context.applicationContext.getSystemService(SENSOR_SERVICE) as SensorManager
            return sm.getDefaultSensor(Sensor.TYPE_SIGNIFICANT_MOTION) != null
        }

        fun hasProximitySensor(context: Context): Boolean {
            val sm = context.applicationContext.getSystemService(SENSOR_SERVICE) as SensorManager
            return sm.getDefaultSensor(Sensor.TYPE_PROXIMITY) != null
        }

        internal fun shouldListenMotion(
            screenOn: Boolean,
            torchOn: Boolean,
            powerMode: PowerMode,
            inSmartWakeWindow: Boolean
        ): Boolean = when {
            screenOn -> true
            torchOn -> true
            powerMode == PowerMode.ALWAYS_ON -> true
            powerMode == PowerMode.SMART_WAKE && inSmartWakeWindow -> true
            else -> false
        }

        internal fun computeWakeLockTimeoutMs(
            screenOn: Boolean,
            torchOn: Boolean,
            powerMode: PowerMode,
            autoShutoffMs: Long,
            smartWakeRemainingMs: Long
        ): Long = when {
            screenOn -> 0L
            powerMode == PowerMode.ALWAYS_ON -> ALWAYS_ON_WAKELOCK_MS
            torchOn -> if (autoShutoffMs > 0L) autoShutoffMs + 10_000L else TORCH_ACTIVE_WAKELOCK_MS
            powerMode == PowerMode.SMART_WAKE && smartWakeRemainingMs > 0L ->
                smartWakeRemainingMs.coerceAtLeast(500L) + 500L
            else -> 0L
        }

        internal fun isPocketGuardBlocked(
            pocketGuardEnabled: Boolean,
            hasProximitySensor: Boolean,
            isProximityNear: Boolean,
            proximityRegistered: Boolean,
            proximityReadingReceived: Boolean,
            elapsedSinceProximityRegMs: Long
        ): Boolean {
            if (!pocketGuardEnabled || !hasProximitySensor) return false
            if (isProximityNear) return true
            return proximityRegistered &&
                !proximityReadingReceived &&
                elapsedSinceProximityRegMs in 0L until PROXIMITY_INITIAL_SETTLE_MS
        }

        fun start(context: Context): Boolean {
            if (!hasMotionSensor(context)) {
                Prefs.setServiceEnabled(context, false)
                return false
            }
            val intent = Intent(context, ChopListenerService::class.java).setAction(ACTION_START)
            return try {
                ContextCompat.startForegroundService(context, intent)
                true
            } catch (_: RuntimeException) {
                false
            }
        }

        fun stop(context: Context) {
            Prefs.setServiceEnabled(context, false)
            context.stopService(Intent(context, ChopListenerService::class.java))
        }

        fun refreshConfig(context: Context) {
            if (!isRunning) return
            val intent = Intent(context, ChopListenerService::class.java).setAction(ACTION_REFRESH_CONFIG)
            try {
                context.startService(intent)
            } catch (_: RuntimeException) {
            }
        }
    }

    private lateinit var sensorManager: SensorManager
    private lateinit var powerManager: PowerManager
    private lateinit var torchController: TorchController

    private var motionSensor: Sensor? = null
    private var gyroSensor: Sensor? = null
    private var significantMotion: Sensor? = null
    private var proximitySensor: Sensor? = null

    private var wakeLock: PowerManager.WakeLock? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val chopDetector = ChopDetector()

    private var motionRegistered = false
    private var gyroRegistered = false
    private var proximityRegistered = false
    private var sigMotionArmed = false
    private var smartWakeActiveUntilMs = 0L
    private var isProximityNear = false
    private var proximityReadingReceived = false
    private var proximityRegisteredAtMs = 0L
    private var isScreenOn = true
    private var lastMotionSampleMs = 0L
    private var lastTelemetryDispatchMs = 0L

    private val smartWakeTimeoutRunnable = Runnable {
        smartWakeActiveUntilMs = 0L
        updateSensorSubscriptions()
    }

    private val torchStateListener: (Boolean) -> Unit = { enabled ->
        if (enabled) {
            smartWakeActiveUntilMs = 0L
            mainHandler.removeCallbacks(smartWakeTimeoutRunnable)
        }
        if (motionRegistered && lastMotionSampleMs > 0L) {
            chopDetector.suppressFor(lastMotionSampleMs, HAPTIC_SUPPRESS_MS)
        }
        if (isRunning) {
            updateSensorSubscriptions()
        }
        notifyStateListeners()
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_ON -> {
                    isScreenOn = true
                    smartWakeActiveUntilMs = 0L
                    mainHandler.removeCallbacks(smartWakeTimeoutRunnable)
                    updateSensorSubscriptions()
                }
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenOn = false
                    smartWakeActiveUntilMs = 0L
                    mainHandler.removeCallbacks(smartWakeTimeoutRunnable)
                    updateSensorSubscriptions()
                }
            }
        }
    }

    private val triggerListener = object : TriggerEventListener() {
        override fun onTrigger(event: TriggerEvent?) {
            sigMotionArmed = false
            if (!isRunning) return
            if (!isScreenOn && Prefs.getPowerMode(this@ChopListenerService) == PowerMode.SMART_WAKE) {
                smartWakeActiveUntilMs = SystemClock.elapsedRealtime() + SMART_WAKE_WINDOW_MS
                mainHandler.removeCallbacks(smartWakeTimeoutRunnable)
                mainHandler.postDelayed(smartWakeTimeoutRunnable, SMART_WAKE_WINDOW_MS)
                updateSensorSubscriptions()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        sensorManager = getSystemService(SENSOR_SERVICE) as SensorManager
        powerManager = getSystemService(POWER_SERVICE) as PowerManager

        val linear = sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
        if (linear != null) {
            motionSensor = linear
            usingLinearAcceleration = true
        } else {
            motionSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            usingLinearAcceleration = false
        }

        gyroSensor = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
        usingGyroscope = gyroSensor != null
        chopDetector.requireGyro = usingGyroscope

        significantMotion = sensorManager.getDefaultSensor(Sensor.TYPE_SIGNIFICANT_MOTION)
        proximitySensor = sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY)

        wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Hachazo:MotionWake").apply {
            setReferenceCounted(false)
        }

        torchController = TorchController.getInstance(this)
        torchController.addListener(torchStateListener)

        ensureListenerChannel(this)
        registerScreenReceiver()
        isScreenOn = powerManager.isInteractive
        applyPreferences()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return when (intent?.action) {
            ACTION_STOP -> {
                Prefs.setServiceEnabled(this, false)
                stopSelf()
                START_NOT_STICKY
            }
            ACTION_REFRESH_CONFIG, null -> {
                if (!Prefs.isServiceEnabled(this) || motionSensor == null) {
                    stopSelf()
                    START_NOT_STICKY
                } else {
                    startOrRefreshForeground(persistEnabled = false)
                }
            }
            else -> {
                if (motionSensor == null) {
                    Prefs.setServiceEnabled(this, false)
                    stopSelf()
                    START_NOT_STICKY
                } else {
                    startOrRefreshForeground(persistEnabled = true)
                }
            }
        }
    }

    private fun startOrRefreshForeground(persistEnabled: Boolean): Int {
        if (!ensureForeground()) return START_NOT_STICKY
        if (persistEnabled) {
            Prefs.setServiceEnabled(this, true)
        }
        applyPreferences()
        updateSensorSubscriptions()
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        mainHandler.removeCallbacks(smartWakeTimeoutRunnable)
        unregisterMotionSensors()
        unregisterProximity()
        cancelSignificantMotion()
        releaseWakeLock()
        try {
            unregisterReceiver(screenReceiver)
        } catch (_: Exception) {
        }
        torchController.removeListener(torchStateListener)
        notifyStateListeners()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onSensorChanged(event: SensorEvent) {
        val sampleMs = event.timestamp / 1_000_000L
        when (event.sensor.type) {
            Sensor.TYPE_PROXIMITY -> {
                val maxRange = event.sensor.maximumRange
                val nearCutoff = minOf(maxRange * 0.8f, PROXIMITY_NEAR_CM)
                proximityReadingReceived = true
                isProximityNear = maxRange > 0f && event.values[0] < nearCutoff
            }
            Sensor.TYPE_GYROSCOPE -> {
                chopDetector.onGyroSample(
                    event.values[0],
                    event.values[1],
                    event.values[2],
                    sampleMs
                )
            }
            Sensor.TYPE_LINEAR_ACCELERATION, Sensor.TYPE_ACCELEROMETER -> {
                lastMotionSampleMs = sampleMs
                val triggered = if (event.sensor.type == Sensor.TYPE_LINEAR_ACCELERATION) {
                    chopDetector.onLinearSample(
                        event.values[0],
                        event.values[1],
                        event.values[2],
                        sampleMs
                    )
                } else {
                    chopDetector.onAccelerometerSample(
                        event.values[0],
                        event.values[1],
                        event.values[2],
                        sampleMs
                    )
                }

                if (telemetryListeners.isNotEmpty() && (triggered || sampleMs - lastTelemetryDispatchMs >= 50L)) {
                    lastTelemetryDispatchMs = sampleMs
                    val snapshot = chopDetector.lastTelemetry
                    for (listener in telemetryListeners) {
                        listener.invoke(snapshot)
                    }
                }

                if (triggered) {
                    handleChopDetected()
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun handleChopDetected() {
        val currentlyOn = torchController.isTorchOn
        if (!currentlyOn && isPocketBlocked()) {
            return
        }

        val nextState = !currentlyOn
        if (torchController.setTorch(nextState)) {
            HapticHelper.vibrateToggle(this, nextState)
        }
    }

    private fun isPocketBlocked(): Boolean = isPocketGuardBlocked(
        pocketGuardEnabled = Prefs.isPocketGuardEnabled(this),
        hasProximitySensor = proximitySensor != null,
        isProximityNear = isProximityNear,
        proximityRegistered = proximityRegistered,
        proximityReadingReceived = proximityReadingReceived,
        elapsedSinceProximityRegMs = SystemClock.elapsedRealtime() - proximityRegisteredAtMs
    )

    private fun ensureForeground(): Boolean {
        if (isRunning) return true
        return try {
            val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), fgsType)
            isRunning = true
            notifyStateListeners()
            true
        } catch (_: RuntimeException) {
            isRunning = false
            stopSelf()
            false
        }
    }

    private fun applyPreferences() {
        val sens = Prefs.getSensitivity(this)
        chopDetector.thresholdXMs2 = sens.thresholdXMs2
        chopDetector.minGyroZRadS = sens.minGyroZRadS
    }

    private fun updateSensorSubscriptions() {
        val screenOn = isScreenOn
        val torchOn = torchController.isTorchOn
        val powerMode = Prefs.getPowerMode(this)
        val nowElapsed = SystemClock.elapsedRealtime()
        val smartWakeRemainingMs = (smartWakeActiveUntilMs - nowElapsed).coerceAtLeast(0L)
        val inSmartWakeWindow = smartWakeRemainingMs > 0L

        val listenMotion = shouldListenMotion(
            screenOn = screenOn,
            torchOn = torchOn,
            powerMode = powerMode,
            inSmartWakeWindow = inSmartWakeWindow
        )

        if (listenMotion) {
            cancelSignificantMotion()
            registerMotionSensors()
            if (Prefs.isPocketGuardEnabled(this) && !torchOn) {
                registerProximity()
            } else {
                unregisterProximity()
            }
        } else {
            unregisterMotionSensors()
            unregisterProximity()
            if (!screenOn && powerMode == PowerMode.SMART_WAKE && significantMotion != null) {
                armSignificantMotion()
            } else {
                cancelSignificantMotion()
            }
        }

        // Single source of truth for WakeLock ownership
        val wakeLockTimeoutMs = computeWakeLockTimeoutMs(
            screenOn = screenOn,
            torchOn = torchOn,
            powerMode = powerMode,
            autoShutoffMs = Prefs.getAutoShutoff(this).durationMs,
            smartWakeRemainingMs = smartWakeRemainingMs
        )
        if (wakeLockTimeoutMs > 0L) {
            acquireTimedWakeLock(wakeLockTimeoutMs)
        } else {
            releaseWakeLock()
        }
    }

    private fun registerMotionSensors() {
        val sensor = motionSensor ?: return
        if (!motionRegistered) {
            chopDetector.reset()
            motionRegistered = sensorManager.registerListener(
                this,
                sensor,
                MOTION_SAMPLING_US
            )
        }
        val gyro = gyroSensor
        if (gyro != null && !gyroRegistered) {
            gyroRegistered = sensorManager.registerListener(
                this,
                gyro,
                MOTION_SAMPLING_US
            )
        }
        val gyroActive = gyro != null && gyroRegistered
        chopDetector.requireGyro = gyroActive
        if (usingGyroscope != gyroActive) {
            usingGyroscope = gyroActive
            notifyStateListeners()
        }
    }

    private fun unregisterMotionSensors() {
        if (motionRegistered) {
            sensorManager.unregisterListener(this, motionSensor)
            motionRegistered = false
        }
        if (gyroRegistered) {
            sensorManager.unregisterListener(this, gyroSensor)
            gyroRegistered = false
        }
        lastMotionSampleMs = 0L
    }

    private fun registerProximity() {
        val sensor = proximitySensor ?: return
        if (!proximityRegistered) {
            proximityReadingReceived = false
            proximityRegisteredAtMs = SystemClock.elapsedRealtime()
            proximityRegistered = sensorManager.registerListener(
                this,
                sensor,
                SensorManager.SENSOR_DELAY_FASTEST
            )
        }
    }

    private fun unregisterProximity() {
        if (proximityRegistered) {
            sensorManager.unregisterListener(this, proximitySensor)
            proximityRegistered = false
        }
        proximityReadingReceived = false
        isProximityNear = false
    }

    private fun armSignificantMotion() {
        val sensor = significantMotion ?: return
        if (!sigMotionArmed) {
            sigMotionArmed = sensorManager.requestTriggerSensor(triggerListener, sensor)
        }
    }

    private fun cancelSignificantMotion() {
        val sensor = significantMotion ?: return
        if (sigMotionArmed) {
            sensorManager.cancelTriggerSensor(triggerListener, sensor)
            sigMotionArmed = false
        }
    }

    private fun acquireTimedWakeLock(timeoutMs: Long) {
        wakeLock?.acquire(timeoutMs)
    }

    private fun releaseWakeLock() {
        wakeLock?.let { wl ->
            if (wl.isHeld) {
                try {
                    wl.release()
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun registerScreenReceiver() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(screenReceiver, filter)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, ChopListenerService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, LISTENER_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile_torch)
            .setContentTitle(getString(R.string.notif_listener_title))
            .setContentText(getString(R.string.notif_listener_text))
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.notif_listener_action_stop), stopIntent)
            .build()
    }
}
