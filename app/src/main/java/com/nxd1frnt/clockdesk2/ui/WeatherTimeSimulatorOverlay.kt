package com.nxd1frnt.clockdesk2.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.graphics.ColorUtils
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.slider.Slider
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.daytimegetter.DayTimeGetter
import com.nxd1frnt.clockdesk2.ui.view.DynamicBackgroundView.WeatherType
import com.nxd1frnt.clockdesk2.utils.UiMonetThemeManager
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class WeatherTimeSimulatorOverlay(
    private val context: Context,
    private val rootLayout: ConstraintLayout,
    private val dayTimeGetter: DayTimeGetter,
    private val onSimulationUpdate: (Date, SimulationState) -> Unit,
    private val onTriggerLightning: () -> Unit,
    private val onTriggerShootingStar: () -> Unit,
    private val onClosed: () -> Unit
) {
    enum class TimePreset { DAWN, SUNRISE, NOON, GOLDEN, SUNSET, NIGHT }

    enum class WeatherOption(
        val labelRes: Int,
        val type: WeatherType,
        val isPartlyCloudy: Boolean = false,
        val isDrizzle: Boolean = false
    ) {
        NONE(R.string.sim_weather_none, WeatherType.NONE),
        CLEAR(R.string.sim_weather_clear, WeatherType.CLEAR),
        PARTLY_CLOUDY(R.string.sim_weather_partly_cloudy, WeatherType.CLEAR, isPartlyCloudy = true),
        CLOUDY(R.string.sim_weather_cloudy, WeatherType.CLOUDY),
        FOG(R.string.sim_weather_fog, WeatherType.FOG),
        DRIZZLE(R.string.sim_weather_drizzle, WeatherType.RAIN, isDrizzle = true),
        RAIN(R.string.sim_weather_rain, WeatherType.RAIN),
        SNOW(R.string.sim_weather_snow, WeatherType.SNOW),
        STORM(R.string.sim_weather_storm, WeatherType.THUNDERSTORM)
    }

    data class SimulationState(
        val type: WeatherType = WeatherType.CLEAR,
        val intensity: Float = 1.0f,
        val wind: Float = 0.5f,
        val isPartlyCloudy: Boolean = false,
        val isDrizzle: Boolean = false
    )

    private val handler = Handler(Looper.getMainLooper())
    private var expandedCard: MaterialCardView? = null
    private var collapsedPill: MaterialCardView? = null

    private var timeSlider: Slider? = null
    private var timeReadout: TextView? = null
    private var pillTimeReadout: TextView? = null
    private var playPauseBtn: MaterialButton? = null
    private var pillPlayPauseBtn: MaterialButton? = null
    private var intensityLabel: TextView? = null
    private var windLabel: TextView? = null

    private var isShowingOverlay = false
    private var isCollapsed = false
    private var isPlaying = false
    private var speedMultiplier = 360f
    private var minutesOfDay = 12f * 60f
    private var lastTickMs = 0L
    private var suppressSliderCallback = false

    private var selectedWeather = WeatherOption.CLEAR
    private var currentIntensity = 1.0f
    private var currentWind = 0.5f

    private val playbackRunnable = object : Runnable {
        override fun run() {
            if (!isShowingOverlay || !isPlaying) return
            val now = SystemClock.uptimeMillis()
            val dtSec = ((now - lastTickMs).coerceIn(0L, 200L)) / 1000f
            lastTickMs = now
            minutesOfDay = advanceMinutesOfDay(minutesOfDay, dtSec, speedMultiplier)
            syncTimeUi()
            dispatchUpdate()
            handler.postDelayed(this, 33L)
        }
    }

    val isShowing: Boolean
        get() = isShowingOverlay

    fun show(initialWeather: WeatherOption = selectedWeather, initialMinutes: Float? = null) {
        if (isShowingOverlay) {
            setCollapsed(false)
            return
        }
        selectedWeather = initialWeather
        minutesOfDay = initialMinutes ?: currentMinutesOfDay()
        isShowingOverlay = true
        isCollapsed = false
        isPlaying = false

        buildViewsIfNeeded()
        expandedCard?.visibility = View.VISIBLE
        collapsedPill?.visibility = View.GONE
        syncTimeUi()
        dispatchUpdate()
    }

    fun dismiss() {
        if (!isShowingOverlay) return
        isPlaying = false
        isShowingOverlay = false
        handler.removeCallbacks(playbackRunnable)
        expandedCard?.visibility = View.GONE
        collapsedPill?.visibility = View.GONE
        onClosed()
    }

    fun destroy() {
        handler.removeCallbacks(playbackRunnable)
        expandedCard?.let { rootLayout.removeView(it) }
        collapsedPill?.let { rootLayout.removeView(it) }
        expandedCard = null
        collapsedPill = null
        isShowingOverlay = false
        isPlaying = false
    }

    private fun setCollapsed(collapsed: Boolean) {
        isCollapsed = collapsed
        expandedCard?.visibility = if (collapsed) View.GONE else View.VISIBLE
        collapsedPill?.visibility = if (collapsed) View.VISIBLE else View.GONE
    }

    private fun togglePlayback() {
        isPlaying = !isPlaying
        updatePlayPauseIcons()
        handler.removeCallbacks(playbackRunnable)
        if (isPlaying) {
            lastTickMs = SystemClock.uptimeMillis()
            handler.post(playbackRunnable)
        }
    }

    private fun updatePlayPauseIcons() {
        val iconRes = if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow
        val textRes = if (isPlaying) R.string.sim_pause else R.string.sim_play
        playPauseBtn?.setIconResource(iconRes)
        playPauseBtn?.setText(textRes)
        pillPlayPauseBtn?.setIconResource(iconRes)
    }

    private fun syncTimeUi() {
        val formatted = formatMinutes(minutesOfDay)
        timeReadout?.text = formatted
        pillTimeReadout?.text = formatted
        suppressSliderCallback = true
        timeSlider?.value = minutesOfDay.roundToInt().toFloat().coerceIn(0f, 1439f)
        suppressSliderCallback = false
    }

    private fun dispatchUpdate() {
        val simDate = minutesOfDayToDate(minutesOfDay)
        val state = SimulationState(
            type = selectedWeather.type,
            intensity = currentIntensity,
            wind = currentWind,
            isPartlyCloudy = selectedWeather.isPartlyCloudy,
            isDrizzle = selectedWeather.isDrizzle
        )
        onSimulationUpdate(simDate, state)
    }

    private fun jumpToPreset(preset: TimePreset) {
        val dawn = dateToMinutes(dayTimeGetter.dawnTime, 5.5f * 60f)
        val sunrise = dateToMinutes(dayTimeGetter.sunriseTime, 6f * 60f)
        val noon = dateToMinutes(dayTimeGetter.solarNoonTime, 12f * 60f)
        val sunset = dateToMinutes(dayTimeGetter.sunsetTime, 18f * 60f)
        val dusk = dateToMinutes(dayTimeGetter.duskTime, 18.5f * 60f)
        minutesOfDay = computePresetMinutes(preset, dawn, sunrise, noon, sunset, dusk)
        syncTimeUi()
        dispatchUpdate()
    }

    private fun buildViewsIfNeeded() {
        if (expandedCard != null && collapsedPill != null) return

        val d = context.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * d).roundToInt()

        val palette = UiMonetThemeManager.getPalette(context)
        val cardBg = ColorUtils.setAlphaComponent(palette.surfaceContainerHigh, (255 * 0.88f).roundToInt())
        val chipBg = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(palette.primaryContainer, palette.surfaceContainerHighest)
        )
        val chipText = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(palette.onPrimaryContainer, palette.onSurfaceVariant)
        )

        // --- Expanded Card ---
        val card = MaterialCardView(context).apply {
            id = View.generateViewId()
            radius = dp(24).toFloat()
            cardElevation = dp(8).toFloat()
            strokeWidth = dp(1)
            strokeColor = ColorUtils.setAlphaComponent(palette.outlineVariant, 140)
            setCardBackgroundColor(cardBg)
            isClickable = true
            isFocusable = true
        }

        val cardRoot = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }

        // Header row
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleTv = TextView(context).apply {
            text = context.getString(R.string.sim_title)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(palette.onSurface)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val timeBadge = TextView(context).apply {
            text = formatMinutes(minutesOfDay)
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(palette.onPrimaryContainer)
            setPadding(dp(10), dp(4), dp(10), dp(4))
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(palette.primaryContainer)
            }
        }
        timeReadout = timeBadge

        val minimizeBtn = MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "—"
            textSize = 14f
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            insetTop = 0
            insetBottom = 0
            setPadding(dp(10), dp(4), dp(10), dp(4))
            strokeWidth = 0
            setTextColor(palette.onSurfaceVariant)
            contentDescription = context.getString(R.string.sim_collapse)
            setOnClickListener { setCollapsed(true) }
        }

        val closeBtn = MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            setIconResource(R.drawable.ic_close)
            iconTint = ColorStateList.valueOf(palette.onSurfaceVariant)
            iconSize = dp(18)
            iconPadding = 0
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            insetTop = 0
            insetBottom = 0
            setPadding(dp(8), dp(4), dp(8), dp(4))
            strokeWidth = 0
            contentDescription = context.getString(R.string.sim_close)
            setOnClickListener { dismiss() }
        }

        header.addView(titleTv)
        header.addView(timeBadge)
        header.addView(minimizeBtn)
        header.addView(closeBtn)
        cardRoot.addView(header)

        // Scrollable body
        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(8)
            }
            isVerticalScrollBarEnabled = false
        }
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        // 24h Slider
        val sliderTime = Slider(context).apply {
            valueFrom = 0f
            valueTo = 1439f
            stepSize = 1f
            value = minutesOfDay.roundToInt().toFloat().coerceIn(0f, 1439f)
            trackActiveTintList = ColorStateList.valueOf(palette.primary)
            thumbTintList = ColorStateList.valueOf(palette.primary)
            addOnChangeListener { _, value, fromUser ->
                if (fromUser && !suppressSliderCallback) {
                    minutesOfDay = value
                    syncTimeUi()
                    dispatchUpdate()
                }
            }
        }
        timeSlider = sliderTime
        body.addView(sliderTime)

        // Playback + Speed row
        val playRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val playBtn = MaterialButton(context).apply {
            setIconResource(R.drawable.ic_play_arrow)
            setText(R.string.sim_play)
            setBackgroundColor(palette.primary)
            setTextColor(palette.onPrimary)
            iconTint = ColorStateList.valueOf(palette.onPrimary)
            cornerRadius = dp(16)
            minHeight = dp(36)
            insetTop = 0
            insetBottom = 0
            setOnClickListener { togglePlayback() }
        }
        playPauseBtn = playBtn
        playRow.addView(playBtn)

        val speedGroup = ChipGroup(context).apply {
            isSingleSelection = true
            isSelectionRequired = true
            chipSpacingHorizontal = dp(4)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(8)
            }
        }
        listOf(1f to "1×", 60f to "60×", 360f to "360×", 1440f to "1440×").forEach { (speed, label) ->
            val chip = Chip(context).apply {
                text = label
                isCheckable = true
                isChecked = (speed == speedMultiplier)
                chipBackgroundColor = chipBg
                setTextColor(chipText)
                chipStrokeWidth = 0f
                setEnsureMinTouchTargetSize(false)
                setOnClickListener { speedMultiplier = speed }
            }
            speedGroup.addView(chip)
        }
        val speedScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(8)
            }
            addView(speedGroup)
        }
        playRow.addView(speedScroll)
        body.addView(playRow)

        // Time presets row
        val presetScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(6)
            }
        }
        val presetRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        listOf(
            TimePreset.DAWN to R.string.sim_preset_dawn,
            TimePreset.SUNRISE to R.string.sim_preset_sunrise,
            TimePreset.NOON to R.string.sim_preset_noon,
            TimePreset.GOLDEN to R.string.sim_preset_golden,
            TimePreset.SUNSET to R.string.sim_preset_sunset,
            TimePreset.NIGHT to R.string.sim_preset_night
        ).forEach { (preset, labelRes) ->
            val chip = Chip(context).apply {
                setText(labelRes)
                isCheckable = false
                chipBackgroundColor = ColorStateList.valueOf(palette.surfaceContainerHighest)
                setTextColor(palette.onSurface)
                chipStrokeWidth = 0f
                setEnsureMinTouchTargetSize(false)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = dp(6)
                }
                setOnClickListener { jumpToPreset(preset) }
            }
            presetRow.addView(chip)
        }
        presetScroll.addView(presetRow)
        body.addView(presetScroll)

        // Weather chips
        val weatherGroup = ChipGroup(context).apply {
            isSingleSelection = true
            isSelectionRequired = true
            chipSpacingHorizontal = dp(6)
            chipSpacingVertical = dp(4)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(8)
            }
        }
        WeatherOption.values().forEach { option ->
            val chip = Chip(context).apply {
                setText(option.labelRes)
                isCheckable = true
                isChecked = (option == selectedWeather)
                chipBackgroundColor = chipBg
                setTextColor(chipText)
                chipStrokeWidth = 0f
                setEnsureMinTouchTargetSize(false)
                setOnClickListener {
                    selectedWeather = option
                    dispatchUpdate()
                }
            }
            weatherGroup.addView(chip)
        }
        body.addView(weatherGroup)

        // Intensity slider (0 - 160%)
        val intTv = TextView(context).apply {
            text = context.getString(R.string.sim_intensity, (currentIntensity * 100f).roundToInt())
            textSize = 12f
            setTextColor(palette.onSurfaceVariant)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(8)
            }
        }
        intensityLabel = intTv
        body.addView(intTv)

        val intSlider = Slider(context).apply {
            valueFrom = 0f
            valueTo = 160f
            stepSize = 5f
            value = ((currentIntensity * 100f / 5f).roundToInt() * 5f).coerceIn(0f, 160f)
            trackActiveTintList = ColorStateList.valueOf(palette.primary)
            thumbTintList = ColorStateList.valueOf(palette.primary)
            addOnChangeListener { _, value, fromUser ->
                if (fromUser) {
                    currentIntensity = value / 100f
                    intensityLabel?.text = context.getString(R.string.sim_intensity, value.roundToInt())
                    dispatchUpdate()
                }
            }
        }
        body.addView(intSlider)

        // Wind slider (-4.0 to +4.0)
        val wndTv = TextView(context).apply {
            text = context.getString(R.string.sim_wind, currentWind)
            textSize = 12f
            setTextColor(palette.onSurfaceVariant)
        }
        windLabel = wndTv
        body.addView(wndTv)

        val wndSlider = Slider(context).apply {
            valueFrom = -4.0f
            valueTo = 4.0f
            stepSize = 0.25f
            value = ((currentWind / 0.25f).roundToInt() * 0.25f).coerceIn(-4f, 4f)
            trackActiveTintList = ColorStateList.valueOf(palette.secondary)
            thumbTintList = ColorStateList.valueOf(palette.secondary)
            addOnChangeListener { _, value, fromUser ->
                if (fromUser) {
                    currentWind = value
                    windLabel?.text = context.getString(R.string.sim_wind, value)
                    dispatchUpdate()
                }
            }
        }
        body.addView(wndSlider)

        // One-shot trigger buttons
        val triggerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(6)
            }
        }
        val flashBtn = MaterialButton(context, null, com.google.android.material.R.attr.materialButtonTonalStyle).apply {
            setText(R.string.sim_flash_lightning)
            textSize = 12f
            cornerRadius = dp(14)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            }
            setOnClickListener { onTriggerLightning() }
        }
        val starBtn = MaterialButton(context, null, com.google.android.material.R.attr.materialButtonTonalStyle).apply {
            setText(R.string.sim_shooting_star)
            textSize = 12f
            cornerRadius = dp(14)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { onTriggerShootingStar() }
        }
        triggerRow.addView(flashBtn)
        triggerRow.addView(starBtn)
        body.addView(triggerRow)

        scroll.addView(body)
        cardRoot.addView(scroll)
        card.addView(cardRoot)

        val maxCardHeight = (context.resources.displayMetrics.heightPixels * 0.78f).roundToInt()
        val cardLp = ConstraintLayout.LayoutParams(dp(360), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID
            endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
            bottomMargin = dp(16)
            marginEnd = dp(16)
            matchConstraintMaxHeight = maxCardHeight
        }
        rootLayout.addView(card, cardLp)
        card.visibility = View.GONE
        expandedCard = card

        // --- Collapsed Pill ---
        val pill = MaterialCardView(context).apply {
            id = View.generateViewId()
            radius = dp(24).toFloat()
            cardElevation = dp(8).toFloat()
            strokeWidth = dp(1)
            strokeColor = ColorUtils.setAlphaComponent(palette.outlineVariant, 140)
            setCardBackgroundColor(cardBg)
            isClickable = true
            isFocusable = true
        }
        val pillRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(6), dp(8), dp(6))
        }
        val pillTime = TextView(context).apply {
            text = formatMinutes(minutesOfDay)
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(palette.onSurface)
            setPadding(0, 0, dp(8), 0)
        }
        pillTimeReadout = pillTime

        val pillPlay = MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            setIconResource(R.drawable.ic_play_arrow)
            iconTint = ColorStateList.valueOf(palette.primary)
            iconSize = dp(20)
            iconPadding = 0
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            insetTop = 0
            insetBottom = 0
            setPadding(dp(8), dp(4), dp(8), dp(4))
            strokeWidth = 0
            setOnClickListener { togglePlayback() }
        }
        pillPlayPauseBtn = pillPlay

        val pillExpand = MaterialButton(context, null, com.google.android.material.R.attr.materialButtonTonalStyle).apply {
            setText(R.string.sim_expand)
            textSize = 12f
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            insetTop = 0
            insetBottom = 0
            setPadding(dp(10), dp(4), dp(10), dp(4))
            cornerRadius = dp(14)
            setOnClickListener { setCollapsed(false) }
        }
        val pillClose = MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            setIconResource(R.drawable.ic_close)
            iconTint = ColorStateList.valueOf(palette.onSurfaceVariant)
            iconSize = dp(18)
            iconPadding = 0
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            insetTop = 0
            insetBottom = 0
            setPadding(dp(8), dp(4), dp(8), dp(4))
            strokeWidth = 0
            setOnClickListener { dismiss() }
        }

        pillRow.addView(pillTime)
        pillRow.addView(pillPlay)
        pillRow.addView(pillExpand)
        pillRow.addView(pillClose)
        pill.addView(pillRow)

        val pillLp = ConstraintLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID
            endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
            bottomMargin = dp(16)
            marginEnd = dp(16)
        }
        rootLayout.addView(pill, pillLp)
        pill.visibility = View.GONE
        collapsedPill = pill
    }

    private fun currentMinutesOfDay(): Float {
        val cal = Calendar.getInstance()
        return cal.get(Calendar.HOUR_OF_DAY) * 60f + cal.get(Calendar.MINUTE)
    }

    private fun dateToMinutes(date: Date?, fallback: Float): Float {
        if (date == null) return fallback
        val cal = Calendar.getInstance().apply { time = date }
        return cal.get(Calendar.HOUR_OF_DAY) * 60f + cal.get(Calendar.MINUTE)
    }

    private fun formatMinutes(minutes: Float): String {
        val total = minutes.roundToInt().coerceIn(0, 1439)
        return String.format(Locale.getDefault(), "%02d:%02d", total / 60, total % 60)
    }

    companion object {
        internal fun advanceMinutesOfDay(
            currentMinutes: Float,
            dtSeconds: Float,
            speedMultiplier: Float
        ): Float {
            if (!dtSeconds.isFinite() || !speedMultiplier.isFinite()) return currentMinutes
            val next = currentMinutes + (dtSeconds.coerceAtLeast(0f) * speedMultiplier.coerceAtLeast(0f)) / 60f
            return ((next % 1440f) + 1440f) % 1440f
        }

        internal fun minutesOfDayToDate(minutesOfDay: Float, baseDate: Date = Date()): Date {
            val totalMin = minutesOfDay.roundToInt().coerceIn(0, 1439)
            return Calendar.getInstance().apply {
                time = baseDate
                set(Calendar.HOUR_OF_DAY, totalMin / 60)
                set(Calendar.MINUTE, totalMin % 60)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.time
        }

        internal fun computePresetMinutes(
            preset: TimePreset,
            dawnMin: Float,
            sunriseMin: Float,
            noonMin: Float,
            sunsetMin: Float,
            duskMin: Float
        ): Float {
            return when (preset) {
                TimePreset.DAWN -> dawnMin
                TimePreset.SUNRISE -> sunriseMin
                TimePreset.NOON -> noonMin
                TimePreset.GOLDEN -> (sunsetMin - 30f).coerceIn(noonMin, sunsetMin)
                TimePreset.SUNSET -> sunsetMin
                TimePreset.NIGHT -> ((duskMin + 90f) % 1440f)
            }
        }
    }
}
