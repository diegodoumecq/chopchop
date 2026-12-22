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

class ChopLightService : Service(), SensorEventListener {

    companion object {
        const val ACTION_START = "com.hachazo.app.action.START"
        const val ACTION_STOP = "com.hachazo.app.action.STOP"
        const val ACTION_TOGGLE_TORCH = "com.hachazo.app.action.TOGGLE_TORCH"
        const val ACTION_REFRESH_CONFIG = "com.hachazo.app.action.REFRESH_CONFIG"

        const val LISTENER_CHANNEL_ID = "hachazo_listener_v1"
        private const val NOTIFICATION_ID = 1001
        private const val MOTION_SAMPLING_US = 10_000 // 100 Hz for sharp accel->brake chop capture
        private const val SMART_WAKE_WINDOW_MS = 8_000L
        private const val TORCH_ACTIVE_WAKELOCK_MS = 10 * 60 * 1000L
        private const val ALWAYS_ON_WAKELOCK_MS = 12 * 60 * 60 * 1000L
        private const val HAPTIC_SUPPRESS_MS = 350L
        private const val PROXIMITY_NEAR_CM = 5.0f

        fun ensureListenerChannel(context: Context) {
            val appCtx = context.applicationContext
            val nm = appCtx.getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                LISTENER_CHANNEL_ID,
                appCtx.getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = appCtx.getString(R.string.notif_channel_desc)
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

        @Volatile
        private var stateListener: (() -> Unit)? = null

        @Volatile
        private var telemetryListener: ((ChopDetector.Telemetry) -> Unit)? = null

        fun setStateListener(listener: (() -> Unit)?) {
            stateListener = listener
        }

        fun setTelemetryListener(listener: ((ChopDetector.Telemetry) -> Unit)?) {
            telemetryListener = listener
        }

        fun start(context: Context) {
            val intent = Intent(context, ChopLightService::class.java).setAction(ACTION_START)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, ChopLightService::class.java).setAction(ACTION_STOP)
            context.startService(intent)
        }

        fun refreshConfig(context: Context) {
            if (!isRunning) return
            val intent = Intent(context, ChopLightService::class.java).setAction(ACTION_REFRESH_CONFIG)
            context.startService(intent)
        }
    }

    private lateinit var sensorManager: SensorManager
    private lateinit var powerManager: PowerManager
    private lateinit var notificationManager: NotificationManager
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
    private var isScreenOn = true
    private var lastTelemetryDispatchMs = 0L

    private val smartWakeTimeoutRunnable = Runnable {
        smartWakeActiveUntilMs = 0L
        releaseWakeLock()
        updateSensorSubscriptions()
    }

