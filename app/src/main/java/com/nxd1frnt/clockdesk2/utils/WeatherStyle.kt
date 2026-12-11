package com.nxd1frnt.clockdesk2.utils

import androidx.annotation.StringRes
import com.nxd1frnt.clockdesk2.R

enum class WeatherStyle(
    val id: String,
    @StringRes val titleRes: Int
) {
    MINIMAL("MINIMAL", R.string.weather_style_minimal),
    SHAPE_BADGE("SHAPE_BADGE", R.string.weather_style_shape_badge),
    HERO_TEMP_PILL("HERO_TEMP_PILL", R.string.weather_style_hero_temp_pill),
    SPLIT_PILL("SPLIT_PILL", R.string.weather_style_split_pill);

    companion object {
        fun fromId(id: String?): WeatherStyle {
            return values().find { it.id == id } ?: MINIMAL
        }
    }
}
