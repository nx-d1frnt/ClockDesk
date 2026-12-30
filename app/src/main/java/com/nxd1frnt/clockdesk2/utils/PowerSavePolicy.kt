package com.nxd1frnt.clockdesk2.utils

import android.content.SharedPreferences

enum class PowerSaveTriggerReason {
    NONE,
    MANUAL,
    SYSTEM,
    ON_BATTERY,
    LOW_BATTERY
}

/** Effective rules shared by the activity, screensaver and background updaters. */
data class PowerSavePolicy(
    val pauseAnimations: Boolean,
    val maxFps: Int,
    val suspendWeather: Boolean,
    val brightnessOverride: Float?,
    val disableLightSensor: Boolean,
    val enableSmartPixels: Boolean,
    val limitClock: Boolean,
    val dimBackgroundFactor: Float?,
    val maxRenderScale: Float?
) {
    companion object {
        fun read(prefs: SharedPreferences, enabled: Boolean) = PowerSavePolicy(
            pauseAnimations = enabled && prefs.getBoolean("power_saver_disable_animations", true),
            maxFps = if (enabled && prefs.getBoolean("power_saver_limit_fps", true))
                prefs.getInt("power_saver_fps_limit_value", 30).coerceIn(1, 120) else 0,
            suspendWeather = enabled && prefs.getBoolean("power_saver_disable_weather", true),
            brightnessOverride = if (enabled && prefs.getBoolean("power_saver_lock_brightness", true))
                (prefs.getInt("power_saver_brightness_level", 1) / 100f).coerceIn(0.01f, 1f) else null,
            disableLightSensor = enabled && prefs.getBoolean("power_saver_disable_light_sensor", true),
            enableSmartPixels = prefs.getBoolean("smart_pixels_enabled", false) ||
                (enabled && prefs.getBoolean("power_saver_enable_smart_pixels", true)),
            limitClock = enabled && prefs.getBoolean("power_saver_limit_clock", true),
            dimBackgroundFactor = if (enabled && prefs.getBoolean("power_saver_dim_background", true))
                (prefs.getInt("power_saver_dim_level", 85) / 100f).coerceIn(0f, 1f) else null,
            maxRenderScale = if (enabled) 0.5f else null
        )

        fun evaluateTrigger(
            prefs: SharedPreferences,
            batteryPct: Int,
            isCharging: Boolean,
            isSystemPowerSave: Boolean
        ): PowerSaveTriggerReason = when {
            prefs.getBoolean("power_saver_manual", false) -> PowerSaveTriggerReason.MANUAL
            prefs.getBoolean("power_saver_sync_system", true) && isSystemPowerSave -> PowerSaveTriggerReason.SYSTEM
            prefs.getBoolean("power_saver_on_battery", false) && !isCharging -> PowerSaveTriggerReason.ON_BATTERY
            prefs.getBoolean("automatic_battery_saver_mode", false) && !isCharging &&
                batteryPct in 0..prefs.getInt("battery_saver_trigger", 15) -> PowerSaveTriggerReason.LOW_BATTERY
            else -> PowerSaveTriggerReason.NONE
        }

        fun shouldAllowCriticalBatterySleep(
            prefs: SharedPreferences,
            batteryPct: Int,
            isCharging: Boolean
        ): Boolean {
            if (!prefs.getBoolean("power_saver_critical_sleep", true) || isCharging) return false
            val threshold = prefs.getInt("power_saver_critical_threshold", 5).coerceIn(2, 15)
            return batteryPct in 0..threshold
        }

        fun shouldKeepScreenOn(
            criticalSleepActive: Boolean,
            alarmOrSunriseActive: Boolean
        ): Boolean = !criticalSleepActive || alarmOrSunriseActive

        fun stripSeconds(pattern: String): String =
            pattern.replace(Regex("[:.]?\\s*[sS]+"), "")
                .replace(Regex("\\s{2,}"), " ")
                .trim()
                .ifBlank { "HH:mm" }
    }
}
