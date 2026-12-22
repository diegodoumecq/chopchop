package com.hachazo.app.torch

import android.content.ComponentName
import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.TileService
import com.hachazo.app.data.Prefs
import com.hachazo.app.service.TorchTileService
import com.hachazo.app.util.TorchNotification
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.math.roundToInt

class TorchController private constructor(context: Context) {

    companion object {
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
    }

    private val appContext = context.applicationContext
    private val cameraManager = appContext.getSystemService(Context.CAMERA_SERVICE) as CameraManager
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

    private var registered = false

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(camId: String, enabled: Boolean) {
            if (camId != cameraId) return
            val changed = !hasSyncedState || isTorchOn != enabled
            isTorchOn = enabled
            hasSyncedState = true
            if (changed) {
                TorchNotification.sync(appContext, enabled)
                requestTileUpdate()
                dispatchStateChanged(enabled)
            }
            updateCallbackRegistration()
        }

        override fun onTorchModeUnavailable(camId: String) {
            if (camId != cameraId) return
            val changed = !hasSyncedState || isTorchOn
            isTorchOn = false
            hasSyncedState = true
            if (changed) {
                TorchNotification.sync(appContext, false)
                requestTileUpdate()
                dispatchStateChanged(false)
            }
            updateCallbackRegistration()
        }
    }

    fun hasTorch(): Boolean = cameraId != null

    fun addListener(listener: (Boolean) -> Unit) {
        listeners.add(listener)
        updateCallbackRegistration()
    }

    fun removeListener(listener: (Boolean) -> Unit) {
        listeners.remove(listener)
        updateCallbackRegistration()
    }

    fun toggleTorch(): Boolean = setTorch(!isTorchOn)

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
        hasSyncedState = true
        updateCallbackRegistration()

        if (!wasSynced || previousOn != enabled) {
            TorchNotification.sync(appContext, enabled)
            requestTileUpdate()
            dispatchStateChanged(enabled)
        }
        return true
    }

    fun applyLiveBrightness(brightnessPercent: Int): Boolean {
        if (!isTorchOn || !supportsBrightness) return false
        return setTorch(true, brightnessPercent)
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
        } else if (!shouldRegister && registered) {
            cameraManager.unregisterTorchCallback(torchCallback)
            registered = false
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
