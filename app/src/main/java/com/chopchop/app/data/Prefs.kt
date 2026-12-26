package com.chopchop.app.data

import android.content.Context
import android.content.SharedPreferences

object ChopSensitivity {
    const val DEFAULT_PERCENT = 50

    fun thresholdXMs2(percent: Int): Float {
        val p = percent.coerceIn(0, 100)
        return if (p <= 50) {
            46.0f - (p / 50f) * 22.0f
        } else {
            24.0f - ((p - 50) / 50f) * 15.0f
        }
    }

    fun minGyroZRadS(percent: Int): Float {
        val p = percent.coerceIn(0, 100)
        return if (p <= 50) {
            9.0f - (p / 50f) * 4.2f
        } else {
            4.8f - ((p - 50) / 50f) * 3.0f
        }
    }

    fun fromLegacyName(name: String?): Int = when (name) {
        "LOW" -> 15
        "HIGH" -> 85
        else -> DEFAULT_PERCENT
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

enum class AutoShutoff(val durationMs: Long, val minutes: Int) {
    OFF(0L, 0),
    ONE_MIN(1 * 60_000L, 1),
    TWO_MIN(2 * 60_000L, 2),
    FIVE_MIN(5 * 60_000L, 5),
    TEN_MIN(10 * 60_000L, 10),
    FIFTEEN_MIN(15 * 60_000L, 15),
    THIRTY_MIN(30 * 60_000L, 30);

    companion object {
        fun fromName(name: String?): AutoShutoff =
            entries.firstOrNull { it.name == name } ?: FIVE_MIN

        fun fromSliderIndex(index: Int): AutoShutoff =
            entries[index.coerceIn(0, entries.lastIndex)]
    }
}

object Prefs {
    private const val PREFS_NAME = "chopchop_prefs"
    private const val KEY_INITIALIZED = "initialized"
    private const val KEY_SERVICE_ENABLED = "service_enabled"
    private const val KEY_SENSITIVITY = "sensitivity"
    private const val KEY_SENSITIVITY_PERCENT = "sensitivity_percent"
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

    fun getSensitivityPercent(context: Context): Int {
        val p = prefs(context)
        if (p.contains(KEY_SENSITIVITY_PERCENT)) {
            return p.getInt(KEY_SENSITIVITY_PERCENT, ChopSensitivity.DEFAULT_PERCENT).coerceIn(0, 100)
        }
        return ChopSensitivity.fromLegacyName(p.getString(KEY_SENSITIVITY, null))
    }

    fun setSensitivityPercent(context: Context, percent: Int) {
        prefs(context).edit()
            .putInt(KEY_SENSITIVITY_PERCENT, percent.coerceIn(0, 100))
            .apply()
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
