package com.hachazo.app.data

import android.content.Context
import android.content.SharedPreferences

enum class Sensitivity(val thresholdXMs2: Float, val minGyroZRadS: Float) {
    LOW(thresholdXMs2 = 21.0f, minGyroZRadS = 4.0f),
    MEDIUM(thresholdXMs2 = 15.0f, minGyroZRadS = 3.0f),
    HIGH(thresholdXMs2 = 11.0f, minGyroZRadS = 2.2f);

    companion object {
        fun fromName(name: String?): Sensitivity =
            entries.firstOrNull { it.name == name } ?: MEDIUM
    }
}

enum class PowerMode {
    SMART_WAKE,
    SCREEN_ON_ONLY,
    ALWAYS_ON;

    companion object {
        fun fromName(name: String?): PowerMode =
            entries.firstOrNull { it.name == name } ?: SMART_WAKE
    }
}

enum class AutoShutoff(val durationMs: Long) {
    OFF(0L),
    TWO_MIN(2 * 60_000L),
    FIVE_MIN(5 * 60_000L),
    TEN_MIN(10 * 60_000L);

    companion object {
        fun fromName(name: String?): AutoShutoff =
            entries.firstOrNull { it.name == name } ?: FIVE_MIN
    }
}

object Prefs {
    private const val PREFS_NAME = "hachazo_prefs"
    private const val KEY_INITIALIZED = "initialized"
    private const val KEY_SERVICE_ENABLED = "service_enabled"
    private const val KEY_SENSITIVITY = "sensitivity"
    private const val KEY_POWER_MODE = "power_mode"
    private const val KEY_AUTO_SHUTOFF = "auto_shutoff"
    private const val KEY_BRIGHTNESS_PERCENT = "brightness_percent"
    private const val KEY_POCKET_GUARD = "pocket_guard"
    private const val KEY_HAPTIC = "haptic_feedback"
    private const val KEY_START_ON_BOOT = "start_on_boot"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun consumeFirstLaunch(context: Context): Boolean {
        val p = prefs(context)
        if (!p.getBoolean(KEY_INITIALIZED, false)) {
            p.edit()
                .putBoolean(KEY_INITIALIZED, true)
                .putBoolean(KEY_SERVICE_ENABLED, true)
                .apply()
            return true
        }
        return false
    }

    fun isServiceEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SERVICE_ENABLED, true)

    fun setServiceEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit()
            .putBoolean(KEY_INITIALIZED, true)
            .putBoolean(KEY_SERVICE_ENABLED, enabled)
            .apply()
    }

    fun getSensitivity(context: Context): Sensitivity =
        Sensitivity.fromName(prefs(context).getString(KEY_SENSITIVITY, Sensitivity.MEDIUM.name))

    fun setSensitivity(context: Context, sensitivity: Sensitivity) {
        prefs(context).edit().putString(KEY_SENSITIVITY, sensitivity.name).apply()
    }

    fun getPowerMode(context: Context): PowerMode =
        PowerMode.fromName(prefs(context).getString(KEY_POWER_MODE, PowerMode.SMART_WAKE.name))

    fun setPowerMode(context: Context, mode: PowerMode) {
        prefs(context).edit().putString(KEY_POWER_MODE, mode.name).apply()
    }

    fun getAutoShutoff(context: Context): AutoShutoff =
        AutoShutoff.fromName(prefs(context).getString(KEY_AUTO_SHUTOFF, AutoShutoff.FIVE_MIN.name))

    fun setAutoShutoff(context: Context, shutoff: AutoShutoff) {
        prefs(context).edit().putString(KEY_AUTO_SHUTOFF, shutoff.name).apply()
    }

    fun getBrightnessPercent(context: Context): Int =
        prefs(context).getInt(KEY_BRIGHTNESS_PERCENT, 100).coerceIn(10, 100)

    fun setBrightnessPercent(context: Context, percent: Int) {
        prefs(context).edit()
            .putInt(KEY_BRIGHTNESS_PERCENT, percent.coerceIn(10, 100))
            .apply()
    }

    fun isPocketGuardEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_POCKET_GUARD, true)

    fun setPocketGuardEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_POCKET_GUARD, enabled).apply()
    }

    fun isHapticEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_HAPTIC, true)

    fun setHapticEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_HAPTIC, enabled).apply()
    }

    fun isStartOnBoot(context: Context): Boolean =
        prefs(context).getBoolean(KEY_START_ON_BOOT, true)

    fun setStartOnBoot(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_START_ON_BOOT, enabled).apply()
    }
}
