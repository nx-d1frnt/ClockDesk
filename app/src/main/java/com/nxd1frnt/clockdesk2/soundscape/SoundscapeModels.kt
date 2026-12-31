package com.nxd1frnt.clockdesk2.soundscape

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.nxd1frnt.clockdesk2.R

enum class SoundscapePreset(
    val id: String,
    @StringRes val titleResId: Int,
    @DrawableRes val iconResId: Int
) {
    RAIN("rain", R.string.soundscape_preset_rain, R.drawable.ic_rain),
    BROWN_NOISE("brown_noise", R.string.soundscape_preset_brown_noise, R.drawable.ic_weather_windy),
    OCEAN("ocean", R.string.soundscape_preset_ocean, R.drawable.ic_waves),
    FIREPLACE("fireplace", R.string.soundscape_preset_fireplace, R.drawable.ic_fire),
    THUNDERSTORM("thunderstorm", R.string.soundscape_preset_thunderstorm, R.drawable.ic_thunderstorm),
    NIGHT_WIND("night_wind", R.string.soundscape_preset_night_wind, R.drawable.ic_clear_night);

    companion object {
        fun fromId(id: String?): SoundscapePreset =
            entries.firstOrNull { it.id == id } ?: RAIN
    }
}

data class SoundscapeState(
    val preset: SoundscapePreset = SoundscapePreset.RAIN,
    val activePresets: Set<SoundscapePreset> = setOf(SoundscapePreset.RAIN),
    val isPlaying: Boolean = false,
    val volume: Float = 0.65f,
    val sleepTimerRemainingMs: Long = 0L,
    val sleepTimerMinutes: Int = 0,
    val errorMessage: String? = null
)
