package com.hachazo.app.torch

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.quicksettings.TileService
import androidx.annotation.MainThread
import com.hachazo.app.data.Prefs
import com.hachazo.app.receiver.TorchActionReceiver
import com.hachazo.app.service.TorchTileService
import com.hachazo.app.util.HapticHelper
import com.hachazo.app.util.TorchNotification
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.math.roundToInt

class TorchController private constructor(context: Context) {

    companion object {
        private const val REQ_AUTO_SHUTOFF = 12
        private const val PENDING_TORCH_ON_GRACE_MS = 500L

        @Volatile
        private var instance: TorchController? = null

        fun getInstance(context: Context): TorchController =
            instance ?: synchronized(this) {
                instance ?: TorchController(context.applicationContext).also { instance = it }
            }

        fun percentToStrengthLevel(percent: Int, maxStrengthLevel: Int): Int {
            if (maxStrengthLevel <= 1) return 1
            val clamped = percent.coerceIn(10, 100)
            return ((clamped / 100.0) * maxStrengthLevel).roundToInt().coerceIn(1, maxStrengthLevel)
        }

        internal fun shouldIgnoreStaleOffCallback(
            nowElapsedMs: Long,
            pendingTorchOnUntilMs: Long
        ): Boolean = pendingTorchOnUntilMs > 0L && nowElapsedMs < pendingTorchOnUntilMs
    }

    private val appContext = context.applicationContext
    private val cameraManager = appContext.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val cameraId: String? = findTorchCameraId()
    private val listeners = CopyOnWriteArraySet<(Boolean) -> Unit>()

    val maxStrengthLevel: Int = queryMaxStrengthLevel()
    val supportsBrightness: Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && maxStrengthLevel > 1

    @Volatile
    var isTorchOn: Boolean = false
        private set

    @Volatile
    var hasSyncedState: Boolean = false
        private set

    @Volatile
    private var pendingTorchOnUntilMs: Long = 0L

    private var registered = false

    private val autoShutoffRunnable = Runnable {
        if (isTorchOn && setTorch(false)) {
            HapticHelper.vibrateToggle(appContext, false)
        }
    }

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(camId: String, enabled: Boolean) {
            if (camId != cameraId) return
            if (enabled) {
                pendingTorchOnUntilMs = 0L
            } else if (shouldIgnoreStaleOffCallback(SystemClock.elapsedRealtime(), pendingTorchOnUntilMs)) {
                return
            }
            val wasOn = isTorchOn
            val changed = !hasSyncedState || wasOn != enabled
            isTorchOn = enabled
            hasSyncedState = true
            if (enabled) {
                if (changed) {
                    scheduleAutoShutoff()
                }
            } else {
                cancelAutoShutoff()
            }
            if (changed) {
                TorchNotification.sync(appContext, enabled)
                requestTileUpdate()
                dispatchStateChanged(enabled)
            }
            updateCallbackRegistration()
        }