    private val autoShutoffRunnable = Runnable {
        if (torchController.isTorchOn) {
            torchController.setTorch(false)
            HapticHelper.vibrateToggle(this, false)
            updateNotification()
            stateListener?.invoke()
            updateSensorSubscriptions()
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_ON -> {
                    isScreenOn = true
                    smartWakeActiveUntilMs = 0L
                    mainHandler.removeCallbacks(smartWakeTimeoutRunnable)
                    releaseWakeLock()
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
            if (!isScreenOn && Prefs.getPowerMode(this@ChopLightService) == PowerMode.SMART_WAKE) {
                acquireTimedWakeLock(SMART_WAKE_WINDOW_MS + 500L)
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
        isScreenOn = powerManager.isInteractive
        notificationManager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager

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

        torchController = TorchController(this) { enabled ->
            if (enabled) {
                scheduleAutoShutoff()
            } else {
                cancelAutoShutoff()
            }
            if (isRunning) {
                updateNotification()
                updateSensorSubscriptions()
            }
            stateListener?.invoke()
        }
        torchController.register()

        createNotificationChannel()
        registerScreenReceiver()
        applyPreferences()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                Prefs.setServiceEnabled(this, false)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_TORCH -> {
                ensureForeground()
                val next = !torchController.isTorchOn
                if (torchController.setTorch(next)) {
                    chopDetector.suppressFor(SystemClock.elapsedRealtime(), HAPTIC_SUPPRESS_MS)
                    HapticHelper.vibrateToggle(this, next)
                    if (next) scheduleAutoShutoff() else cancelAutoShutoff()
                }
                updateNotification()
                updateSensorSubscriptions()
                return START_STICKY
            }
            ACTION_REFRESH_CONFIG -> {
                ensureForeground()
                applyPreferences()
                if (torchController.isTorchOn) {
                    torchController.applyLiveBrightness(Prefs.getBrightnessPercent(this))
                    scheduleAutoShutoff()
                }
                updateSensorSubscriptions()
                return START_STICKY
            }
            else -> {
                Prefs.setServiceEnabled(this, true)
                ensureForeground()
                applyPreferences()
                updateSensorSubscriptions()
                return START_STICKY
            }
        }
    }

    override fun onDestroy() {
        isRunning = false
        mainHandler.removeCallbacks(smartWakeTimeoutRunnable)
        cancelAutoShutoff()
        unregisterMotionSensors()
        unregisterProximity()
        cancelSignificantMotion()
        releaseWakeLock()
        try {
            unregisterReceiver(screenReceiver)
        } catch (_: Exception) {
        }
        torchController.unregister()
        stateListener?.invoke()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onSensorChanged(event: SensorEvent) {
        val sampleMs = event.timestamp / 1_000_000L
        when (event.sensor.type) {
            Sensor.TYPE_PROXIMITY -> {
                val maxRange = event.sensor.maximumRange
                val nearCutoff = minOf(maxRange * 0.8f, PROXIMITY_NEAR_CM)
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

                val listener = telemetryListener
                if (listener != null && (triggered || sampleMs - lastTelemetryDispatchMs >= 50L)) {
                    lastTelemetryDispatchMs = sampleMs
                    listener.invoke(chopDetector.lastTelemetry)
                }

                if (triggered) {
                    handleHachazo(sampleMs)
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun handleHachazo(sampleMs: Long) {
        val currentlyOn = torchController.isTorchOn
        if (!currentlyOn && Prefs.isPocketGuard(this) && isProximityNear) {
            return
        }

        val nextState = !currentlyOn
        if (torchController.setTorch(nextState)) {
            chopDetector.suppressFor(sampleMs, HAPTIC_SUPPRESS_MS)
            HapticHelper.vibrateToggle(this, nextState)
            if (nextState) {
                scheduleAutoShutoff()
            } else {
                cancelAutoShutoff()
            }
            updateNotification()
            stateListener?.invoke()

            if (nextState && !isScreenOn && Prefs.getPowerMode(this) != PowerMode.ALWAYS_ON) {
                smartWakeActiveUntilMs = 0L
                mainHandler.removeCallbacks(smartWakeTimeoutRunnable)
                val lockMs = maxOf(TORCH_ACTIVE_WAKELOCK_MS, Prefs.getAutoShutoff(this).durationMs + 5_000L)
                acquireTimedWakeLock(lockMs)
            } else if (!nextState && !isScreenOn && Prefs.getPowerMode(this) != PowerMode.ALWAYS_ON) {
                smartWakeActiveUntilMs = 0L
                mainHandler.removeCallbacks(smartWakeTimeoutRunnable)
                releaseWakeLock()
            }
            updateSensorSubscriptions()
        }
    }

    private fun scheduleAutoShutoff() {
        cancelAutoShutoff()
        val delayMs = Prefs.getAutoShutoff(this).durationMs
        if (delayMs > 0L) {
            mainHandler.postDelayed(autoShutoffRunnable, delayMs)
        }
    }

    private fun cancelAutoShutoff() {
        mainHandler.removeCallbacks(autoShutoffRunnable)
    }

    private fun ensureForeground() {
        if (!isRunning) {
            val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), fgsType)
            isRunning = true
            stateListener?.invoke()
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
        val inSmartWakeWindow = SystemClock.elapsedRealtime() < smartWakeActiveUntilMs

        val shouldListenMotion = when {
            screenOn -> true
            torchOn -> true
            powerMode == PowerMode.ALWAYS_ON -> true
            powerMode == PowerMode.SMART_WAKE && inSmartWakeWindow -> true
            else -> false
        }

        if (shouldListenMotion) {
            cancelSignificantMotion()
            registerMotionSensors()
            if (Prefs.isPocketGuard(this) && !torchOn) {
                registerProximity()
            } else {
                unregisterProximity()
                isProximityNear = false
            }
            if (!screenOn && powerMode == PowerMode.ALWAYS_ON) {
                acquireTimedWakeLock(ALWAYS_ON_WAKELOCK_MS)
            }
        } else {
            unregisterMotionSensors()
            unregisterProximity()
            isProximityNear = false
            releaseWakeLock()
            if (!screenOn && powerMode == PowerMode.SMART_WAKE && significantMotion != null) {
                armSignificantMotion()
            } else {
                cancelSignificantMotion()
            }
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
    }

    private fun registerProximity() {
        val sensor = proximitySensor ?: return
        if (!proximityRegistered) {
            proximityRegistered = sensorManager.registerListener(
                this,
                sensor,
                SensorManager.SENSOR_DELAY_NORMAL
            )
        }
    }

    private fun unregisterProximity() {
        if (proximityRegistered) {
            sensorManager.unregisterListener(this, proximitySensor)
            proximityRegistered = false
        }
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

    private fun createNotificationChannel() {
        ensureListenerChannel(this)
    }

    private fun updateNotification() {
        notificationManager.notify(NOTIFICATION_ID, buildNotification())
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
            Intent(this, ChopLightService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, LISTENER_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile_torch)
            .setContentTitle(getString(R.string.notif_title_active))
            .setContentText(getString(R.string.notif_text_waiting))
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.notif_action_stop), stopIntent)
            .build()
    }
}
