package com.nxd1frnt.clockdesk2.ui

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import com.nxd1frnt.clockdesk2.background.BackgroundManager
import com.nxd1frnt.clockdesk2.background.provider.BackgroundProviderManager
import com.nxd1frnt.clockdesk2.background.provider.DynamicGradientBackgroundProvider
import com.nxd1frnt.clockdesk2.background.provider.ImageBackgroundProvider
import com.nxd1frnt.clockdesk2.background.provider.SolidColorBackgroundProvider
import com.nxd1frnt.clockdesk2.utils.ClockStyle

/**
 * Centralizes reading and writing onboarding preferences in `ClockDeskPrefs`.
 */
object OnboardingPrefs {

    const val PREFS_NAME = "ClockDeskPrefs"
    const val KEY_IS_FIRST_LAUNCH = "isFirstLaunch"
    const val KEY_LOCATION_RATIONALE_SHOWN = "location_permission_rationale_shown"
    const val KEY_MANUAL_LOCATION_PROMPT_SHOWN = "manual_location_prompt_shown"
    const val KEY_CLOCK_STYLE = "clockStyle"
    const val KEY_TIME_FORMAT_PATTERN = "timeFormatPattern"
    const val KEY_TEMPERATURE_UNIT = "temperature_unit"
    const val KEY_TEMP_UNIT_WIDGET = "temp_unit"
    const val KEY_SOLID_COLOR = "background_solid_color"
    const val KEY_WEATHER_EFFECTS_ENABLED = "weather_effects_enabled"
    const val KEY_ADVANCED_GRAPHICS = "advanced_graphics"

    const val PATTERN_24H = "HH:mm"
    const val PATTERN_12H = "h:mm a"

    enum class BackgroundMood {
        DYNAMIC_GRADIENT,
        AMOLED_BLACK,
        PHOTO
    }

    fun getClockStyle(prefs: SharedPreferences): ClockStyle {
        return ClockStyle.fromId(prefs.getString(KEY_CLOCK_STYLE, ClockStyle.STANDARD.id))
    }

    fun saveClockStyle(prefs: SharedPreferences, style: ClockStyle) {
        prefs.edit().putString(KEY_CLOCK_STYLE, style.id).apply()
    }

    fun is24HourFormat(prefs: SharedPreferences): Boolean {
        val pattern = prefs.getString(KEY_TIME_FORMAT_PATTERN, PATTERN_24H) ?: PATTERN_24H
        return !pattern.contains('h')
    }

    fun saveTimeFormat(prefs: SharedPreferences, use24Hour: Boolean) {
        prefs.edit()
            .putString(KEY_TIME_FORMAT_PATTERN, if (use24Hour) PATTERN_24H else PATTERN_12H)
            .apply()
    }

    fun isCelsius(prefs: SharedPreferences): Boolean {
        return (prefs.getString(KEY_TEMPERATURE_UNIT, "celsius") ?: "celsius") != "fahrenheit"
    }

    fun saveTemperatureUnit(prefs: SharedPreferences, useCelsius: Boolean) {
        prefs.edit()
            .putString(KEY_TEMPERATURE_UNIT, if (useCelsius) "celsius" else "fahrenheit")
            .putString(KEY_TEMP_UNIT_WIDGET, if (useCelsius) "C" else "F")
            .apply()
    }

    fun getBackgroundMood(prefs: SharedPreferences): BackgroundMood {
        return when (prefs.getString(BackgroundProviderManager.KEY_ACTIVE_PROVIDER_ID, null)) {
            SolidColorBackgroundProvider.ID -> BackgroundMood.AMOLED_BLACK
            ImageBackgroundProvider.ID -> BackgroundMood.PHOTO
            else -> BackgroundMood.DYNAMIC_GRADIENT
        }
    }

    fun saveBackgroundMood(
        context: Context,
        prefs: SharedPreferences,
        mood: BackgroundMood,
        photoUri: String? = null
    ) {
        val editor = prefs.edit()
        when (mood) {
            BackgroundMood.DYNAMIC_GRADIENT -> {
                editor.putString(
                    BackgroundProviderManager.KEY_ACTIVE_PROVIDER_ID,
                    DynamicGradientBackgroundProvider.ID
                )
            }
            BackgroundMood.AMOLED_BLACK -> {
                editor.putString(
                    BackgroundProviderManager.KEY_ACTIVE_PROVIDER_ID,
                    SolidColorBackgroundProvider.ID
                )
                editor.putInt(KEY_SOLID_COLOR, Color.BLACK)
            }
            BackgroundMood.PHOTO -> {
                editor.putString(
                    BackgroundProviderManager.KEY_ACTIVE_PROVIDER_ID,
                    ImageBackgroundProvider.ID
                )
            }
        }
        editor.apply()

        if (mood == BackgroundMood.PHOTO && !photoUri.isNullOrBlank()) {
            BackgroundManager(context).apply {
                setSavedBackgroundUri(photoUri)
                addSavedUri(photoUri)
            }
        }
    }

    fun saveManualCity(
        prefs: SharedPreferences,
        cityName: String,
        displayName: String,
        latitude: Double,
        longitude: Double
    ) {
        prefs.edit()
            .putString("location_mode", "city")
            .putString("location_city_name", cityName)
            .putString("resolved_latitude", latitude.toString())
            .putString("resolved_longitude", longitude.toString())
            .putString("resolved_city_display_name", displayName)
            .apply()
    }

    fun isWeatherEffectsEnabled(prefs: SharedPreferences): Boolean {
        return prefs.getBoolean(KEY_WEATHER_EFFECTS_ENABLED, true)
    }

    fun saveWeatherEffectsEnabled(prefs: SharedPreferences, enabled: Boolean) {
        prefs.edit().putBoolean(KEY_WEATHER_EFFECTS_ENABLED, enabled).apply()
    }

    fun isAdvancedGraphicsEnabled(prefs: SharedPreferences): Boolean {
        return prefs.getBoolean(KEY_ADVANCED_GRAPHICS, false)
    }

    fun saveAdvancedGraphicsEnabled(prefs: SharedPreferences, enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ADVANCED_GRAPHICS, enabled).apply()
    }

    fun markOnboardingCompleted(prefs: SharedPreferences) {
        prefs.edit()
            .putBoolean(KEY_IS_FIRST_LAUNCH, false)
            .putBoolean(KEY_LOCATION_RATIONALE_SHOWN, true)
            .putBoolean(KEY_MANUAL_LOCATION_PROMPT_SHOWN, true)
            .apply()
    }
}
