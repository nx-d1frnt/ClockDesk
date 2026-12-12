package com.nxd1frnt.clockdesk2.desks

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.nxd1frnt.clockdesk2.R

enum class DeskType(
    val typeId: String,
    @StringRes val titleResId: Int,
    @StringRes val descriptionResId: Int,
    @DrawableRes val iconResId: Int
) {
    WIDGETS("widgets", R.string.desk_type_widgets, R.string.desk_type_widgets_desc, R.drawable.ic_clock),
    APPS("apps", R.string.desk_type_apps, R.string.desk_type_apps_desc, R.drawable.ic_grid),
    DEVICES("devices", R.string.desk_type_devices, R.string.desk_type_devices_desc, R.drawable.ic_devices),
    WEATHER("weather", R.string.desk_type_weather, R.string.desk_type_weather_desc, R.drawable.ic_mostly_cloudy_day),
    TIMER("timer", R.string.desk_type_timer, R.string.desk_type_timer_desc, R.drawable.ic_timer),
    ALARMS("alarms", R.string.desk_type_alarms, R.string.desk_type_alarms_desc, R.drawable.ic_alarm),
    WEB_KIOSK("web_kiosk", R.string.desk_type_web_kiosk, R.string.desk_type_web_kiosk_desc, R.drawable.ic_web),
    NOTIFICATIONS("notifications", R.string.desk_type_notifications, R.string.desk_type_notifications_desc, R.drawable.ic_notifications),
    AGENDA("agenda", R.string.desk_type_agenda, R.string.desk_type_agenda_desc, R.drawable.ic_calendar),
    MEDIA("media", R.string.desk_type_media, R.string.desk_type_media_desc, R.drawable.ic_music_icon),
    SOUNDSCAPE("soundscape", R.string.desk_type_soundscape, R.string.desk_type_soundscape_desc, R.drawable.ic_bedtime);

    companion object {
        fun fromTypeId(typeId: String): DeskType =
            entries.firstOrNull { it.typeId.equals(typeId, ignoreCase = true) } ?: WIDGETS
    }
}
