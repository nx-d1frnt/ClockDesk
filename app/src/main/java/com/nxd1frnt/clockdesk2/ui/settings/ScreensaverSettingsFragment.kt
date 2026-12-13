package com.nxd1frnt.clockdesk2.ui.settings

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.services.ScreensaverPrefs
import com.nxd1frnt.clockdesk2.ui.settings.components.BaseM3SettingsFragment
import com.nxd1frnt.clockdesk2.ui.settings.components.SettingsItem

class ScreensaverSettingsFragment : BaseM3SettingsFragment() {

    companion object {
        private const val ARG_LAUNCHED_FROM_SYSTEM = "launched_from_system"

        fun newInstance(launchedFromSystem: Boolean = false): ScreensaverSettingsFragment {
            return ScreensaverSettingsFragment().apply {
                arguments = Bundle().apply {
                    putBoolean(ARG_LAUNCHED_FROM_SYSTEM, launchedFromSystem)
                }
            }
        }
    }

    override fun buildSettings(): List<SettingsItem> = settings {
        val launchedFromSystem = arguments?.getBoolean(ARG_LAUNCHED_FROM_SYSTEM, false) ?: false

        if (!launchedFromSystem) {
            category(getString(R.string.screensaver_category_system)) {
                action(
                    key = "screensaver_open_system_picker",
                    title = getString(R.string.screensaver_open_system_picker_title),
                    summary = getString(R.string.screensaver_open_system_picker_summary),
                    iconRes = R.drawable.ic_desktop,
                    showChevron = true
                ) {
                    try {
                        startActivity(Intent(Settings.ACTION_DREAM_SETTINGS))
                    } catch (_: Exception) {
                        Toast.makeText(
                            requireContext(),
                            R.string.screensaver_settings_not_found,
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        }

        category(getString(R.string.screensaver_category_appearance)) {
            switch(
                key = ScreensaverPrefs.KEY_DYNAMIC_BACKGROUND,
                title = getString(R.string.screensaver_dynamic_bg_title),
                summary = getString(R.string.screensaver_dynamic_bg_summary),
                iconRes = R.drawable.ic_palette_swatch,
                defaultValue = true
            )

            switch(
                key = ScreensaverPrefs.KEY_WEATHER_EFFECTS,
                title = getString(R.string.screensaver_weather_effects_title),
                summary = getString(R.string.screensaver_weather_effects_summary),
                iconRes = R.drawable.ic_cloudy,
                defaultValue = true,
                isVisible = { prefs.getBoolean(ScreensaverPrefs.KEY_DYNAMIC_BACKGROUND, true) }
            )

            switch(
                key = ScreensaverPrefs.KEY_SHOW_WEATHER,
                title = getString(R.string.screensaver_show_weather_title),
                summary = getString(R.string.screensaver_show_weather_summary),
                iconRes = R.drawable.ic_clear_day,
                defaultValue = true
            )

            switch(
                key = ScreensaverPrefs.KEY_SHOW_ALARM,
                title = getString(R.string.screensaver_show_alarm_title),
                summary = getString(R.string.screensaver_show_alarm_summary),
                iconRes = R.drawable.ic_alarm,
                defaultValue = true
            )

            switch(
                key = ScreensaverPrefs.KEY_SHOW_MEDIA,
                title = getString(R.string.screensaver_show_media_title),
                summary = getString(R.string.screensaver_show_media_summary),
                iconRes = R.drawable.ic_music_icon,
                defaultValue = true
            )

            switch(
                key = ScreensaverPrefs.KEY_SHOW_SMART_CHIPS,
                title = getString(R.string.screensaver_show_smart_chips_title),
                summary = getString(R.string.screensaver_show_smart_chips_summary),
                iconRes = R.drawable.ic_widgets_outline,
                defaultValue = true
            )

            choice(
                key = ScreensaverPrefs.KEY_AUTO_HIDE_MIN,
                title = getString(R.string.screensaver_auto_hide_title),
                summary = getString(R.string.screensaver_auto_hide_summary),
                iconRes = R.drawable.ic_clock,
                entries = arrayOf(
                    getString(R.string.screensaver_auto_hide_never),
                    getString(R.string.screensaver_auto_hide_5m),
                    getString(R.string.screensaver_auto_hide_15m),
                    getString(R.string.screensaver_auto_hide_30m)
                ),
                entryValues = arrayOf("0", "5", "15", "30"),
                defaultValue = "5"
            )
        }

        category(getString(R.string.screensaver_category_night)) {
            choice(
                key = ScreensaverPrefs.KEY_NIGHT_MODE,
                title = getString(R.string.screensaver_night_mode_title),
                iconRes = R.drawable.ic_bedtime,
                entries = arrayOf(
                    getString(R.string.screensaver_night_mode_off),
                    getString(R.string.screensaver_night_mode_scheduled),
                    getString(R.string.screensaver_night_mode_smart)
                ),
                entryValues = arrayOf(
                    ScreensaverPrefs.NIGHT_MODE_OFF,
                    ScreensaverPrefs.NIGHT_MODE_SCHEDULED,
                    ScreensaverPrefs.NIGHT_MODE_SMART_AMBIENT
                ),
                defaultValue = ScreensaverPrefs.NIGHT_MODE_SCHEDULED
            )

            slider(
                key = ScreensaverPrefs.KEY_NIGHT_START_HOUR,
                title = getString(R.string.screensaver_night_start_title),
                iconRes = R.drawable.ic_clear_night,
                min = 0f,
                max = 23f,
                step = 1f,
                defaultValue = 23f,
                valueFormatter = { String.format("%02d:00", it.toInt()) },
                isVisible = {
                    (prefs.getString(ScreensaverPrefs.KEY_NIGHT_MODE, ScreensaverPrefs.NIGHT_MODE_SCHEDULED)
                        ?: ScreensaverPrefs.NIGHT_MODE_SCHEDULED) == ScreensaverPrefs.NIGHT_MODE_SCHEDULED
                }
            )

            slider(
                key = ScreensaverPrefs.KEY_NIGHT_END_HOUR,
                title = getString(R.string.screensaver_night_end_title),
                iconRes = R.drawable.ic_clear_day,
                min = 0f,
                max = 23f,
                step = 1f,
                defaultValue = 7f,
                valueFormatter = { String.format("%02d:00", it.toInt()) },
                isVisible = {
                    (prefs.getString(ScreensaverPrefs.KEY_NIGHT_MODE, ScreensaverPrefs.NIGHT_MODE_SCHEDULED)
                        ?: ScreensaverPrefs.NIGHT_MODE_SCHEDULED) == ScreensaverPrefs.NIGHT_MODE_SCHEDULED
                }
            )

            switch(
                key = ScreensaverPrefs.KEY_NIGHT_OLED_BLACK,
                title = getString(R.string.screensaver_night_oled_black_title),
                summary = getString(R.string.screensaver_night_oled_black_summary),
                iconRes = R.drawable.ic_dim,
                defaultValue = true,
                isVisible = {
                    (prefs.getString(ScreensaverPrefs.KEY_NIGHT_MODE, ScreensaverPrefs.NIGHT_MODE_SCHEDULED)
                        ?: ScreensaverPrefs.NIGHT_MODE_SCHEDULED) != ScreensaverPrefs.NIGHT_MODE_OFF
                }
            )

            slider(
                key = ScreensaverPrefs.KEY_NIGHT_BRIGHTNESS,
                title = getString(R.string.screensaver_night_brightness_title),
                summary = getString(R.string.screensaver_night_brightness_summary),
                iconRes = R.drawable.ic_dim,
                min = 1f,
                max = 50f,
                step = 1f,
                defaultValue = 5f,
                valueFormatter = { "${it.toInt()}%" },
                isVisible = {
                    (prefs.getString(ScreensaverPrefs.KEY_NIGHT_MODE, ScreensaverPrefs.NIGHT_MODE_SCHEDULED)
                        ?: ScreensaverPrefs.NIGHT_MODE_SCHEDULED) != ScreensaverPrefs.NIGHT_MODE_OFF
                }
            )
        }

        category(getString(R.string.screensaver_category_burn_in)) {
            switch(
                key = ScreensaverPrefs.KEY_BURN_IN_ENABLED,
                title = getString(R.string.screensaver_burn_in_title),
                summary = getString(R.string.screensaver_burn_in_summary),
                iconRes = R.drawable.ic_blur_on,
                defaultValue = true
            )

            choice(
                key = ScreensaverPrefs.KEY_BURN_IN_STRENGTH,
                title = getString(R.string.screensaver_burn_in_strength_title),
                iconRes = R.drawable.ic_blur,
                entries = arrayOf(
                    getString(R.string.screensaver_burn_in_low),
                    getString(R.string.screensaver_burn_in_medium),
                    getString(R.string.screensaver_burn_in_high)
                ),
                entryValues = arrayOf(
                    ScreensaverPrefs.BURN_IN_LOW,
                    ScreensaverPrefs.BURN_IN_MEDIUM,
                    ScreensaverPrefs.BURN_IN_HIGH
                ),
                defaultValue = ScreensaverPrefs.BURN_IN_MEDIUM,
                isVisible = { prefs.getBoolean(ScreensaverPrefs.KEY_BURN_IN_ENABLED, true) }
            )

            choice(
                key = ScreensaverPrefs.KEY_BURN_IN_SWAP_MIN,
                title = getString(R.string.screensaver_burn_in_swap_title),
                iconRes = R.drawable.ic_widgets_outline,
                entries = arrayOf(
                    getString(R.string.screensaver_burn_in_swap_never),
                    getString(R.string.screensaver_burn_in_swap_15m),
                    getString(R.string.screensaver_burn_in_swap_30m),
                    getString(R.string.screensaver_burn_in_swap_60m)
                ),
                entryValues = arrayOf("0", "15", "30", "60"),
                defaultValue = "15",
                isVisible = { prefs.getBoolean(ScreensaverPrefs.KEY_BURN_IN_ENABLED, true) }
            )
        }
    }
}
