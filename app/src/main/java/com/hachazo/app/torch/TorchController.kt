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
import kotlin.math.roundToInt

class TorchController(
    context: Context,
    private val onTorchStateChanged: ((Boolean) -> Unit)? = null
) {
    private val appContext = context.applicationContext
    private val cameraManager = appContext.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val cameraId: String? = findFlashCameraId()

    val maxStrengthLevel: Int = queryMaxStrengthLevel()
    val supportsBrightness: Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && maxStrengthLevel > 1

    @Volatile
    var isTorchOn: Boolean = false
        private set

    private var registered = false

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(camId: String, enabled: Boolean) {
            if (camId == cameraId) {
                isTorchOn = enabled
                TorchNotification.sync(appContext, enabled)
                requestTileUpdate()
                onTorchStateChanged?.invoke(enabled)
            }
        }

        override fun onTorchModeUnavailable(camId: String) {
            if (camId == cameraId) {
                isTorchOn = false
                TorchNotification.sync(appContext, false)
                requestTileUpdate()
                onTorchStateChanged?.invoke(false)
            }
        }
    }

    fun hasFlash(): Boolean = cameraId != null

    fun register() {
        if (!registered && cameraId != null) {
            cameraManager.registerTorchCallback(torchCallback, mainHandler)
            registered = true
        }
    }

    fun unregister() {
        if (registered) {
            cameraManager.unregisterTorchCallback(torchCallback)
            registered = false
        }
    }

    fun toggleTorch(): Boolean = setTorch(!isTorchOn)

    fun setTorch(enabled: Boolean, brightnessPercent: Int = Prefs.getBrightnessPercent(appContext)): Boolean {
        val id = cameraId ?: return false
        return try {
            if (enabled && supportsBrightness && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val level = percentToStrengthLevel(brightnessPercent)
                cameraManager.turnOnTorchWithStrengthLevel(id, level)
            } else {
                cameraManager.setTorchMode(id, enabled)
            }
            isTorchOn = enabled
            TorchNotification.sync(appContext, enabled)
            requestTileUpdate()
            true
        } catch (_: Exception) {
            // Fallback to plain setTorchMode if strength level fails on a specific device
            if (enabled) {
                try {
                    cameraManager.setTorchMode(id, true)
                    isTorchOn = true
                    TorchNotification.sync(appContext, true)
                    requestTileUpdate()
                    true
                } catch (_: Exception) {
                    false
                }
            } else {
                false
            }
        }
    }

    fun applyLiveBrightness(brightnessPercent: Int): Boolean {
        if (!isTorchOn || !supportsBrightness) return false
        return setTorch(true, brightnessPercent)
    }

    fun percentToStrengthLevel(percent: Int): Int {
        if (maxStrengthLevel <= 1) return 1
        val clamped = percent.coerceIn(10, 100)
        return ((clamped / 100.0) * maxStrengthLevel).roundToInt().coerceIn(1, maxStrengthLevel)
    }

    private fun requestTileUpdate() {
        try {
            TileService.requestListeningState(
                appContext,
                ComponentName(appContext, TorchTileService::class.java)
            )
        } catch (_: Exception) {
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

    private fun findFlashCameraId(): String? {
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