        override fun onTorchModeUnavailable(camId: String) {
            if (camId != cameraId) return
            pendingTorchOnUntilMs = 0L
            val changed = !hasSyncedState || isTorchOn
            isTorchOn = false
            hasSyncedState = true
            cancelAutoShutoff()
            if (changed) {
                TorchNotification.sync(appContext, false)
                requestTileUpdate()
                dispatchStateChanged(false)
            }
            updateCallbackRegistration()
        }
    }

    fun hasTorch(): Boolean = cameraId != null

    @MainThread
    fun addListener(listener: (Boolean) -> Unit) {
        listeners.add(listener)
        updateCallbackRegistration()
    }

    @MainThread
    fun removeListener(listener: (Boolean) -> Unit) {
        listeners.remove(listener)
        updateCallbackRegistration()
    }

    @MainThread
    fun toggleTorch(): Boolean = setTorch(!isTorchOn)

    @MainThread
    fun setTorch(
        enabled: Boolean,
        brightnessPercent: Int = Prefs.getBrightnessPercent(appContext)
    ): Boolean {
        val id = cameraId ?: return false
        val previousOn = isTorchOn
        val wasSynced = hasSyncedState

        val applied = try {
            if (enabled && supportsBrightness && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val level = percentToStrengthLevel(brightnessPercent)
                cameraManager.turnOnTorchWithStrengthLevel(id, level)
            } else {
                cameraManager.setTorchMode(id, enabled)
            }
            true
        } catch (_: Exception) {
            // Fallback to plain setTorchMode if strength level fails on a specific device
            if (enabled) {
                try {
                    cameraManager.setTorchMode(id, true)
                    true
                } catch (_: Exception) {
                    false
                }
            } else {
                false
            }
        }

        if (!applied) return false

        isTorchOn = enabled
        pendingTorchOnUntilMs = if (enabled && (!wasSynced || !previousOn)) {
            SystemClock.elapsedRealtime() + PENDING_TORCH_ON_GRACE_MS
        } else if (!enabled) {
            0L
        } else {
            pendingTorchOnUntilMs
        }
        hasSyncedState = true
        updateCallbackRegistration()

        if (enabled) {
            if (!wasSynced || !previousOn) {
                scheduleAutoShutoff()
            }
        } else {
            cancelAutoShutoff()
        }

        if (!wasSynced || previousOn != enabled) {
            TorchNotification.sync(appContext, enabled)
            requestTileUpdate()
            dispatchStateChanged(enabled)
        }
        return true
    }

    @MainThread
    fun applyLiveBrightness(brightnessPercent: Int): Boolean {
        if (!isTorchOn || !supportsBrightness) return false
        return setTorch(true, brightnessPercent)
    }

    @MainThread
    fun rescheduleAutoShutoff() {
        if (isTorchOn) {
            scheduleAutoShutoff()
        } else {
            cancelAutoShutoff()
        }
    }

    fun percentToStrengthLevel(percent: Int): Int =
        Companion.percentToStrengthLevel(percent, maxStrengthLevel)

    fun requestTileUpdate() {
        try {
            TileService.requestListeningState(
                appContext,
                ComponentName(appContext, TorchTileService::class.java)
            )
        } catch (_: Exception) {
        }
    }

    private fun scheduleAutoShutoff() {
        cancelAutoShutoff()
        val delayMs = Prefs.getAutoShutoff(appContext).durationMs
        if (delayMs > 0L) {
            mainHandler.postDelayed(autoShutoffRunnable, delayMs)
            val pendingIntent = autoShutoffPendingIntent(createIfMissing = true) ?: return
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + delayMs,
                pendingIntent
            )
        }
    }

    private fun cancelAutoShutoff() {
        mainHandler.removeCallbacks(autoShutoffRunnable)
        val existing = autoShutoffPendingIntent(createIfMissing = false)
        if (existing != null) {
            alarmManager.cancel(existing)
            existing.cancel()
        }
    }

    private fun autoShutoffPendingIntent(createIfMissing: Boolean): PendingIntent? {
        val flags = PendingIntent.FLAG_IMMUTABLE or if (createIfMissing) {
            PendingIntent.FLAG_UPDATE_CURRENT
        } else {
            PendingIntent.FLAG_NO_CREATE
        }
        return PendingIntent.getBroadcast(
            appContext,
            REQ_AUTO_SHUTOFF,
            Intent(appContext, TorchActionReceiver::class.java)
                .setAction(TorchActionReceiver.ACTION_AUTO_SHUTOFF),
            flags
        )
    }

    private fun dispatchStateChanged(enabled: Boolean) {
        for (listener in listeners) {
            listener.invoke(enabled)
        }
    }

    @Synchronized
    private fun updateCallbackRegistration() {
        val shouldRegister = cameraId != null && (listeners.isNotEmpty() || isTorchOn)
        if (shouldRegister && !registered) {
            cameraManager.registerTorchCallback(torchCallback, mainHandler)
            registered = true
        } else if (!shouldRegister) {
            if (registered) {
                cameraManager.unregisterTorchCallback(torchCallback)
                registered = false
            }
            hasSyncedState = false
        }
    }

    private fun queryMaxStrengthLevel(): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return 1
        val id = cameraId ?: return 1
        return try {
            val chars = cameraManager.getCameraCharacteristics(id)
            chars.get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) ?: 1
        } catch (_: Exception) {
            1
        }
    }

    private fun findTorchCameraId(): String? {
        return try {
            var fallbackId: String? = null
            for (id in cameraManager.cameraIdList) {
                val chars = cameraManager.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                if (!hasFlash) continue
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                if (facing == CameraCharacteristics.LENS_FACING_BACK) {
                    return id
                }
                if (fallbackId == null) {
                    fallbackId = id
                }
            }
            fallbackId
        } catch (_: Exception) {
            null
        }
    }
}
