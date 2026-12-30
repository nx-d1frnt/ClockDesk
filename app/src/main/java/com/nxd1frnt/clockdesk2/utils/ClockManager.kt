package com.nxd1frnt.clockdesk2.utils

import android.content.SharedPreferences
import android.os.Handler
import android.util.Log
import android.widget.TextView
import com.nxd1frnt.clockdesk2.daytimegetter.DayTimeGetter
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class ClockManager(
    private val timeText: TextView,
    private val dateText: TextView,
    private val handler: Handler,
    private val fontManager: FontManager,
    private val dayTimeGetter: DayTimeGetter,
    private val locationManager: LocationManager,
    private val debugCallback: (String, String, String) -> Unit,
    private val onTimeChanged: (Date) -> Unit,
    private val prefs: SharedPreferences,
    initialLoggingState: Boolean
) : PowerSaveObserver {

    private var isLowPower = false
    private var isUpdating = false

    override fun onPowerSaveModeChanged(isEnabled: Boolean) {
        isLowPower = isEnabled
        updateTimeText()
        Logger.d("ClockManager"){"Power saving mode changed: isLowPower=$isLowPower"}
        if (isUpdating) startUpdates()
    }
    private var isDebugMode = false
    private var externalSimulatedTime: Date? = null
    private val debugCycleInterval = 5L // milliseconds (25 ticks/sec for smooth performance)
    private var simulatedTime: Calendar = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
    }
    private var lastRealTimeDay: Int? = null
    private var lastFallbackRetryMs: Long = 0L
    private val fallbackRetryIntervalMs = 30 * 60 * 1000L

    private var additionalLoggingEnabled = initialLoggingState

    private val formatterCache = HashMap<String, SimpleDateFormat>()

    private fun getFormatter(pattern: String): SimpleDateFormat {
        val locale = Locale.getDefault()
        val key = "$pattern|${locale.toLanguageTag()}"
        return formatterCache.getOrPut(key) {
            SimpleDateFormat(pattern, locale)
        }
    }

    private var lastDateUpdateKey: String? = null

    private fun shouldUpdateEverySecond(): Boolean {
        if (isDebugMode) return true
        if (PowerSavePolicy.read(prefs, isLowPower).limitClock) return false
        val timePattern = fontManager.getTimeFormatPattern()
        return timePattern.contains('s') || timePattern.contains('S')
    }

    private fun computeNextDelayMs(now: Long = System.currentTimeMillis()): Long {
        if (isDebugMode) return debugCycleInterval
        if (shouldUpdateEverySecond()) {
            val delay = 1000L - (now % 1000L)
            return if (delay <= 0L) 1000L else delay
        }
        if (!PowerSavePolicy.read(prefs, isLowPower).limitClock && fontManager.getClockStyle().isAnalog) {
            val delay = 15000L - (now % 15000L)
            return if (delay <= 0L) 15000L else delay
        }
        val delay = 60000L - (now % 60000L)
        return if (delay <= 0L) 60000L else delay
    }

    private val clockUpdateRunnable = object : Runnable {
        override fun run() {
            updateClock()
            val now = System.currentTimeMillis()
            val interval = computeNextDelayMs(now)
            handler.postDelayed(this, interval)
            Logger.v("ClockUpdate"){"Clock updated at $now, next in ${interval}ms"}
        }
    }

    fun setAdditionalLogging(enabled: Boolean) {
        additionalLoggingEnabled = enabled
    }

    fun getCurrentTime(): Date {
        return externalSimulatedTime ?: if (isDebugMode) simulatedTime.time else Calendar.getInstance().time
    }

    fun setExternalSimulationTime(time: Date?) {
        externalSimulatedTime = time
        if (time != null) {
            handler.removeCallbacks(clockUpdateRunnable)
            updateTimeText()
            updateDateText()
            fontManager.applyNightShiftTransition(time, dayTimeGetter, true)
        } else if (isUpdating) {
            startUpdates()
        } else {
            updateTimeText()
            updateDateText()
            fontManager.applyNightShiftTransition(Calendar.getInstance().time, dayTimeGetter, true)
        }
    }

    fun updateTimeText() {
        val currentTime = getCurrentTime()
        val clockStyle = fontManager.getClockStyle()
        val timePattern = fontManager.getTimeFormatPattern().ifBlank { "HH:mm" }
        val policy = PowerSavePolicy.read(prefs, isLowPower)

        if (timeText is com.nxd1frnt.clockdesk2.ui.view.ClockTextView) {
            timeText.digitAnimation = com.nxd1frnt.clockdesk2.utils.ClockDigitAnimation.fromId(
                fontManager.appearancePreferences.getString("clock_digit_animation_style", null)
            )
            timeText.digitAnimationsEnabled = !policy.pauseAnimations &&
                fontManager.appearancePreferences.getBoolean("clock_digit_animations", false)
            timeText.isAnalogMode = clockStyle.isAnalog
            timeText.isNumberOverlapMode = clockStyle.isNumberOverlap
            timeText.isInflateMode = clockStyle.isInflate
            timeText.isSingleLineGridMode = clockStyle.isSingleLineGrid
            timeText.setTime(currentTime)
        }

        if (clockStyle.isAnalog) {
            timeText.text = " "
        } else if (clockStyle.isTwoLine || clockStyle.isNumberOverlap || clockStyle.isInflate) {
            val hourPattern = if (timePattern.contains("h")) "hh" else "HH"
            val minPattern = "mm"
            val hourStr = getFormatter(hourPattern).format(currentTime)
            val minStr = getFormatter(minPattern).format(currentTime)
            val safeHour = hourStr.toCharArray().joinToString("\u2060")
            val safeMin = minStr.toCharArray().joinToString("\u2060")
            timeText.text = "$safeHour\n$safeMin"
        } else {
            val effectivePattern = if (policy.limitClock) PowerSavePolicy.stripSeconds(timePattern) else timePattern
            timeText.text = getFormatter(effectivePattern).format(currentTime)
        }
    }

    fun updateDateText() {
        val currentTime = getCurrentTime()
        val dateStyle = fontManager.getDateStyle()

        if (dateText is com.nxd1frnt.clockdesk2.ui.view.DateTextView) {
            dateText.dateStyle = dateStyle
            dateText.isBadgeMode = dateStyle.isBadge
            dateText.isTwoLineMode = dateStyle.isTwoLine
            dateText.setDate(currentTime)
        }

        if (dateStyle.isBadge || dateStyle.isHeroDay) {
            dateText.text = " "
        } else if (dateStyle.isTwoLine) {
            val datePattern = fontManager.getDateFormatPattern().ifBlank { "EEE, MMM dd" }
            dateText.text = formatTwoLineDate(currentTime, datePattern)
        } else {
            val datePattern = fontManager.getDateFormatPattern().ifBlank { "EEE, MMM dd" }
            val effectivePattern = datePattern.replace("\\n", " ").trim()
            dateText.text = getFormatter(effectivePattern).format(currentTime)
        }
    }

    fun formatTwoLineDate(currentTime: Date, pattern: String): String {
        val effectivePattern = pattern.replace("\\n", "\n").trim()
        return try {
            val (topPattern, bottomPattern) = when {
                effectivePattern.contains("\n") -> {
                    val parts = effectivePattern.split("\n", limit = 2)
                    parts[0].trim() to parts[1].trim()
                }
                effectivePattern.contains(",") -> {
                    val parts = effectivePattern.split(",", limit = 2)
                    parts[0].trim() to parts[1].trim()
                }
                effectivePattern.contains(" ") -> {
                    val parts = effectivePattern.split(Regex("\\s+"), limit = 2)
                    parts[0].trim() to parts[1].trim()
                }
                else -> {
                    "EEE" to effectivePattern
                }
            }

            val line1 = getFormatter(topPattern.ifBlank { "EEE" }).format(currentTime)
            val line2 = getFormatter(bottomPattern.ifBlank { "MMM d" }).format(currentTime)
            val safeLine1 = line1.toCharArray().joinToString("\u2060")
            val safeLine2 = line2.toCharArray().joinToString("\u2060")
            "$safeLine1\n$safeLine2"
        } catch (e: Exception) {
            val line1 = getFormatter("EEE").format(currentTime)
            val line2 = getFormatter("MMM d").format(currentTime)
            "$line1\n$line2"
        }
    }

    fun startUpdates() {
        isUpdating = true
        lastDateUpdateKey = null
        handler.removeCallbacks(clockUpdateRunnable)
        handler.post(clockUpdateRunnable)
    }

    fun refreshForDeskSwitch(reschedule: Boolean) {
        isUpdating = reschedule
        lastDateUpdateKey = null
        val currentTime = getCurrentTime()
        updateTimeText()
        updateDateText()
        fontManager.applyNightShiftTransition(currentTime, dayTimeGetter, true)
        handler.removeCallbacks(clockUpdateRunnable)
        if (reschedule) {
            handler.postDelayed(clockUpdateRunnable, computeNextDelayMs())
        }
    }

    fun stopUpdates() {
        isUpdating = false
        handler.removeCallbacks(clockUpdateRunnable)
    }

    fun toggleDebugMode(enabled: Boolean) {
        isDebugMode = enabled
        if (isDebugMode) {
            simulatedTime = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            updateSunTimesForSimulatedDay()
        } else {
            lastRealTimeDay = null
        }
        startUpdates()
    }

    private fun updateSunTimesForSimulatedDay() {
        val today = simulatedTime.clone() as Calendar
        today.set(Calendar.HOUR_OF_DAY, 0)
        today.set(Calendar.MINUTE, 0)
        today.set(Calendar.SECOND, 0)
        today.set(Calendar.MILLISECOND, 0)

        val cal = Calendar.getInstance()
        fun normalizeTime(original: Date?): Date? {
            if (original == null) return null
            cal.time = original
            cal.set(Calendar.YEAR, today.get(Calendar.YEAR))
            cal.set(Calendar.MONTH, today.get(Calendar.MONTH))
            cal.set(Calendar.DAY_OF_MONTH, today.get(Calendar.DAY_OF_MONTH))
            return cal.time
        }

        dayTimeGetter.sunriseTime = normalizeTime(dayTimeGetter.sunriseTime)
        dayTimeGetter.sunsetTime = normalizeTime(dayTimeGetter.sunsetTime)
        dayTimeGetter.dawnTime = normalizeTime(dayTimeGetter.dawnTime)
        dayTimeGetter.duskTime = normalizeTime(dayTimeGetter.duskTime)
        dayTimeGetter.solarNoonTime = normalizeTime(dayTimeGetter.solarNoonTime)
        Logger.d("ClockManager"){"Re-normalized sun times for ${today.time}: sunrise=${dayTimeGetter.sunriseTime}, sunset=${dayTimeGetter.sunsetTime}"}
    }

    private fun checkAndUpdateSunTimesForRealTime(currentTime: Date) {
        val currentCal = Calendar.getInstance().apply { time = currentTime }
        val currentDay = currentCal.get(Calendar.DAY_OF_YEAR)
        val dayChanged = lastRealTimeDay != null && lastRealTimeDay != currentDay
        val shouldRetryFallback = dayTimeGetter.isUsingFallback &&
            (currentTime.time - lastFallbackRetryMs >= fallbackRetryIntervalMs)

        if (dayChanged || shouldRetryFallback) {
            lastFallbackRetryMs = currentTime.time
            if (additionalLoggingEnabled) Log.d("ClockManager", "Refreshing sun times (dayChanged=$dayChanged, retryFallback=$shouldRetryFallback) at ${currentCal.time}")
            locationManager.loadCoordinates { lat, lon ->
                dayTimeGetter.fetch(lat, lon) {
                    Logger.d("ClockManager"){"Sun times updated: sunrise=${dayTimeGetter.sunriseTime}, sunset=${dayTimeGetter.sunsetTime}, fallback=${dayTimeGetter.isUsingFallback}"}
                    if (!isDebugMode && externalSimulatedTime == null) {
                        val now = getCurrentTime()
                        fontManager.applyNightShiftTransition(now, dayTimeGetter, true)
                        try {
                            onTimeChanged(now)
                        } catch (e: Exception) {
                            Logger.w("ClockManager"){"onTimeChanged callback failed: ${e.message}"}
                        }
                    }
                }
            }
        }
        lastRealTimeDay = currentDay
    }

    private fun updateClock() {
        val currentTime = if (isDebugMode) {
            simulatedTime.add(Calendar.MINUTE, 1)
            if (simulatedTime.get(Calendar.HOUR_OF_DAY) >= 24) {
                simulatedTime.set(Calendar.HOUR_OF_DAY, 0)
                simulatedTime.set(Calendar.MINUTE, 0)
                simulatedTime.add(Calendar.DAY_OF_MONTH, 1)
                updateSunTimesForSimulatedDay()
            }

            val timePattern = fontManager.getTimeFormatPattern().ifBlank { "HH:mm" }
            val datePattern = fontManager.getDateFormatPattern().ifBlank { "yyyy-MM-dd" }

            val timeStr = getFormatter(timePattern).format(simulatedTime.time)
            val sunriseStr = dayTimeGetter.sunriseTime?.let {
                getFormatter(timePattern).format(it)
            } ?: "06:00"
            val sunsetStr = dayTimeGetter.sunsetTime?.let {
                getFormatter(timePattern).format(it)
            } ?: "20:05"
            debugCallback(timeStr, sunriseStr, sunsetStr)
            Logger.d("DemoMode"){
                "Simulated time: $timeStr, date: ${
                    getFormatter(datePattern).format(simulatedTime.time)
                }"}
            simulatedTime.time
        } else {
            val realTime = Calendar.getInstance().time
            checkAndUpdateSunTimesForRealTime(realTime)
            realTime
        }
        // Always notify listener about the current time (so UI like gradients/dimming can react), for both debug and real time.
        try {
            onTimeChanged(currentTime)
        } catch (e: Exception) {
            Logger.w("ClockManager"){"onTimeChanged callback failed: ${e.message}"}
        }
        updateTimeText()
        val cal = if (isDebugMode) simulatedTime else Calendar.getInstance().apply { time = currentTime }
        val dateKey = "${cal.get(Calendar.YEAR)}-${cal.get(Calendar.DAY_OF_YEAR)}|" +
            "${fontManager.getDateStyle().name}|${fontManager.getDateFormatPattern()}|${Locale.getDefault().toLanguageTag()}"
        if (dateKey != lastDateUpdateKey) {
            lastDateUpdateKey = dateKey
            updateDateText()
        }
            fontManager.applyNightShiftTransition(
                currentTime,
                dayTimeGetter,
                true
            )
    }
}