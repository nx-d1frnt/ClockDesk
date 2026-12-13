package com.nxd1frnt.clockdesk2.services

import android.content.SharedPreferences

/**
 * SharedPreferences contract and typed config reader for [ClockDeskDreamService].
 */
object ScreensaverPrefs {
    const val KEY_DYNAMIC_BACKGROUND = "screensaver_dynamic_background"
    const val KEY_WEATHER_EFFECTS = "screensaver_weather_effects"
    const val KEY_SHOW_WEATHER = "screensaver_show_weather"
    const val KEY_SHOW_ALARM = "screensaver_show_alarm"
    const val KEY_SHOW_MEDIA = "screensaver_show_media"
    const val KEY_SHOW_SMART_CHIPS = "screensaver_show_smart_chips"
    const val KEY_AUTO_HIDE_MIN = "screensaver_auto_hide_min"

    const val KEY_NIGHT_MODE = "screensaver_night_mode"
    const val KEY_NIGHT_START_HOUR = "screensaver_night_start_hour"
    const val KEY_NIGHT_END_HOUR = "screensaver_night_end_hour"
    const val KEY_NIGHT_OLED_BLACK = "screensaver_night_oled_black"
    const val KEY_NIGHT_BRIGHTNESS = "screensaver_night_brightness"

    const val KEY_BURN_IN_ENABLED = "screensaver_burn_in_enabled"
    const val KEY_BURN_IN_STRENGTH = "screensaver_burn_in_strength"
    const val KEY_BURN_IN_SWAP_MIN = "screensaver_burn_in_swap_min"

    const val NIGHT_MODE_OFF = "off"
    const val NIGHT_MODE_SCHEDULED = "scheduled"
    const val NIGHT_MODE_SMART_AMBIENT = "smart_ambient"

    const val BURN_IN_LOW = "low"
    const val BURN_IN_MEDIUM = "medium"
    const val BURN_IN_HIGH = "high"

    data class ScreensaverConfig(
        val dynamicBackground: Boolean = true,
        val weatherEffects: Boolean = true,
        val showWeather: Boolean = true,
        val showAlarm: Boolean = true,
        val showMedia: Boolean = true,
        val showSmartChips: Boolean = true,
        val autoHideMinutes: Int = 5,
        val nightMode: String = NIGHT_MODE_SCHEDULED,
        val nightStartHour: Int = 23,
        val nightEndHour: Int = 7,
        val nightOledBlack: Boolean = true,
        val nightBrightness: Int = 5,
        val burnInEnabled: Boolean = true,
        val burnInStrength: String = BURN_IN_MEDIUM,
        val burnInSwapMinutes: Int = 15
    )

    fun read(prefs: SharedPreferences): ScreensaverConfig {
        val autoHideMinutes = (prefs.getString(KEY_AUTO_HIDE_MIN, "5") ?: "5")
            .toIntOrNull()?.coerceAtLeast(0) ?: 5
        val swapMinutes = (prefs.getString(KEY_BURN_IN_SWAP_MIN, "15") ?: "15")
            .toIntOrNull()?.coerceAtLeast(0) ?: 15

        return ScreensaverConfig(
            dynamicBackground = prefs.getBoolean(KEY_DYNAMIC_BACKGROUND, true),
            weatherEffects = prefs.getBoolean(KEY_WEATHER_EFFECTS, true),
            showWeather = prefs.getBoolean(KEY_SHOW_WEATHER, true),
            showAlarm = prefs.getBoolean(KEY_SHOW_ALARM, true),
            showMedia = prefs.getBoolean(KEY_SHOW_MEDIA, true),
            showSmartChips = prefs.getBoolean(KEY_SHOW_SMART_CHIPS, true),
            autoHideMinutes = autoHideMinutes,
            nightMode = prefs.getString(KEY_NIGHT_MODE, NIGHT_MODE_SCHEDULED) ?: NIGHT_MODE_SCHEDULED,
            nightStartHour = prefs.getInt(KEY_NIGHT_START_HOUR, 23).coerceIn(0, 23),
            nightEndHour = prefs.getInt(KEY_NIGHT_END_HOUR, 7).coerceIn(0, 23),
            nightOledBlack = prefs.getBoolean(KEY_NIGHT_OLED_BLACK, true),
            nightBrightness = prefs.getInt(KEY_NIGHT_BRIGHTNESS, 5).coerceIn(1, 50),
            burnInEnabled = prefs.getBoolean(KEY_BURN_IN_ENABLED, true),
            burnInStrength = prefs.getString(KEY_BURN_IN_STRENGTH, BURN_IN_MEDIUM) ?: BURN_IN_MEDIUM,
            burnInSwapMinutes = swapMinutes
        )
    }
}

enum class DreamLayoutTier {
    COMPACT_PORTRAIT,
    COMPACT_HEIGHT_LANDSCAPE,
    MEDIUM_EXPANDED
}

/**
 * Pure, unit-testable layout and schedule policy helpers for [ClockDeskDreamService].
 */
object ScreensaverPolicy {
    fun isInScheduledNightWindow(hour: Int, startHour: Int, endHour: Int): Boolean {
        val h = ((hour % 24) + 24) % 24
        val start = ((startHour % 24) + 24) % 24
        val end = ((endHour % 24) + 24) % 24
        return when {
            start == end -> false
            start < end -> h in start until end
            else -> h >= start || h < end
        }
    }

    fun resolveLayoutTier(widthDp: Int, heightDp: Int): DreamLayoutTier = when {
        heightDp < 480 -> DreamLayoutTier.COMPACT_HEIGHT_LANDSCAPE
        widthDp >= 600 -> DreamLayoutTier.MEDIUM_EXPANDED
        else -> DreamLayoutTier.COMPACT_PORTRAIT
    }

    fun shouldUseTwoColumnLayout(widthDp: Int, heightDp: Int): Boolean =
        resolveLayoutTier(widthDp, heightDp) != DreamLayoutTier.COMPACT_PORTRAIT

    fun isCompactHeight(heightDp: Int): Boolean = heightDp < 480

    fun shiftDpForStrength(strength: String): Int = when (strength) {
        ScreensaverPrefs.BURN_IN_LOW -> 4
        ScreensaverPrefs.BURN_IN_HIGH -> 16
        else -> 8
    }
}
